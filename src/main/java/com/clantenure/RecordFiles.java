package com.clantenure;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

/**
 * Reads and writes {@link ClanRecord}s, one JSON file per clan. Does disk IO, so never call it on
 * the client thread.
 */
@Slf4j
@RequiredArgsConstructor
class RecordFiles
{
	/** Finding the plugin's directory touches the disk, so it is looked up when needed rather than up front. */
	interface Directory
	{
		Filepath get() throws IOException;
	}

	private static final String EXTENSION = ".json";

	private final Directory directory;
	private final Gson gson;

	/**
	 * The saved record for this clan, or null if there is none. A file that cannot be understood is
	 * moved aside rather than overwritten.
	 *
	 * @throws IOException if the file exists but could not be read, in which case it must not be
	 *     replaced with a fresh one
	 */
	@Nullable
	ClanRecord load(String clanName) throws IOException
	{
		return read(directory.get().joinSegment(fileName(clanName)));
	}

	/** The most recently saved clan, for showing something before anyone logs in. */
	@Nullable
	ClanRecord loadLatest() throws IOException
	{
		final Filepath folder = directory.get();
		if (!folder.isDirectory())
		{
			return null;
		}

		final List<Filepath> files;
		try (Stream<Filepath> found = folder.walk(1))
		{
			files = found.filter(file -> file.isFile() && file.getFileName().endsWith(EXTENSION))
				.collect(Collectors.toList());
		}

		Filepath latest = null;
		FileTime latestTime = null;
		for (Filepath file : files)
		{
			final FileTime time = file.getLastModifiedTime();
			if (latestTime == null || time.compareTo(latestTime) > 0)
			{
				latest = file;
				latestTime = time;
			}
		}
		return latest == null ? null : read(latest);
	}

	/** Saves the record, first folding in anything another open client has written. */
	void save(ClanRecord record) throws IOException
	{
		final Filepath folder = directory.get();
		folder.createDirectories();
		final Filepath file = folder.joinSegment(fileName(record.clanName));

		final ClanRecord existing = read(file);
		if (existing != null)
		{
			record.absorb(existing);
		}

		// Written beside the real file then swapped in, so a crash cannot leave half a record.
		final Filepath temp = folder.createTempFile("saving", ".tmp");
		try
		{
			temp.write(gson.toJson(record));
			temp.moveTo(file, StandardCopyOption.REPLACE_EXISTING);
		}
		finally
		{
			temp.deleteIfExists();
		}
	}

	@Nullable
	private ClanRecord read(Filepath file) throws IOException
	{
		if (!file.exists())
		{
			return null;
		}

		final String json;
		try (InputStream in = file.openInputStream())
		{
			json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		try
		{
			final ClanRecord record = gson.fromJson(json, ClanRecord.class);
			if (record != null && record.isValid())
			{
				return record;
			}
		}
		catch (JsonParseException e)
		{
			log.debug("Clan tenure: could not parse {}", file, e);
		}

		final Filepath aside = file.getParent().joinSegment(file.getFileName() + ".unreadable");
		log.warn("Clan tenure: saved roster {} is damaged, moving it to {}", file, aside);
		file.moveTo(aside, StandardCopyOption.REPLACE_EXISTING);
		return null;
	}

	/** The hash keeps names apart that only differ in characters a file name cannot hold. */
	static String fileName(String clanName)
	{
		final String key = ConfigText.normalize(clanName);
		final String readable = key.replaceAll("[^a-z0-9]+", "-");
		return String.format(Locale.ROOT, "%s-%08x%s", readable, key.hashCode(), EXTENSION);
	}
}
