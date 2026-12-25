package com.clantenure;

import java.time.LocalDate;
import javax.annotation.Nullable;
import lombok.Value;

/**
 * One row of the clan roster as the game reports it, before any config is applied.
 */
@Value
class RosterEntry
{
	String name;

	@Nullable
	LocalDate joinDate;

	@Nullable
	String rank;
}
