package com.clantenure;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import javax.annotation.Nullable;
import lombok.Value;

/**
 * One clan member, evaluated against the tenure ladder.
 */
@Value
public class MemberTenure
{
	String name;

	/**
	 * Null when the roster gave us no join date, in which case the status is
	 * {@link TenureStatus#UNKNOWN} and the tenure is 0.
	 */
	@Nullable
	LocalDate joinDate;

	long tenureDays;

	/**
	 * The member's current clan title, or null if their rank has no title configured in-game.
	 */
	@Nullable
	String currentRank;

	/**
	 * The rank their tenure earns. Null when the member is not on the ladder, or has no join date.
	 */
	@Nullable
	String earnedRank;

	TenureStatus status;

	/**
	 * True when {@link #joinDate} came from the manual join date config rather than the game.
	 */
	boolean joinDateOverridden;

	/**
	 * The rank they are counting towards. Null at the top of the ladder, or when tenure does not
	 * apply to them.
	 */
	@Nullable
	String nextRank;

	/** Days until {@link #nextRank} is earned, or 0 when there is none. */
	long daysUntilNext;

	/**
	 * On the right rank for now, with the next one no more than this many days away.
	 */
	boolean isDueWithin(int days)
	{
		return status == TenureStatus.CORRECT && nextRank != null && daysUntilNext <= days;
	}

	/**
	 * Days until their next yearly clan anniversary, 0 being today, or -1 if they joined today or
	 * there is no join date.
	 */
	long daysUntilAnniversary(LocalDate today)
	{
		final LocalDate next = nextAnniversary(today);
		return next == null ? -1 : ChronoUnit.DAYS.between(today, next);
	}

	/** How many years their next anniversary marks. */
	int anniversaryYears(LocalDate today)
	{
		final LocalDate next = nextAnniversary(today);
		return next == null ? 0 : next.getYear() - joinDate.getYear();
	}

	@Nullable
	private LocalDate nextAnniversary(LocalDate today)
	{
		if (joinDate == null || !joinDate.isBefore(today))
		{
			return null;
		}
		// Always counted from the join date, so 29 February lands on the 28th only in short years.
		final int years = today.getYear() - joinDate.getYear();
		final LocalDate thisYear = joinDate.plusYears(years);
		return years > 0 && !thisYear.isBefore(today) ? thisYear : joinDate.plusYears(years + 1);
	}
}
