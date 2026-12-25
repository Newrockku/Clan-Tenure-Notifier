package com.clantenure;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * The views offered by the panel and the export.
 */
@RequiredArgsConstructor
enum MemberFilter
{
	DUE("Due promotion"),
	SOON("Due soon"),
	OVER("Over-ranked"),
	QUIET("Quiet"),
	ANNIVERSARY("Anniversaries"),
	TRACKED("All tracked"),
	IGNORED("Ignored"),
	EVERYONE("Everyone");

	private final String label;

	boolean accepts(MemberTenure member, ClanView view)
	{
		final TenureStatus status = member.getStatus();
		switch (this)
		{
			case DUE:
				return status == TenureStatus.DUE_PROMOTION;
			case SOON:
				return member.isDueWithin(view.getSoonDays());
			case OVER:
				return status == TenureStatus.OVER_RANKED;
			case QUIET:
				return status != TenureStatus.IGNORED
					&& Activity.isQuiet(view.savedFor(member), view.getQuietDays(), view.getNow());
			case ANNIVERSARY:
				final long days = member.daysUntilAnniversary(view.getToday());
				return status != TenureStatus.IGNORED && days >= 0 && days <= view.getSoonDays();
			case TRACKED:
				return status != TenureStatus.NOT_TRACKED && status != TenureStatus.IGNORED;
			case IGNORED:
				return status == TenureStatus.IGNORED;
			default:
				return true;
		}
	}

	/** These three only make sense in one order, so the panel hides its sort choice for them. */
	boolean hasOwnOrder()
	{
		return this == SOON || this == QUIET || this == ANNIVERSARY;
	}

	/** Members in this view, in its own order where it has one and roster order otherwise. */
	List<MemberTenure> select(ClanView view)
	{
		final List<MemberTenure> members = view.getSnapshot().getMembers().stream()
			.filter(m -> accepts(m, view))
			.collect(Collectors.toList());
		if (this == SOON)
		{
			members.sort(Comparator.comparingLong(MemberTenure::getDaysUntilNext));
		}
		else if (this == ANNIVERSARY)
		{
			members.sort(Comparator.comparingLong(m -> m.daysUntilAnniversary(view.getToday())));
		}
		else if (this == QUIET)
		{
			members.sort(Comparator.comparingLong(m ->
			{
				final SavedMember saved = view.savedFor(m);
				return saved == null ? 0 : Math.max(saved.getLastSeen(), saved.getFirstNoticed());
			}));
		}
		return members;
	}

	@Override
	public String toString()
	{
		return label;
	}
}
