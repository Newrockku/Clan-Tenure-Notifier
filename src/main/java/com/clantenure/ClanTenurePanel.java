package com.clantenure;

import com.google.gson.Gson;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.materialtabs.MaterialTab;
import net.runelite.client.ui.components.materialtabs.MaterialTabGroup;

/**
 * Side panel with three tabs: members against the ladder, what has changed in the clan, and export.
 */
class ClanTenurePanel extends PluginPanel
{
	interface Actions
	{
		void refresh();

		/** Points a renamed member's ignore entry and manual join date at their new name. */
		void moveExceptions(String oldName, String newName);
	}

	/**
	 * Rendering hundreds of rows is pointless in a 225px sidebar; the export covers bulk review.
	 */
	private static final int MAX_ROWS = 300;

	private static final int DISCORD_LIMIT = 2000;

	private enum Sort
	{
		LONGEST("Longest tenure"),
		SHORTEST("Shortest tenure"),
		NAME("Name (A-Z)");

		private final String label;

		Sort(String label)
		{
			this.label = label;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	private enum HistoryFilter
	{
		ALL("All changes"),
		MEMBERSHIP("Joins and leaves"),
		RANKS("Rank changes");

		private final String label;

		HistoryFilter(String label)
		{
			this.label = label;
		}

		boolean accepts(HistoryEvent event)
		{
			return this == ALL || (this == RANKS) == (event.getType() == HistoryEvent.Type.RANK_CHANGED);
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	private final Actions actions;
	private final Gson gson;

	private final JLabel summaryLabel = new JLabel();
	private final JPanel warningPanel = column();

	private final JComboBox<MemberFilter> filterBox = new JComboBox<>(MemberFilter.values());
	private final JComboBox<Sort> sortBox = new JComboBox<>(Sort.values());
	private final JPanel sortRow = labelled("Sort", sortBox);
	private final JButton announceButton = new JButton("Copy announcement");
	private final JPanel memberList = column();

	private final JComboBox<HistoryFilter> historyBox = new JComboBox<>(HistoryFilter.values());
	private final JPanel historyList = column();

	private final JComboBox<MemberFilter> exportFilterBox = new JComboBox<>(MemberFilter.values());
	private final JComboBox<RosterExport.Format> formatBox = new JComboBox<>(RosterExport.Format.values());
	private final JLabel exportStatus = new JLabel();

	private final MaterialTab membersTab;
	private final MaterialTab historyTab;

	@Nullable
	private ClanView view;

	ClanTenurePanel(Actions actions, Gson gson)
	{
		super(true);
		this.actions = actions;
		this.gson = gson;

		setBorder(new EmptyBorder(8, 8, 8, 8));
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		setLayout(new BorderLayout(0, 8));

		final JPanel display = new JPanel(new BorderLayout());
		display.setBackground(ColorScheme.DARK_GRAY_COLOR);

		final MaterialTabGroup tabs = new MaterialTabGroup(display);
		tabs.setLayout(new GridLayout(1, 3, 4, 0));
		tabs.setAlignmentX(LEFT_ALIGNMENT);
		membersTab = tab("Members", tabs, buildMembersTab());
		historyTab = tab("History", tabs, buildHistoryTab());
		final MaterialTab exportTab = tab("Export", tabs, buildExportTab());
		// Hidden tabs are not kept up to date, so each is drawn as it is opened.
		membersTab.setOnSelectEvent(() -> renderLater(this::renderMembers));
		historyTab.setOnSelectEvent(() -> renderLater(this::renderHistory));
		exportTab.setOnSelectEvent(() -> renderLater(() -> exportStatus.setText(" ")));

		add(buildHeader(tabs), BorderLayout.NORTH);
		add(display, BorderLayout.CENTER);

		tabs.select(membersTab);
	}

	private static MaterialTab tab(String name, MaterialTabGroup group, JPanel content)
	{
		final MaterialTab tab = new MaterialTab(name, group, content);
		group.addTab(tab);
		return tab;
	}

	private boolean renderLater(Runnable render)
	{
		render.run();
		return true;
	}

	private JPanel buildHeader(MaterialTabGroup tabs)
	{
		final JPanel header = column();

		final JLabel title = new JLabel("Clan Tenure Ranks");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		title.setAlignmentX(LEFT_ALIGNMENT);
		header.add(title);

		style(summaryLabel, ColorScheme.LIGHT_GRAY_COLOR);
		summaryLabel.setBorder(new EmptyBorder(4, 0, 6, 0));
		header.add(summaryLabel);

		header.add(warningPanel);
		header.add(tabs);
		return header;
	}

	private JPanel buildMembersTab()
	{
		filterBox.setSelectedItem(MemberFilter.DUE);
		filterBox.setMaximumRowCount(MemberFilter.values().length);
		filterBox.addActionListener(e -> renderMembers());
		sortBox.addActionListener(e -> renderMembers());

		final JButton refreshButton = button("Refresh", "Re-read the clan roster from the client", actions::refresh);
		final JButton copyButton = button("Copy CSV", "Copy the members in this view to the clipboard as CSV",
			() -> copy(RosterExport.csv(visibleMembers(), view == null ? Collections.emptyMap() : view.getSaved())));

		announceButton.setFocusable(false);
		announceButton.setToolTipText("Copy a Discord message naming everyone promoted in the last 12 hours");
		announceButton.addActionListener(e -> copyAnnouncement());
		final JPanel announceRow = new JPanel(new BorderLayout());
		announceRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
		announceRow.setAlignmentX(LEFT_ALIGNMENT);
		announceRow.setBorder(new EmptyBorder(4, 0, 0, 0));
		announceRow.add(announceButton);

		return tabContent(memberList, labelled("Show", filterBox), sortRow, pair(refreshButton, copyButton), announceRow);
	}

	private JPanel buildHistoryTab()
	{
		historyBox.addActionListener(e -> renderHistory());
		return tabContent(historyList, labelled("Show", historyBox));
	}

	private JPanel buildExportTab()
	{
		exportFilterBox.setSelectedItem(MemberFilter.EVERYONE);
		exportFilterBox.setMaximumRowCount(MemberFilter.values().length);
		style(exportStatus, ColorScheme.LIGHT_GRAY_COLOR);
		exportStatus.setBorder(new EmptyBorder(8, 0, 0, 0));

		return tabContent(column(),
			labelled("Who", exportFilterBox),
			labelled("As", formatBox),
			pair(button("Copy", "Copy to the clipboard", this::copyExport),
				button("Save file", "Choose where to save it", this::saveExport)),
			exportStatus);
	}

	void display(ClanView view)
	{
		this.view = view;
		summaryLabel.setText(buildSummary(view));

		warningPanel.removeAll();
		for (String warning : view.getSnapshot().getWarnings())
		{
			warningPanel.add(buildWarning(warning));
		}

		if (membersTab.isSelected())
		{
			renderMembers();
		}
		else if (historyTab.isSelected())
		{
			renderHistory();
		}
		revalidate();
		repaint();
	}

	private static String buildSummary(ClanView view)
	{
		final ClanSnapshot snapshot = view.getSnapshot();
		switch (snapshot.getState())
		{
			case LOGGED_OUT:
				return "Not logged in.";
			case NO_CLAN:
				return "You are not in a clan.";
			case NO_LADDER:
				return "No eligible ranks configured.";
			case NO_JOIN_DATES:
				return "Join dates not loaded yet.";
			default:
				break;
		}

		final String clan = snapshot.getClanName() == null ? "Clan" : snapshot.getClanName();
		final long ignored = snapshot.count(TenureStatus.IGNORED);
		return "<html>" + escape(clan) + "<br>" + snapshot.trackedCount() + " tracked, "
			+ snapshot.count(TenureStatus.DUE_PROMOTION) + " due, "
			+ snapshot.count(TenureStatus.OVER_RANKED) + " over-ranked"
			+ (ignored > 0 ? "<br>" + ignored + " ignored" : "")
			+ (snapshot.getState() == ClanSnapshot.State.OFFLINE
				? "<br>Logged out: roster saved " + Activity.ago(view.getSavedAt(), view.getNow()) : "")
			+ "</html>";
	}

	// Members tab

	private MemberFilter memberFilter()
	{
		return (MemberFilter) filterBox.getSelectedItem();
	}

	private List<MemberTenure> visibleMembers()
	{
		if (view == null)
		{
			return Collections.emptyList();
		}
		final List<MemberTenure> members = memberFilter().select(view);
		if (!memberFilter().hasOwnOrder())
		{
			members.sort(comparator((Sort) sortBox.getSelectedItem()));
		}
		return members;
	}

	private static Comparator<MemberTenure> comparator(Sort sort)
	{
		if (sort == Sort.NAME)
		{
			return Comparator.comparing(m -> m.getName().toLowerCase(Locale.ROOT));
		}
		final Comparator<MemberTenure> byDays = Comparator.comparingLong(MemberTenure::getTenureDays);
		return sort == Sort.SHORTEST ? byDays : byDays.reversed();
	}

	private void renderMembers()
	{
		final MemberFilter filter = memberFilter();
		sortRow.setVisible(!filter.hasOwnOrder());
		memberList.removeAll();

		final List<Promotion> promoted = view == null ? Collections.emptyList() : view.getPromoted();
		announceButton.setVisible(filter == MemberFilter.DUE && !promoted.isEmpty());

		if (view == null)
		{
			memberList.add(buildMessage("Log in to load your clan roster."));
		}
		else
		{
			final List<MemberTenure> members = visibleMembers();
			if (filter == MemberFilter.DUE && !promoted.isEmpty())
			{
				memberList.add(buildMessage(promoted.size() + " promoted in the last 12 hours, "
					+ members.size() + " still to do."));
			}
			if (filter == MemberFilter.QUIET && !view.getSaved().isEmpty())
			{
				memberList.add(buildMessage("Not seen for " + view.getQuietDays() + "+ days. You were online on "
					+ view.getDaysWatched() + " of those days. Anyone on while you were not is missed."));
			}
			if (members.isEmpty())
			{
				memberList.add(buildMessage(emptyMessage(filter)));
			}
			members.stream().limit(MAX_ROWS).forEach(m -> memberList.add(buildMember(m, filter)));
			if (members.size() > MAX_ROWS)
			{
				memberList.add(buildMessage("Showing the first " + MAX_ROWS + " of " + members.size()
					+ ". Use Copy CSV for the full list."));
			}
			if (filter == MemberFilter.DUE)
			{
				for (Promotion promotion : promoted)
				{
					memberList.add(buildRow(promotion.getName(), ColorScheme.MEDIUM_GRAY_COLOR.brighter(),
						line("Done: " + promotion.getFrom() + " -> " + promotion.getTo(),
							TenureStatus.CORRECT.getColor())));
				}
			}
		}

		memberList.revalidate();
		memberList.repaint();
	}

	private String emptyMessage(MemberFilter filter)
	{
		switch (view.getSnapshot().getState())
		{
			case LOGGED_OUT:
				return "Log in to load your clan roster.";
			case NO_CLAN:
				return "This account is not in a clan.";
			case NO_LADDER:
				return "Add your rank ladder under Eligible ranks in the plugin config.";
			case NO_JOIN_DATES:
				return "The roster loaded without join dates. Open the Clan tab in-game, then press Refresh.";
			default:
				break;
		}

		switch (filter)
		{
			case DUE:
				return "Nobody is due a promotion.";
			case SOON:
				return "Nobody is due in the next " + view.getSoonDays() + " days.";
			case OVER:
				return "Nobody is over-ranked.";
			case QUIET:
				return "Nobody has gone quiet. Tracking starts when a member is first seen on the roster.";
			case ANNIVERSARY:
				return "No anniversaries in the next " + view.getSoonDays() + " days.";
			case IGNORED:
				return "No ignored members. Add names under Member exceptions in the plugin config.";
			default:
				return "No members match this filter.";
		}
	}

	private JPanel buildMember(MemberTenure member, MemberFilter filter)
	{
		final List<JLabel> lines = new ArrayList<>();
		lines.add(line(tenureText(member), ColorScheme.LIGHT_GRAY_COLOR));
		lines.add(line(rankText(member), member.getStatus().getColor()));
		if (filter == MemberFilter.SOON)
		{
			lines.add(line(member.getNextRank() + " in " + days(member.getDaysUntilNext()),
				TenureStatus.DUE_PROMOTION.getColor()));
		}
		if (filter == MemberFilter.ANNIVERSARY)
		{
			final long left = member.daysUntilAnniversary(view.getToday());
			final int years = member.anniversaryYears(view.getToday());
			lines.add(line(years + (years == 1 ? " year " : " years ") + (left == 0 ? "today" : "in " + days(left)),
				TenureStatus.DUE_PROMOTION.getColor()));
		}
		final String activity = Activity.describe(view.savedFor(member), view.getNow());
		if (!activity.isEmpty())
		{
			lines.add(line(activity, ColorScheme.MEDIUM_GRAY_COLOR.brighter()));
		}
		return buildRow(member.getName(), Color.WHITE, lines.toArray(new JLabel[0]));
	}

	private static String days(long days)
	{
		return days + (days == 1 ? " day" : " days");
	}

	private static String tenureText(MemberTenure member)
	{
		if (member.getJoinDate() == null)
		{
			return "join date unknown";
		}
		// Ignored members are not evaluated, so their day count is meaningless - show only the date.
		if (member.getStatus() == TenureStatus.IGNORED)
		{
			return "joined " + member.getJoinDate();
		}
		return member.getTenureDays() + "d  -  joined " + member.getJoinDate()
			+ (member.isJoinDateOverridden() ? "  (manual)" : "");
	}

	private static String rankText(MemberTenure member)
	{
		final String current = member.getCurrentRank() == null ? "no rank" : member.getCurrentRank();
		switch (member.getStatus())
		{
			case DUE_PROMOTION:
				return current + " -> " + member.getEarnedRank();
			case OVER_RANKED:
				return current + "  (earns " + member.getEarnedRank() + ")";
			case NOT_TRACKED:
				return current + "  (not tracked)";
			case IGNORED:
				return current + "  (ignored)";
			default:
				return current;
		}
	}

	private void copyAnnouncement()
	{
		if (view != null)
		{
			copy(Promotion.announcement(view.getAnnouncementTitle(), view.getPromoted(), view.getLadder()));
		}
	}

	// History tab

	private void renderHistory()
	{
		historyList.removeAll();
		final HistoryFilter filter = (HistoryFilter) historyBox.getSelectedItem();
		final List<HistoryEvent> events = view == null ? new ArrayList<>() : view.getHistory().stream()
			.filter(filter::accepts)
			.collect(Collectors.toList());
		Collections.reverse(events);

		if (events.isEmpty())
		{
			historyList.add(buildMessage("Nothing yet. Joins, leaves, name changes and rank changes appear here as "
				+ "they are noticed, including ones made while you were offline."));
		}
		events.stream().limit(MAX_ROWS).forEach(e -> historyList.add(buildEvent(e)));
		if (events.size() > MAX_ROWS)
		{
			historyList.add(buildMessage("Showing the latest " + MAX_ROWS + " of " + events.size() + "."));
		}
		historyList.revalidate();
		historyList.repaint();
	}

	private JPanel buildEvent(HistoryEvent event)
	{
		final JPanel row = buildRow(event.getName(), Color.WHITE,
			line(event.describe(), eventColor(event)),
			line("noticed " + Instant.ofEpochMilli(event.getTime()).atZone(ZoneId.systemDefault()).toLocalDate(),
				ColorScheme.MEDIUM_GRAY_COLOR.brighter()));

		if (event.getType() == HistoryEvent.Type.RENAMED
			&& view.getExceptionNames().contains(ConfigText.normalize(event.getFrom())))
		{
			final JButton move = button("Move exceptions",
				"Point the ignore entry or manual join date for " + event.getFrom() + " at " + event.getName(),
				() -> actions.moveExceptions(event.getFrom(), event.getName()));
			row.add(move, BorderLayout.SOUTH);
			row.setBorder(new EmptyBorder(0, 0, 3, 0));
		}
		return row;
	}

	private static Color eventColor(HistoryEvent event)
	{
		switch (event.getType())
		{
			case JOINED:
				return TenureStatus.DUE_PROMOTION.getColor();
			case LEFT:
				return TenureStatus.UNKNOWN.getColor();
			case RANK_CHANGED:
				return ColorScheme.LIGHT_GRAY_COLOR;
			default:
				return TenureStatus.OVER_RANKED.getColor();
		}
	}

	// Export tab

	/** The export as text, or null with a reason shown if there is nobody to export. */
	@Nullable
	private String buildExport()
	{
		final List<MemberTenure> members = view == null ? Collections.emptyList()
			: ((MemberFilter) exportFilterBox.getSelectedItem()).select(view);
		if (members.isEmpty())
		{
			setExportStatus("There is nobody to export.");
			return null;
		}
		return RosterExport.export(format(), view.getSnapshot().getClanName(), members, view.getSaved(),
			view.getLadder(), gson);
	}

	private RosterExport.Format format()
	{
		return (RosterExport.Format) formatBox.getSelectedItem();
	}

	private void copyExport()
	{
		final String text = buildExport();
		if (text == null)
		{
			return;
		}
		copy(text);
		setExportStatus(format() == RosterExport.Format.DISCORD && text.length() > DISCORD_LIMIT
			? "Copied, but it is " + text.length() + " characters. Discord allows " + DISCORD_LIMIT
				+ ", so post it in parts or save it as a file."
			: "Copied.");
	}

	private void saveExport()
	{
		final String text = buildExport();
		if (text == null)
		{
			return;
		}
		final String clan = view.getSnapshot().getClanName().replaceAll("[^A-Za-z0-9]+", "-");
		final JFileChooser chooser = new JFileChooser();
		chooser.setSelectedFile(new File(clan + "-" + view.getToday() + "." + format().getExtension()));
		if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION)
		{
			return;
		}
		final File file = chooser.getSelectedFile();
		if (file.exists() && JOptionPane.showConfirmDialog(this, file.getName() + " already exists. Replace it?",
			"Save roster", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION)
		{
			return;
		}
		try
		{
			Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
			setExportStatus("Saved " + file.getName() + ".");
		}
		catch (IOException e)
		{
			setExportStatus("Could not save: " + e.getMessage());
		}
	}

	private void setExportStatus(String text)
	{
		exportStatus.setText(wrap(text));
	}

	// Building blocks

	private static void copy(String text)
	{
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
	}

	private static JPanel column()
	{
		final JPanel panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setBackground(ColorScheme.DARK_GRAY_COLOR);
		panel.setAlignmentX(LEFT_ALIGNMENT);
		return panel;
	}

	private static JPanel tabContent(JPanel list, Component... controls)
	{
		final JPanel top = column();
		for (Component control : controls)
		{
			top.add(control);
		}

		final JPanel listWrapper = new JPanel(new BorderLayout());
		listWrapper.setBackground(ColorScheme.DARK_GRAY_COLOR);
		listWrapper.add(list, BorderLayout.NORTH);

		final JPanel content = new JPanel(new BorderLayout(0, 8));
		content.setBackground(ColorScheme.DARK_GRAY_COLOR);
		content.add(top, BorderLayout.NORTH);
		content.add(listWrapper, BorderLayout.CENTER);
		return content;
	}

	private static JPanel labelled(String text, JComboBox<?> box)
	{
		box.setFocusable(false);
		final JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setBackground(ColorScheme.DARK_GRAY_COLOR);
		row.setBorder(new EmptyBorder(2, 0, 2, 0));
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));

		final JLabel label = new JLabel(text);
		style(label, ColorScheme.LIGHT_GRAY_COLOR);
		label.setPreferredSize(new Dimension(34, 0));

		row.add(label, BorderLayout.WEST);
		row.add(box, BorderLayout.CENTER);
		return row;
	}

	private static JButton button(String text, String tooltip, Runnable action)
	{
		final JButton button = new JButton(text);
		button.setFocusable(false);
		button.setToolTipText(tooltip);
		button.addActionListener(e -> action.run());
		return button;
	}

	private static JPanel pair(JButton left, JButton right)
	{
		final JPanel buttons = new JPanel(new GridLayout(1, 2, 4, 0));
		buttons.setBackground(ColorScheme.DARK_GRAY_COLOR);
		buttons.setBorder(new EmptyBorder(6, 0, 0, 0));
		buttons.setAlignmentX(LEFT_ALIGNMENT);
		buttons.add(left);
		buttons.add(right);
		return buttons;
	}

	private static void style(JLabel label, Color color)
	{
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		label.setAlignmentX(LEFT_ALIGNMENT);
	}

	private static JLabel line(String text, Color color)
	{
		final JLabel label = new JLabel(text);
		style(label, color);
		return label;
	}

	private static JPanel buildRow(String title, Color titleColor, JLabel... lines)
	{
		final JPanel row = column();
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 3, 0, ColorScheme.DARK_GRAY_COLOR),
			new EmptyBorder(5, 7, 5, 7)));

		final JLabel name = new JLabel(title);
		name.setFont(FontManager.getRunescapeBoldFont());
		name.setForeground(titleColor);
		name.setAlignmentX(LEFT_ALIGNMENT);
		row.add(name);
		for (JLabel line : lines)
		{
			row.add(line);
		}
		return fullWidth(row);
	}

	private static JPanel buildWarning(String text)
	{
		final JPanel panel = new JPanel(new BorderLayout());
		panel.setBackground(new Color(70, 50, 20));
		panel.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 1, 0, ColorScheme.DARK_GRAY_COLOR),
			new EmptyBorder(4, 6, 4, 6)));
		panel.setAlignmentX(LEFT_ALIGNMENT);
		panel.add(line(wrap(text), new Color(255, 190, 100)), BorderLayout.CENTER);
		return panel;
	}

	private static JPanel buildMessage(String text)
	{
		final JPanel panel = new JPanel(new BorderLayout());
		panel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		panel.setAlignmentX(LEFT_ALIGNMENT);
		panel.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 3, 0, ColorScheme.DARK_GRAY_COLOR),
			new EmptyBorder(8, 8, 8, 8)));
		panel.add(line(wrap(text), ColorScheme.LIGHT_GRAY_COLOR), BorderLayout.CENTER);
		return fullWidth(panel);
	}

	/** Without this a box layout leaves short rows narrow and stretches the last one. */
	private static JPanel fullWidth(JPanel panel)
	{
		final JPanel wrapper = new JPanel(new BorderLayout());
		wrapper.setAlignmentX(LEFT_ALIGNMENT);
		wrapper.setBackground(ColorScheme.DARK_GRAY_COLOR);
		wrapper.add(panel, BorderLayout.CENTER);
		return wrapper;
	}

	private static String wrap(String text)
	{
		return "<html><body style='width:150px'>" + escape(text) + "</body></html>";
	}

	private static String escape(String text)
	{
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
