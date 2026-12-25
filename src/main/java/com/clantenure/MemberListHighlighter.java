package com.clantenure;

import java.awt.Color;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.runelite.api.widgets.Widget;

/**
 * Colours names in the in-game Clan Settings members list. Only the text colour is touched: nothing
 * is added, moved or made clickable. Client thread only.
 */
class MemberListHighlighter
{
	private static final Pattern TAGS = Pattern.compile("<[^>]*>");

	/** Normalised name to colour. */
	private Map<String, Integer> colors = Collections.emptyMap();

	/** Widget text to colour, or null for none, so names are only normalised once. */
	private final Map<String, Integer> colorByText = new HashMap<>();

	/** The game's own colour for each name we have changed, to put back later. */
	private final Map<Widget, Integer> originals = new IdentityHashMap<>();

	void setColors(Map<String, Color> colorByName)
	{
		final Map<String, Integer> rgb = new HashMap<>();
		colorByName.forEach((name, color) -> rgb.put(name, color.getRGB() & 0xFFFFFF));
		colors = rgb;
		colorByText.clear();
	}

	/**
	 * Called every client tick, since the game redraws the list whenever it is sorted or searched.
	 * Does nothing unless the list is open.
	 */
	void apply(@Nullable Widget nameColumn)
	{
		if (nameColumn == null)
		{
			originals.clear();
			return;
		}
		if (nameColumn.isHidden() || (colors.isEmpty() && originals.isEmpty()))
		{
			return;
		}
		final Widget[] children = nameColumn.getChildren();
		if (children == null)
		{
			return;
		}
		for (Widget child : children)
		{
			if (child != null)
			{
				color(child);
			}
		}
	}

	private void color(Widget widget)
	{
		final String text = widget.getText();
		if (text == null || text.isEmpty())
		{
			return;
		}
		if (!colorByText.containsKey(text))
		{
			colorByText.put(text, colors.get(ConfigText.normalize(TAGS.matcher(text).replaceAll(""))));
		}

		final Integer wanted = colorByText.get(text);
		if (wanted != null)
		{
			originals.putIfAbsent(widget, widget.getTextColor());
			if (widget.getTextColor() != wanted)
			{
				widget.setTextColor(wanted);
			}
			return;
		}

		// The list reuses its rows, so one coloured for somebody else needs its own colour back.
		final Integer original = originals.remove(widget);
		if (original != null)
		{
			widget.setTextColor(original);
		}
	}
}
