package com.clantenure;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/**
 * Everything remembered about one clan between sessions, saved as JSON in the .runelite folder.
 *
 * <p>Not thread safe: the plugin only touches the live record while holding its lock, and hands
 * copies to anything else.
 */
class ClanRecord
{
	private static final int MAX_HISTORY = 2000;
	private static final int MAX_WATCHED_DAYS = 400;

	String clanName;
	long savedAt;

	/** Keyed on normalised name. */
	Map<String, SavedMember> members = new LinkedHashMap<>();

	/** Oldest first. */
	List<HistoryEvent> history = new ArrayList<>();

	/** Normalised names already due a promotion last time, or null if never evaluated. */
	@Nullable
	Set<String> due;

	/** Epoch days on which the user was online to see who else was. */
	Set<Long> watchedDays = new TreeSet<>();

	/** Gson needs this. */
	ClanRecord()
	{
	}

	ClanRecord(String clanName)
	{
		this.clanName = clanName;
	}

	/** A file edited by hand, or cut short, can leave any of these missing. */
	boolean isValid()
	{
		return clanName != null && members != null && history != null && watchedDays != null
			&& members.values().stream().allMatch(m -> m != null && m.getName() != null)
			&& history.stream().allMatch(e -> e != null && e.getType() != null && e.getName() != null)
			&& !watchedDays.contains(null);
	}

	ClanRecord copy()
	{
		final ClanRecord copy = new ClanRecord(clanName);
		copy.savedAt = savedAt;
		copy.members = new LinkedHashMap<>(members);
		copy.history = new ArrayList<>(history);
		copy.due = due == null ? null : new HashSet<>(due);
		copy.watchedDays = new TreeSet<>(watchedDays);
		return copy;
	}

	/**
	 * Brings the record up to date with the live roster and returns what changed. The first roster
	 * ever seen is stored without reporting everyone in it as having just joined.
	 */
	List<HistoryEvent> update(Collection<RosterEntry> roster, long now)
	{
		// An empty roster means it has not loaded, not that everyone left.
		if (roster.isEmpty())
		{
			return new ArrayList<>();
		}

		final boolean first = members.isEmpty();
		final List<HistoryEvent> events = new ArrayList<>();
		final Map<String, SavedMember> updated = new LinkedHashMap<>();
		final List<RosterEntry> arrived = new ArrayList<>();

		for (RosterEntry entry : roster)
		{
			final String key = ConfigText.normalize(entry.getName());
			final SavedMember known = members.get(key);
			if (known == null)
			{
				arrived.add(entry);
				// Holds their place, so the saved roster stays in the game's order.
				updated.put(key, create(entry, now));
				continue;
			}

			final SavedMember merged = merge(known, entry);
			if (known.getJoinDate() != null && !known.getJoinDate().equals(merged.getJoinDate()))
			{
				events.add(new HistoryEvent(HistoryEvent.Type.REJOINED, now, entry.getName(), null, null));
			}
			addRankChange(events, known, merged, now);
			updated.put(key, merged);
		}

		final List<SavedMember> departed = members.entrySet().stream()
			.filter(e -> !updated.containsKey(e.getKey()))
			.map(Map.Entry::getValue)
			.collect(Collectors.toList());

		if (!first)
		{
			final Map<RosterEntry, SavedMember> renames = matchRenames(arrived, departed);
			for (RosterEntry entry : arrived)
			{
				final SavedMember old = renames.get(entry);
				if (old == null)
				{
					events.add(new HistoryEvent(HistoryEvent.Type.JOINED, now, entry.getName(), null, entry.getRank()));
					continue;
				}
				updated.put(ConfigText.normalize(entry.getName()), merge(old, entry));
				events.add(new HistoryEvent(HistoryEvent.Type.RENAMED, now, entry.getName(), old.getName(), null));
				if (due != null && due.remove(ConfigText.normalize(old.getName())))
				{
					due.add(ConfigText.normalize(entry.getName()));
				}
			}
			for (SavedMember old : departed)
			{
				if (!renames.containsValue(old))
				{
					events.add(new HistoryEvent(HistoryEvent.Type.LEFT, now, old.getName(), old.getRank(), null));
				}
			}
		}

		members = updated;
		history.addAll(events);
		trim();
		return events;
	}

	private static SavedMember create(RosterEntry entry, long now)
	{
		return new SavedMember(entry.getName(), entry.getJoinDate() == null ? null : entry.getJoinDate().toString(),
			entry.getRank(), now, 0, 0);
	}

	/**
	 * Takes the new details, but never swaps a known value for a missing one: join dates and rank
	 * titles can load after the names do.
	 */
	private static SavedMember merge(SavedMember known, RosterEntry entry)
	{
		return known
			.withName(entry.getName())
			.withJoinDate(entry.getJoinDate() == null ? known.getJoinDate() : entry.getJoinDate().toString())
			.withRank(entry.getRank() == null ? known.getRank() : entry.getRank());
	}

	private static void addRankChange(List<HistoryEvent> events, SavedMember before, SavedMember after, long now)
	{
		if (before.getRank() != null && !before.getRank().equals(after.getRank()))
		{
			events.add(new HistoryEvent(HistoryEvent.Type.RANK_CHANGED, now, after.getName(), before.getRank(),
				after.getRank()));
		}
	}

	/**
	 * A name change looks like one member leaving and another arriving with the same join date and
	 * rank. Only paired when exactly one of each fits, since a wrong guess is worse than none.
	 */
	private static Map<RosterEntry, SavedMember> matchRenames(List<RosterEntry> arrived, List<SavedMember> departed)
	{
		final Map<RosterEntry, SavedMember> renames = new HashMap<>();
		for (RosterEntry entry : arrived)
		{
			if (entry.getJoinDate() == null)
			{
				continue;
			}
			final List<SavedMember> candidates = departed.stream()
				.filter(m -> sameDateAndRank(m.toRosterEntry(), entry))
				.collect(Collectors.toList());
			final long rivals = arrived.stream().filter(other -> sameDateAndRank(other, entry)).count();
			if (candidates.size() == 1 && rivals == 1)
			{
				renames.put(entry, candidates.get(0));
			}
		}
		return renames;
	}

	private static boolean sameDateAndRank(RosterEntry a, RosterEntry b)
	{
		return Objects.equals(a.getJoinDate(), b.getJoinDate()) && Objects.equals(a.getRank(), b.getRank());
	}

	/** Notes that these players are online now. Anyone not on the roster, such as a guest, is skipped. */
	void markSeen(Collection<String> names, long now)
	{
		for (String name : names)
		{
			members.computeIfPresent(ConfigText.normalize(name), (k, m) -> m.withLastSeen(now));
		}
	}

	boolean markSpoke(String name, long now)
	{
		return members.computeIfPresent(ConfigText.normalize(name),
			(k, m) -> m.withLastSeen(now).withLastSpoke(now)) != null;
	}

	void markWatched(LocalDate day)
	{
		watchedDays.add(day.toEpochDay());
	}

	/**
	 * Folds in what another client running the same clan has saved since, so two clients open at
	 * once do not wipe out each other's activity.
	 */
	void absorb(ClanRecord other)
	{
		for (Map.Entry<String, SavedMember> entry : other.members.entrySet())
		{
			final SavedMember theirs = entry.getValue();
			members.computeIfPresent(entry.getKey(), (k, ours) -> ours
				.withFirstNoticed(Math.min(ours.getFirstNoticed(), theirs.getFirstNoticed()))
				.withLastSeen(Math.max(ours.getLastSeen(), theirs.getLastSeen()))
				.withLastSpoke(Math.max(ours.getLastSpoke(), theirs.getLastSpoke())));
		}

		// Both clients notice the same change moments apart, so match on the day rather than the time.
		final Set<HistoryEvent> known = history.stream().map(ClanRecord::byDay).collect(Collectors.toCollection(HashSet::new));
		final Set<HistoryEvent> missing = new LinkedHashSet<>(other.history);
		missing.removeIf(e -> known.contains(byDay(e)));
		history.addAll(missing);
		history.sort(Comparator.comparingLong(HistoryEvent::getTime));

		watchedDays.addAll(other.watchedDays);
		trim();
	}

	private static HistoryEvent byDay(HistoryEvent event)
	{
		final long day = Instant.ofEpochMilli(event.getTime()).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay();
		return new HistoryEvent(event.getType(), day, event.getName(), event.getFrom(), event.getTo());
	}

	private void trim()
	{
		if (history.size() > MAX_HISTORY)
		{
			history = new ArrayList<>(history.subList(history.size() - MAX_HISTORY, history.size()));
		}
		final TreeSet<Long> days = new TreeSet<>(watchedDays);
		while (days.size() > MAX_WATCHED_DAYS)
		{
			days.pollFirst();
		}
		watchedDays = days;
	}
}
