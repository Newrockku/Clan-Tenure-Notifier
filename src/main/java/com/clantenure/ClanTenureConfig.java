package com.clantenure;

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;

@ConfigGroup(ClanTenureConfig.GROUP)
public interface ClanTenureConfig extends Config
{
	String GROUP = "clantenureranks";
	String KEY_JOIN_DATES = "joinDateOverrides";
	String KEY_IGNORED = "ignoredMembers";

	String DEFAULT_ELIGIBLE_RANKS = "Jade, Red Topaz, Sapphire, Emerald, Ruby, Diamond, Dragonstone, Onyx, Zenyte";

	String DEFAULT_THRESHOLDS =
		"120=Red Topaz\n"
			+ "240=Sapphire\n"
			+ "365=Emerald\n"
			+ "485=Ruby\n"
			+ "605=Diamond\n"
			+ "730=Dragonstone\n"
			+ "910=Onyx\n"
			+ "1095=Zenyte";

	@ConfigSection(
		name = "Rank ladder",
		description = "Which ranks tenure applies to, and how long each one takes to earn.",
		position = 0
	)
	String ladderSection = "ladderSection";

	@ConfigSection(
		name = "Notifications",
		description = "Alerts when a member newly qualifies for a promotion.",
		position = 1
	)
	String notificationsSection = "notificationsSection";

	@ConfigSection(
		name = "Member exceptions",
		description = "Per-member overrides: manual join dates, and members to leave out entirely.",
		position = 2
	)
	String exceptionsSection = "exceptionsSection";

	@ConfigSection(
		name = "Panel",
		description = "What counts as due soon or quiet, and the promotion announcement.",
		position = 3
	)
	String panelSection = "panelSection";

	@ConfigSection(
		name = "In-game member list",
		description = "Colours for names in the Clan Settings members list.",
		position = 4
	)
	String highlightSection = "highlightSection";

	@ConfigItem(
		position = 1,
		keyName = "eligibleRanks",
		name = "Eligible ranks",
		description = "The tenure ladder, lowest rank first, separated by commas or new lines."
			+ "<br><br>Only members holding one of these ranks are checked - staff and event ranks are"
			+ " left alone. The first rank listed is the entry rank and needs no threshold.",
		section = ladderSection
	)
	default String eligibleRanks()
	{
		return DEFAULT_ELIGIBLE_RANKS;
	}

	@ConfigItem(
		position = 2,
		keyName = "tenureThresholds",
		name = "Tenure thresholds",
		description = "Days required for each rank, one per line, in the form 120=Red Topaz."
			+ "<br><br>Every name here must also appear in Eligible ranks.",
		section = ladderSection
	)
	default String tenureThresholds()
	{
		return DEFAULT_THRESHOLDS;
	}

	@ConfigItem(
		position = 3,
		keyName = "notifyOnPromotion",
		name = "Notify when someone becomes due",
		description = "Show a RuneLite notification when a member newly qualifies for a promotion."
			+ "<br><br>Only fires for members who were not already due last time, including anyone who became"
			+ " due while RuneLite was closed, so it will"
			+ " not spam you every time the panel updates. Uses your RuneLite-wide notification"
			+ " settings (tray popup, sound, etc.) for how it is shown.",
		section = notificationsSection
	)
	default boolean notifyOnPromotion()
	{
		return true;
	}

	@ConfigItem(
		position = 4,
		keyName = KEY_JOIN_DATES,
		name = "Manual join dates",
		description = "Replace a member's in-game join date, one per line, in the form"
			+ " <br>Zezima=2015-03-14"
			+ "<br><br>Use this when the in-game date is wrong - someone who left and rejoined, or was"
			+ " in the clan before it was remade. Dates must be YYYY-MM-DD.",
		section = exceptionsSection
	)
	default String joinDateOverrides()
	{
		return "";
	}

	@ConfigItem(
		position = 5,
		keyName = KEY_IGNORED,
		name = "Ignored members",
		description = "Members to leave out of the report entirely, separated by commas or new lines."
			+ "<br><br>They are not counted and never appear as due a promotion. Useful for alts and"
			+ " accounts you handle by hand.",
		section = exceptionsSection
	)
	default String ignoredMembers()
	{
		return "";
	}

	@Range(min = 1, max = 365)
	@ConfigItem(
		position = 6,
		keyName = "dueSoonDays",
		name = "Due soon (days)",
		description = "How many days ahead the Due soon and Anniversaries views look.",
		section = panelSection
	)
	default int dueSoonDays()
	{
		return 14;
	}

	@Range(min = 1, max = 365)
	@ConfigItem(
		position = 7,
		keyName = "quietDays",
		name = "Quiet after (days)",
		description = "List a member under Quiet once you have not seen them online for this many days."
			+ "<br><br>Only counts what your own client sees while you are logged in.",
		section = panelSection
	)
	default int quietDays()
	{
		return 60;
	}

	@ConfigItem(
		position = 8,
		keyName = "announcementTitle",
		name = "Announcement title",
		description = "The first line of the message made by Copy announcement. Leave blank for none.",
		section = panelSection
	)
	default String announcementTitle()
	{
		return "Rank promotions";
	}

	@ConfigItem(
		position = 9,
		keyName = "highlightMembers",
		name = "Colour names",
		description = "Colour names in the in-game Clan Settings members list by promotion status.",
		section = highlightSection
	)
	default boolean highlightMembers()
	{
		return true;
	}

	@ConfigItem(
		position = 10,
		keyName = "dueColor",
		name = "Due promotion",
		description = "Colour for members due a promotion.",
		section = highlightSection
	)
	default Color dueColor()
	{
		return new Color(0, 230, 80);
	}

	@ConfigItem(
		position = 11,
		keyName = "dueSoonColor",
		name = "Due soon",
		description = "Colour for members due a promotion soon.",
		section = highlightSection
	)
	default Color dueSoonColor()
	{
		return new Color(90, 200, 255);
	}

	@ConfigItem(
		position = 12,
		keyName = "overRankedColor",
		name = "Over-ranked",
		description = "Colour for members ranked higher than their tenure earns.",
		section = highlightSection
	)
	default Color overRankedColor()
	{
		return new Color(255, 90, 90);
	}
}
