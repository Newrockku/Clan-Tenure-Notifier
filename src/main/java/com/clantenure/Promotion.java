package com.clantenure;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeMap;
import lombok.Value;

/**
 * A step up the ladder that has actually been made in-game.
 */
@Value
class Promotion
{
	String name;
	String from;
	String to;

	/**
	 * Everyone promoted since the given time. Several changes to one member count as a single move
	 * from where they started to where they ended up, so a misclick put right does not show.
	 */
	static List<Promotion> since(long time, Collection<HistoryEvent> history, RankLadder ladder)
	{
		final Map<String, Promotion> moves = new LinkedHashMap<>();
		for (HistoryEvent event : history)
		{
			if (event.getType() == HistoryEvent.Type.RANK_CHANGED && event.getTime() >= time)
			{
				moves.merge(ConfigText.normalize(event.getName()),
					new Promotion(event.getName(), event.getFrom(), event.getTo()),
					(before, after) -> new Promotion(after.getName(), before.getFrom(), after.getTo()));
			}
		}

		final List<Promotion> promotions = new ArrayList<>();
		for (Promotion move : moves.values())
		{
			final OptionalInt from = ladder.indexOf(move.getFrom());
			final OptionalInt to = ladder.indexOf(move.getTo());
			if (from.isPresent() && to.isPresent() && to.getAsInt() > from.getAsInt())
			{
				promotions.add(move);
			}
		}
		return promotions;
	}

	/**
	 * A Discord message naming everyone promoted, highest rank first.
	 */
	static String announcement(String title, List<Promotion> promotions, RankLadder ladder)
	{
		final Map<Integer, List<String>> byRank = new TreeMap<>();
		for (Promotion promotion : promotions)
		{
			// Negated so the map's natural order puts the top rank first.
			byRank.computeIfAbsent(-ladder.indexOf(promotion.getTo()).orElse(0), k -> new ArrayList<>())
				.add(RosterExport.escapeMarkdown(promotion.getName()));
		}

		final StringBuilder message = new StringBuilder();
		if (!title.trim().isEmpty())
		{
			message.append("**").append(title.trim()).append("**\n");
		}
		byRank.forEach((index, names) -> message
			.append("**").append(ladder.nameAt(-index)).append(":** ")
			.append(String.join(", ", names)).append('\n'));
		return message.toString().trim();
	}
}
