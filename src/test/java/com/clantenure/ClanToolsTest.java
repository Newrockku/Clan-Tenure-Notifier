package com.clantenure;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * Due soon, anniversaries, activity, promotion announcements and exports.
 */
public class ClanToolsTest
{
	private static final LocalDate TODAY = LocalDate.of(2026, 8, 6);
	private static final long NOW = TODAY.toEpochDay() * TimeUnit.DAYS.toMillis(1);
	private static final RankLadder LADDER =
		RankLadder.parse(ClanTenureConfig.DEFAULT_ELIGIBLE_RANKS, ClanTenureConfig.DEFAULT_THRESHOLDS);

	private static MemberTenure member(String name, String rank, long days)
	{
		return ClanTenureService.evaluate(name, TODAY.minusDays(days), rank, LADDER, TODAY);
	}

	private static HistoryEvent rankChange(long time, String name, String from, String to)
	{
		return new HistoryEvent(HistoryEvent.Type.RANK_CHANGED, time, name, from, to);
	}

	private static SavedMember saved(int noticedDaysAgo, int seenDaysAgo)
	{
		return new SavedMember("Zezima", null, null, NOW - TimeUnit.DAYS.toMillis(noticedDaysAgo),
			seenDaysAgo < 0 ? 0 : NOW - TimeUnit.DAYS.toMillis(seenDaysAgo), 0);
	}

	@Test
	public void nextRankAndDaysLeftAreCounted()
	{
		final MemberTenure member = member("Zezima", "Jade", 110);

		assertEquals("Red Topaz", member.getNextRank());
		assertEquals(10, member.getDaysUntilNext());
		assertTrue(member.isDueWithin(10));
		assertFalse(member.isDueWithin(9));
	}

	@Test
	public void topRankHasNothingNext()
	{
		assertNull(member("Zezima", "Zenyte", 2000).getNextRank());
		assertFalse(member("Zezima", "Zenyte", 2000).isDueWithin(9999));
	}

	@Test
	public void membersAlreadyDueAreNotAlsoDueSoon()
	{
		assertFalse("overdue for Red Topaz, 1 day from Sapphire", member("Zezima", "Jade", 239).isDueWithin(14));
	}

	@Test
	public void anniversariesCountDownToTheRightYear()
	{
		assertEquals(0, joined(2024, 8, 6).daysUntilAnniversary(TODAY));
		assertEquals(2, joined(2024, 8, 6).anniversaryYears(TODAY));
		assertEquals(3, joined(2024, 8, 9).daysUntilAnniversary(TODAY));
		assertEquals(364, joined(2024, 8, 5).daysUntilAnniversary(TODAY));
		assertEquals(3, joined(2024, 8, 5).anniversaryYears(TODAY));
		assertEquals("joined today", -1, joined(2026, 8, 6).daysUntilAnniversary(TODAY));
		assertEquals("first one is a year away", 1, joined(2026, 8, 5).anniversaryYears(TODAY));
	}

	@Test
	public void leapDayAnniversaryFallsOnTheTwentyEighthInShortYears()
	{
		final MemberTenure leap = joined(2024, 2, 29);

		assertEquals(1, leap.daysUntilAnniversary(LocalDate.of(2026, 2, 27)));
		assertEquals(1, leap.daysUntilAnniversary(LocalDate.of(2028, 2, 28)));
	}

	private static MemberTenure joined(int year, int month, int day)
	{
		return ClanTenureService.evaluate("Zezima", LocalDate.of(year, month, day), "Jade", LADDER, TODAY);
	}

	@Test
	public void quietCountsFromFirstNoticedWhenNeverSeen()
	{
		assertFalse("only tracked for 5 days", Activity.isQuiet(saved(5, -1), 60, NOW));
		assertTrue(Activity.isQuiet(saved(60, -1), 60, NOW));
		assertTrue(Activity.isQuiet(saved(90, 60), 60, NOW));
		assertFalse(Activity.isQuiet(saved(90, 59), 60, NOW));
		assertFalse("nothing known", Activity.isQuiet(null, 60, NOW));
	}

	@Test
	public void watchedDaysOnlyCountTheWindow()
	{
		final long today = TODAY.toEpochDay();

		assertEquals(2, Activity.daysWatched(Arrays.asList(today, today - 59, today - 60, today + 1), 60, TODAY));
	}

	@Test
	public void promotionsMergeRepeatChangesAndSkipDemotionsAndStaff()
	{
		final List<Promotion> promotions = Promotion.since(100, Arrays.asList(
			rankChange(50, "Too Old", "Jade", "Ruby"),
			rankChange(100, "Zezima", "Jade", "Red Topaz"),
			rankChange(110, "Zezima", "Red Topaz", "Sapphire"),
			rankChange(120, "Undone", "Jade", "Ruby"),
			rankChange(130, "Undone", "Ruby", "Jade"),
			rankChange(140, "Demoted", "Ruby", "Jade"),
			rankChange(150, "New Staff", "Ruby", "Administrator")), LADDER);

		assertEquals(Collections.singletonList(new Promotion("Zezima", "Jade", "Sapphire")), promotions);
	}

	@Test
	public void announcementGroupsByRankFromTheTop()
	{
		final String message = Promotion.announcement("Rank ups", Arrays.asList(
			new Promotion("Woox", "Jade", "Red Topaz"),
			new Promotion("Zez_ima", "Onyx", "Zenyte"),
			new Promotion("B0aty", "Jade", "Red Topaz")), LADDER);

		assertEquals("**Rank ups**\n**Zenyte:** Zez\\_ima\n**Red Topaz:** Woox, B0aty", message);
	}

	@Test
	public void missedPromotionsAreReportedAfterARestart()
	{
		final PromotionWatcher watcher = new PromotionWatcher();
		watcher.seed("My Clan", new HashSet<>(Collections.singletonList("woox")));

		final List<MemberTenure> newlyDue = watcher.update(new ClanSnapshot(ClanSnapshot.State.OK, "My Clan",
			Arrays.asList(member("Woox", "Jade", 130), member("Zezima", "Jade", 130)), Collections.emptyList()));

		assertEquals(1, newlyDue.size());
		assertEquals("Zezima", newlyDue.get(0).getName());
		assertEquals(new HashSet<>(Arrays.asList("woox", "zezima")), watcher.getLastDue());
	}

	@Test
	public void csvKeepsItsOriginalColumnsFirstAndAddsActivity()
	{
		final Map<String, SavedMember> saved = Collections.singletonMap("zezima", saved(90, 0));

		final String[] lines = RosterExport.csv(Arrays.asList(member("Zezima", "Jade", 110),
			member("Woox", "Head, of \"PvM\"", 5)), saved).split("\n");

		assertTrue(lines[0].startsWith("Name,Joined,Manual date,Days,Current rank,Earned rank,Status,"));
		assertEquals("Zezima,2026-04-18,,110,Jade,Jade,Correct,Red Topaz,10,2026-08-06T00:00:00Z,", lines[1]);
		assertEquals("Woox,2026-08-01,,5,\"Head, of \"\"PvM\"\"\",,Not tracked,,,,", lines[2]);
	}

	@Test
	public void jsonIsReadableByOtherTools()
	{
		final Gson gson = new Gson();
		final JsonObject root = gson.fromJson(RosterExport.export(RosterExport.Format.JSON, "My Clan",
			Collections.singletonList(member("Zezima", "Jade", 130)), Collections.emptyMap(), LADDER, gson),
			JsonObject.class);

		final JsonObject row = root.getAsJsonArray("members").get(0).getAsJsonObject();
		assertEquals("My Clan", root.get("clan").getAsString());
		assertEquals("DUE_PROMOTION", row.get("status").getAsString());
		assertEquals(130, row.get("days").getAsInt());
		assertTrue(row.get("lastSeen").isJsonNull());
	}

	@Test
	public void discordExportListsStaffThenTheLadderTopDown()
	{
		final String message = RosterExport.export(RosterExport.Format.DISCORD, "My Clan", Arrays.asList(
			member("Woox", "Jade", 5), member("Zezima", "Owner", 5), member("B0aty", "Onyx", 5),
			member("alfie", "Jade", 5)), Collections.emptyMap(), LADDER, new Gson());

		assertEquals("**My Clan** - 4 members\n**Owner** (1): Zezima\n**Onyx** (1): B0aty\n**Jade** (2): alfie, Woox",
			message);
	}

	@Test
	public void renamingInConfigLeavesEverythingElseAlone()
	{
		assertEquals("Alt One,  New Name ;Alt One Two\n# note",
			ConfigText.replaceName("Alt One,  old  NAME ;Alt One Two\n# note", "Old Name", "New Name"));
		assertEquals("New Name=2015-03-14\n2016-01-01 = New Name\nOther=2017-01-01",
			ConfigText.replaceName("Old Name=2015-03-14\n2016-01-01 = Old Name\nOther=2017-01-01", "Old Name",
				"New Name"));
	}
}
