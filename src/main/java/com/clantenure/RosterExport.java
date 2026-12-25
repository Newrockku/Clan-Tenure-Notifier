package com.clantenure;

import com.google.gson.Gson;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeMap;
import javax.annotation.Nullable;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Turns a list of members into something to paste or save elsewhere.
 */
final class RosterExport
{
	@Getter
	@RequiredArgsConstructor
	enum Format
	{
		CSV("CSV (spreadsheet)", "csv"),
		DISCORD("Discord message", "txt"),
		JSON("JSON (bots, tools)", "json");

		private final String label;
		private final String extension;

		@Override
		public String toString()
		{
			return label;
		}
	}

	private RosterExport()
	{
	}

	static String export(Format format, String clanName, List<MemberTenure> members, Map<String, SavedMember> saved,
		RankLadder ladder, Gson gson)
	{
		switch (format)
		{
			case CSV:
				return csv(members, saved);
			case JSON:
				return json(clanName, members, saved, gson);
			default:
				return discord(clanName, members, ladder);
		}
	}

	static String csv(List<MemberTenure> members, Map<String, SavedMember> saved)
	{
		final StringBuilder csv = new StringBuilder(
			"Name,Joined,Manual date,Days,Current rank,Earned rank,Status,Next rank,Days to next,Last seen,Last spoke\n");
		for (MemberTenure member : members)
		{
			final SavedMember activity = saved.get(ConfigText.normalize(member.getName()));
			final List<String> cells = new ArrayList<>();
			cells.add(member.getName());
			cells.add(text(member.getJoinDate()));
			cells.add(member.isJoinDateOverridden() ? "yes" : "");
			cells.add(text(days(member)));
			cells.add(text(member.getCurrentRank()));
			cells.add(text(member.getEarnedRank()));
			cells.add(member.getStatus().getLabel());
			cells.add(text(member.getNextRank()));
			cells.add(member.getNextRank() == null ? "" : Long.toString(member.getDaysUntilNext()));
			cells.add(text(activity == null ? null : time(activity.getLastSeen())));
			cells.add(text(activity == null ? null : time(activity.getLastSpoke())));

			for (int i = 0; i < cells.size(); i++)
			{
				csv.append(i == 0 ? "" : ",").append(quote(cells.get(i)));
			}
			csv.append('\n');
		}
		return csv.toString();
	}

	private static String json(String clanName, List<MemberTenure> members, Map<String, SavedMember> saved, Gson gson)
	{
		final List<Map<String, Object>> rows = new ArrayList<>();
		for (MemberTenure member : members)
		{
			final SavedMember activity = saved.get(ConfigText.normalize(member.getName()));
			final Map<String, Object> row = new LinkedHashMap<>();
			row.put("name", member.getName());
			row.put("joined", member.getJoinDate() == null ? null : member.getJoinDate().toString());
			row.put("manualDate", member.isJoinDateOverridden());
			row.put("days", days(member));
			row.put("rank", member.getCurrentRank());
			row.put("earnedRank", member.getEarnedRank());
			row.put("status", member.getStatus().name());
			row.put("nextRank", member.getNextRank());
			row.put("daysToNext", member.getNextRank() == null ? null : member.getDaysUntilNext());
			row.put("lastSeen", activity == null ? null : time(activity.getLastSeen()));
			row.put("lastSpoke", activity == null ? null : time(activity.getLastSpoke()));
			rows.add(row);
		}

		final Map<String, Object> root = new LinkedHashMap<>();
		root.put("clan", clanName);
		root.put("members", rows);
		return gson.newBuilder().setPrettyPrinting().serializeNulls().create().toJson(root);
	}

	/** Names grouped by rank: ranks off the ladder first, since they are usually staff, then top down. */
	private static String discord(String clanName, List<MemberTenure> members, RankLadder ladder)
	{
		final Map<String, List<String>> staff = new TreeMap<>();
		final Map<Integer, List<String>> tracked = new TreeMap<>();
		for (MemberTenure member : members)
		{
			final OptionalInt index = ladder.indexOf(member.getCurrentRank());
			final List<String> group = index.isPresent()
				? tracked.computeIfAbsent(-index.getAsInt(), k -> new ArrayList<>())
				: staff.computeIfAbsent(member.getCurrentRank() == null ? "No rank" : member.getCurrentRank(),
					k -> new ArrayList<>());
			group.add(escapeMarkdown(member.getName()));
		}

		final StringBuilder message = new StringBuilder("**" + clanName + "** - " + members.size() + " members\n");
		staff.forEach((rank, names) -> appendGroup(message, rank, names));
		tracked.forEach((index, names) -> appendGroup(message, ladder.nameAt(-index), names));
		return message.toString().trim();
	}

	private static void appendGroup(StringBuilder message, String rank, List<String> names)
	{
		names.sort(String.CASE_INSENSITIVE_ORDER);
		message.append("**").append(rank).append("** (").append(names.size()).append("): ")
			.append(String.join(", ", names)).append('\n');
	}

	/** Player names can hold underscores, which Discord would turn into italics. */
	static String escapeMarkdown(String name)
	{
		return name.replace("_", "\\_");
	}

	/** Ignored members are not evaluated and undated ones cannot be, so neither has a real count. */
	@Nullable
	private static Long days(MemberTenure member)
	{
		return member.getJoinDate() == null || member.getStatus() == TenureStatus.IGNORED
			? null : member.getTenureDays();
	}

	@Nullable
	private static String time(long millis)
	{
		return millis == 0 ? null : Instant.ofEpochMilli(millis / 1000 * 1000).toString();
	}

	private static String text(@Nullable Object value)
	{
		return value == null ? "" : value.toString();
	}

	private static String quote(String value)
	{
		if (value.indexOf(',') < 0 && value.indexOf('"') < 0)
		{
			return value;
		}
		return '"' + value.replace("\"", "\"\"") + '"';
	}
}
