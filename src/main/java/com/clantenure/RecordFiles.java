package com.clantenure;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import javax.annotation.Nullable;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Reads and writes {@link ClanRecord}s, one JSON file per clan. Does disk IO, so never call it on
 * the client thread.
 */
@Slf4j
@RequiredArgsConstructor
class RecordFiles
{
	private static final String EXTENSION = ".json";

	private final File directory;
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
		return read(fileFor(clanName));
	}

	/** The most recently saved clan, for showing something before anyone logs in. */
	@Nullable
	ClanRecord loadLatest() throws IOException
	{
		final File[] files = directory.listFiles((dir, name) -> name.endsWith(EXTENSION));
		if (files == null || files.length == 0)
		{
			return null;
		}
		return read(Arrays.stream(files).max(Comparator.comparingLong(File::lastModified)).get());
	}

	/** Saves the record, first folding in anything another open client has written. */
	void save(ClanRecord record) throws IOException
	{
		final File file = fileFor(record.clanName);
		Files.createDirectories(directory.toPath());

		final ClanRecord existing = read(file);
		if (existing != null)
		{
			record.absorb(existing);
		}

		// Written beside the real file then swapped in, so a crash cannot leave half a record.
		final Path temp = Files.createTempFile(directory.toPath(), "saving", ".tmp");
		try
		{
			Files.write(temp, gson.toJson(record).getBytes(StandardCharsets.UTF_8));
			Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
		}
		finally
		{
			Files.deleteIfExists(temp);
		}
	}

	@Nullable
	private ClanRecord read(File file) throws IOException
	{
		if (!file.exists())
		{
			return null;
		}

		final String json = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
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

		final Path aside = new File(directory, file.getName() + ".unreadable").toPath();
		log.warn("Clan tenure: saved roster {} is damaged, moving it to {}", file, aside);
		Files.move(file.toPath(), aside, StandardCopyOption.REPLACE_EXISTING);
		return null;
	}

	/** The hash keeps names apart that only differ in characters a file name cannot hold. */
	File fileFor(String clanName)
	{
		final String key = ConfigText.normalize(clanName);
		final String readable = key.replaceAll("[^a-z0-9]+", "-");
		return new File(directory, String.format(Locale.ROOT, "%s-%08x%s", readable, key.hashCode(), EXTENSION));
	}
}
