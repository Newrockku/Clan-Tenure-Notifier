package com.clantenure;

import javax.annotation.Nullable;
import lombok.Value;

/**
 * A change noticed between two looks at the roster. The time is when it was noticed, which can be
 * well after it happened if the client was closed.
 */
@Value
class HistoryEvent
{
	enum Type
	{
		JOINED,
		LEFT,
		/** Same name, new join date: they left and came back between looks. */
		REJOINED,
		/** Inferred from a matching join date and rank, never certain. */
		RENAMED,
		RANK_CHANGED
	}

	Type type;

	long time;

	/** The member's name; for a rename, their new name. */
	String name;

	/** Old rank or old name. */
	@Nullable
	String from;

	/** New rank. */
	@Nullable
	String to;

	String describe()
	{
		switch (type)
		{
			case JOINED:
				return "Joined the clan" + (to == null ? "" : " as " + to);
			case LEFT:
				return "Left the clan" + (from == null ? "" : " (was " + from + ")");
			case REJOINED:
				return "Left and rejoined";
			case RENAMED:
				return "Probably renamed from " + from;
			default:
				return from + " -> " + to;
		}
	}
}
