package com.clantenure;

import com.google.gson.Gson;
import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import net.runelite.client.util.Filepath;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ClanRecordTest
{
	private static final long DAY = 24 * 60 * 60 * 1000L;
	private static final LocalDate JOINED = LocalDate.of(2025, 3, 1);

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private ClanRecord record;

	@Before
	public void setUp()
	{
		record = new ClanRecord("My Clan");
	}

	private RecordFiles files()
	{
		return new RecordFiles(() -> Filepath.Unchecked.getRooted(folder.getRoot().toPath()), new Gson());
	}

	private static RosterEntry entry(String name, String rank)
	{
		return new RosterEntry(name, JOINED.plusDays(name.length()), rank);
	}

	@Test
	public void firstRosterIsStoredWithoutReportingEveryoneAsNew()
	{
		assertTrue(record.update(Arrays.asList(entry("Zezima", "Jade"), entry("Woox", "Ruby")), DAY).isEmpty());
		assertEquals(2, record.members.size());
	}

	@Test
	public void joinsLeavesAndRankChangesAreReported()
	{
		record.update(Arrays.asList(entry("Zezima", "Jade"), entry("Woox", "Ruby")), DAY);

		final List<HistoryEvent> events =
			record.update(Arrays.asList(entry("Zezima", "Red Topaz"), entry("B0aty", "Jade")), 2 * DAY);

		assertEquals(Arrays.asList(
			new HistoryEvent(HistoryEvent.Type.RANK_CHANGED, 2 * DAY, "Zezima", "Jade", "Red Topaz"),
			new HistoryEvent(HistoryEvent.Type.JOINED, 2 * DAY, "B0aty", null, "Jade"),
			new HistoryEvent(HistoryEvent.Type.LEFT, 2 * DAY, "Woox", "Ruby", null)), events);
		assertEquals(events, record.history);
	}

	@Test
	public void emptyRosterMeansNotLoadedRatherThanEveryoneLeft()
	{
		record.update(Collections.singletonList(entry("Zezima", "Jade")), DAY);

		assertTrue(record.update(Collections.emptyList(), 2 * DAY).isEmpty());
		assertEquals(1, record.members.size());
	}

	@Test
	public void ranksAndDatesThatHaveNotLoadedAreNotTreatedAsChanges()
	{
		record.update(Collections.singletonList(entry("Zezima", "Jade")), DAY);

		assertTrue(record.update(Collections.singletonList(new RosterEntry("Zezima", null, null)), 2 * DAY).isEmpty());
		assertEquals("Jade", record.members.get("zezima").getRank());
		assertNotNull(record.members.get("zezima").getJoinDate());
	}

	@Test
	public void sameDateAndRankUnderANewNameIsARenameAndKeepsActivity()
	{
		record.update(Arrays.asList(entry("Zezima", "Jade"), entry("Woox", "Ruby")), DAY);
		record.markSeen(Collections.singletonList("Zezima"), DAY + 5);
		record.due = new HashSet<>(Collections.singletonList("zezima"));

		final RosterEntry renamed = new RosterEntry("New Name", entry("Zezima", "").getJoinDate(), "Jade");
		final List<HistoryEvent> events = record.update(Arrays.asList(renamed, entry("Woox", "Ruby")), 2 * DAY);

		assertEquals(Collections.singletonList(
			new HistoryEvent(HistoryEvent.Type.RENAMED, 2 * DAY, "New Name", "Zezima", null)), events);
		assertEquals(DAY + 5, record.members.get("new name").getLastSeen());
		assertEquals("a rename should not cause a second alert", Collections.singleton("new name"), record.due);
	}

	@Test
	public void ambiguousRenamesAreLeftAsJoinsAndLeaves()
	{
		record.update(Arrays.asList(new RosterEntry("A", JOINED, "Jade"), new RosterEntry("B", JOINED, "Jade"),
			entry("Woox", "Ruby")), DAY);

		final List<HistoryEvent> events =
			record.update(Arrays.asList(new RosterEntry("C", JOINED, "Jade"), entry("Woox", "Ruby")), 2 * DAY);

		assertEquals(3, events.size());
		assertFalse(events.stream().anyMatch(e -> e.getType() == HistoryEvent.Type.RENAMED));
	}

	@Test
	public void newJoinDateOnTheSameNameIsARejoin()
	{
		record.update(Collections.singletonList(new RosterEntry("Zezima", JOINED, "Jade")), DAY);

		final List<HistoryEvent> events =
			record.update(Collections.singletonList(new RosterEntry("Zezima", JOINED.plusDays(90), "Jade")), 2 * DAY);

		assertEquals(1, events.size());
		assertEquals(HistoryEvent.Type.REJOINED, events.get(0).getType());
	}

	@Test
	public void guestsAreNotAddedWhenSeen()
	{
		record.update(Collections.singletonList(entry("Zezima", "Jade")), DAY);

		record.markSeen(Arrays.asList("ZEZIMA", "Some Guest"), 2 * DAY);

		assertEquals(1, record.members.size());
		assertEquals(2 * DAY, record.members.get("zezima").getLastSeen());
		assertFalse(record.markSpoke("Some Guest", 2 * DAY));
	}

	@Test
	public void recordSurvivesBeingSavedAndLoaded() throws Exception
	{
		final RecordFiles files = files();
		record.update(Collections.singletonList(entry("Zezima", "Jade")), DAY);
		record.update(Collections.singletonList(entry("Zezima", "Ruby")), 2 * DAY);
		record.markSpoke("Zezima", 2 * DAY);
		record.markWatched(LocalDate.of(2026, 1, 1));
		record.due = new HashSet<>(Collections.singletonList("zezima"));

		files.save(record.copy());
		final ClanRecord loaded = files.load("my  CLAN");

		assertEquals(record.members, loaded.members);
		assertEquals(record.history, loaded.history);
		assertEquals(record.due, loaded.due);
		assertEquals(record.watchedDays, loaded.watchedDays);
		assertEquals("My Clan", files.loadLatest().clanName);
		assertNull(files.load("Another Clan"));
		assertEquals("no temporary files left behind", 1, folder.getRoot().listFiles().length);
	}

	@Test
	public void twoClientsSavingTheSameClanKeepEachOthersActivity() throws Exception
	{
		final RecordFiles files = files();
		record.update(Arrays.asList(entry("Zezima", "Jade"), entry("Woox", "Ruby")), DAY);
		final ClanRecord second = record.copy();

		record.update(Arrays.asList(entry("Zezima", "Onyx"), entry("Woox", "Ruby")), 2 * DAY);
		record.markSeen(Collections.singletonList("Zezima"), 2 * DAY);
		second.update(Arrays.asList(entry("Zezima", "Onyx"), entry("Woox", "Ruby")), 2 * DAY + 50);
		second.markSeen(Collections.singletonList("Woox"), 2 * DAY + 60);

		files.save(record.copy());
		files.save(second.copy());
		final ClanRecord loaded = files.load("My Clan");

		assertEquals(2 * DAY, loaded.members.get("zezima").getLastSeen());
		assertEquals(2 * DAY + 60, loaded.members.get("woox").getLastSeen());
		assertEquals("the same change noticed twice is one change", 1, loaded.history.size());
	}

	@Test
	public void damagedFileIsMovedAsideNotOverwritten() throws Exception
	{
		final RecordFiles files = files();
		final File file = new File(folder.getRoot(), RecordFiles.fileName("My Clan"));

		for (String broken : new String[]{"{\"clanName\":\"My Cl", "", "{}", "[]"})
		{
			Files.write(file.toPath(), broken.getBytes("UTF-8"));

			assertNull(broken, files.load("My Clan"));
			assertFalse(file.exists());
			assertTrue(new File(folder.getRoot(), file.getName() + ".unreadable").exists());
		}
	}

	@Test
	public void nothingIsLoadedBeforeTheDirectoryExists() throws Exception
	{
		final Filepath missing = Filepath.Unchecked.getRooted(folder.getRoot().toPath().resolve("new"));
		final RecordFiles files = new RecordFiles(() -> missing, new Gson());

		assertNull(files.loadLatest());
		assertNull(files.load("My Clan"));

		files.save(record);
		assertEquals("My Clan", files.loadLatest().clanName);
	}

	@Test
	public void latestIsTheMostRecentlySavedClan() throws Exception
	{
		final RecordFiles files = files();
		files.save(new ClanRecord("Older"));
		files.save(new ClanRecord("Newer"));
		assertTrue(new File(folder.getRoot(), RecordFiles.fileName("Older")).setLastModified(DAY));
		assertTrue(new File(folder.getRoot(), RecordFiles.fileName("Newer")).setLastModified(2 * DAY));

		assertEquals("Newer", files.loadLatest().clanName);
	}

	@Test
	public void clansWithSimilarNamesGetTheirOwnFiles()
	{
		assertNotEquals(RecordFiles.fileName("My-Clan"), RecordFiles.fileName("My Clan"));
		assertEquals(RecordFiles.fileName("my clan"), RecordFiles.fileName("My\u00A0Clan"));
	}
}
