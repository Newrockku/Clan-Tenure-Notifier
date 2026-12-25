package com.clantenure;

import java.awt.Color;
import java.lang.reflect.Proxy;
import java.util.Collections;
import net.runelite.api.widgets.Widget;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class MemberListHighlighterTest
{
	private static final int GAME_COLOR = 0xFF981F;
	private static final int GREEN = 0x00FF00;

	/** Just enough of a widget to hold text, a colour and children. */
	private static class FakeWidget
	{
		private String text;
		private int color = GAME_COLOR;
		private Widget[] children;

		private final Widget widget = (Widget) Proxy.newProxyInstance(Widget.class.getClassLoader(),
			new Class<?>[]{Widget.class}, (proxy, method, args) ->
			{
				switch (method.getName())
				{
					case "getText":
						return text;
					case "getTextColor":
						return color;
					case "setTextColor":
						color = (Integer) args[0];
						return proxy;
					case "getChildren":
						return children;
					case "isHidden":
						return false;
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	private final FakeWidget first = new FakeWidget();
	private final FakeWidget second = new FakeWidget();
	private final FakeWidget column = new FakeWidget();
	private final MemberListHighlighter highlighter = new MemberListHighlighter();

	public MemberListHighlighterTest()
	{
		first.text = "<img=2>Some\u00A0Player";
		second.text = "Other";
		column.children = new Widget[]{first.widget, null, second.widget};
		highlighter.setColors(Collections.singletonMap("some player", new Color(GREEN)));
	}

	@Test
	public void onlyListedNamesAreColoured()
	{
		highlighter.apply(column.widget);

		assertEquals(GREEN, first.color);
		assertEquals(GAME_COLOR, second.color);
	}

	@Test
	public void coloursFollowTheNameWhenTheListIsSorted()
	{
		highlighter.apply(column.widget);
		first.text = "Other";
		second.text = "Some Player";
		highlighter.apply(column.widget);

		assertEquals(GAME_COLOR, first.color);
		assertEquals(GREEN, second.color);
	}

	@Test
	public void turningItOffPutsTheGameColourBack()
	{
		highlighter.apply(column.widget);
		highlighter.setColors(Collections.emptyMap());
		highlighter.apply(column.widget);

		assertEquals(GAME_COLOR, first.color);
	}

	@Test
	public void closedListIsHarmless()
	{
		highlighter.apply(null);
		column.children = null;
		highlighter.apply(column.widget);
	}
}
