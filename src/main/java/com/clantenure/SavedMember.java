package com.clantenure;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import javax.annotation.Nullable;
import lombok.Value;
import lombok.With;

/**
 * What is remembered about one member between sessions. Immutable, so it can be shared with the
 * panel. Times are epoch milliseconds, with 0 meaning never.
 */
@Value
@With
class SavedMember
{
	String name;

	/** ISO date, kept as text so the file does not depend on how Gson handles LocalDate. */
	@Nullable
	String joinDate;

	@Nullable
	String rank;

	/** When this member was first noticed, which is as far back as activity can be known. */
	long firstNoticed;

	long lastSeen;

	long lastSpoke;

	RosterEntry toRosterEntry()
	{
		return new RosterEntry(name, parseDate(joinDate), rank);
	}

	@Nullable
	private static LocalDate parseDate(@Nullable String date)
	{
		if (date == null)
		{
			return null;
		}
		try
		{
			return LocalDate.parse(date);
		}
		catch (DateTimeParseException e)
		{
			return null;
		}
	}
}
