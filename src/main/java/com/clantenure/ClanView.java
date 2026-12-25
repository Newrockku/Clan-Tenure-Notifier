package com.clantenure;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.Builder;
import lombok.Value;

/**
 * Everything the panel draws from: the evaluated roster plus what is remembered about the clan.
 * Built on the client thread and never changed afterwards, so Swing can read it freely.
 */
@Value
@Builder
class ClanView
{
	ClanSnapshot snapshot;

	RankLadder ladder;

	/** Keyed on normalised name. Empty until the saved record has loaded. */
	@Builder.Default
	Map<String, SavedMember> saved = Collections.emptyMap();

	/** Oldest first. */
	@Builder.Default
	List<HistoryEvent> history = Collections.emptyList();

	/** Promotions made recently, whoever made them. */
	@Builder.Default
	List<Promotion> promoted = Collections.emptyList();

	/** Normalised names that have an ignore or manual join date set. */
	@Builder.Default
	Set<String> exceptionNames = Collections.emptySet();

	/** When the roster was last saved, or 0. */
	long savedAt;

	int daysWatched;
	int soonDays;
	int quietDays;
	String announcementTitle;

	/** In UTC, to match how tenure is counted. */
	LocalDate today;
	long now;

	@Nullable
	SavedMember savedFor(MemberTenure member)
	{
		return saved.get(ConfigText.normalize(member.getName()));
	}
}
