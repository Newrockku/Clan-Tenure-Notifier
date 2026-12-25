package com.clantenure;

import java.time.LocalDate;
import java.util.Collection;
import java.util.concurrent.TimeUnit;
import javax.annotation.Nullable;

/**
 * Answers questions about who has been around. Only covers what this client saw while logged in, so
 * wording here says "seen" and never claims someone is inactive.
 */
final class Activity
{
	private Activity()
	{
	}

	/**
	 * True when nobody has seen this member for the given number of days. Someone never seen counts
	 * from when they were first noticed, so a new install does not call the whole clan quiet.
	 */
	static boolean isQuiet(@Nullable SavedMember member, int days, long now)
	{
		return member != null
			&& now - Math.max(member.getLastSeen(), member.getFirstNoticed()) >= TimeUnit.DAYS.toMillis(days);
	}

	/** How many of the last so many days, today included, the user was online to see anyone. */
	static int daysWatched(Collection<Long> watchedDays, int days, LocalDate today)
	{
		final long last = today.toEpochDay();
		return (int) watchedDays.stream().filter(d -> d <= last && d > last - days).count();
	}

	static String describe(@Nullable SavedMember member, long now)
	{
		if (member == null)
		{
			return "";
		}
		if (member.getLastSeen() == 0)
		{
			return "not seen in " + span(now - member.getFirstNoticed()) + " of tracking";
		}
		return "seen " + ago(member.getLastSeen(), now);
	}

	static String ago(long time, long now)
	{
		final long elapsed = now - time;
		return elapsed < TimeUnit.MINUTES.toMillis(3) ? "just now" : span(elapsed) + " ago";
	}

	private static String span(long millis)
	{
		final long minutes = Math.max(0, TimeUnit.MILLISECONDS.toMinutes(millis));
		if (minutes < 60)
		{
			return minutes + "m";
		}
		return minutes < 48 * 60 ? minutes / 60 + "h" : minutes / (24 * 60) + "d";
	}
}
