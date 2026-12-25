package com.clantenure;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.clan.ClanChannel;
import net.runelite.api.clan.ClanChannelMember;
import net.runelite.api.clan.ClanMember;
import net.runelite.api.clan.ClanSettings;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.ClanChannelChanged;
import net.runelite.api.events.ClanMemberJoined;
import net.runelite.api.events.ClanMemberLeft;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.Notifier;
import net.runelite.client.RuneLite;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ClientShutdown;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;

@Slf4j
@PluginDescriptor(
	name = "Clan Tenure Ranks",
	description = "Shows which clan members are due a rank promotion based on how long they have been in the clan",
	tags = {"clan", "rank", "tenure", "promotion", "members", "roster", "export", "activity", "history"}
)
public class ClanTenurePlugin extends Plugin
{
	/** Roughly every 3 seconds, so a promotion ticks itself off while the clan screen is open. */
	private static final int ROSTER_CHECK_TICKS = 5;

	/** Roughly every minute. */
	private static final int ACTIVITY_TICKS = 100;

	/** Activity alone is not worth a write each minute. */
	private static final long SAVE_INTERVAL = TimeUnit.MINUTES.toMillis(5);

	private static final long PROMOTED_WINDOW = TimeUnit.HOURS.toMillis(12);

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ClanTenureConfig config;

	@Inject
	private ClanTenureService service;

	@Inject
	private Notifier notifier;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private Gson gson;

	private ClanTenurePanel panel;
	private NavigationButton navButton;
	private RecordFiles files;

	/** Guards {@link #record}, which the client thread changes and shutdown copies. */
	private final Object recordLock = new Object();

	/** The saved clan currently loaded, or null while there is none. */
	@Nullable
	private ClanRecord record;

	// Everything below is only touched on the client thread.
	private PromotionWatcher promotionWatcher;
	private MemberListHighlighter highlighter;

	/** Clan whose record is being read, so a refresh meanwhile neither reads it twice nor alerts early. */
	@Nullable
	private String loading;

	/** Clan whose file exists but could not be read, and so must not be written over. */
	@Nullable
	private String unreadable;

	private boolean dirty;
	private long lastSaved;
	private int ticks;
	private int rosterFingerprint;

	@Override
	protected void startUp()
	{
		files = new RecordFiles(new File(RuneLite.RUNELITE_DIR, "clan-tenure-ranks"), gson);
		panel = new ClanTenurePanel(new ClanTenurePanel.Actions()
		{
			@Override
			public void refresh()
			{
				ClanTenurePlugin.this.refresh();
			}

			@Override
			public void moveExceptions(String oldName, String newName)
			{
				renameInConfig(ClanTenureConfig.KEY_IGNORED, config.ignoredMembers(), oldName, newName);
				renameInConfig(ClanTenureConfig.KEY_JOIN_DATES, config.joinDateOverrides(), oldName, newName);
			}
		}, gson);

		final BufferedImage icon = ImageUtil.loadImageResource(ClanTenurePlugin.class, "panel_icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Clan Tenure Ranks")
			.icon(icon)
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);

		clientThread.invoke(() ->
		{
			promotionWatcher = new PromotionWatcher();
			highlighter = new MemberListHighlighter();
			setRecord(null);
			loading = null;
			unreadable = null;
			dirty = false;
			lastSaved = System.currentTimeMillis();
			rosterFingerprint = 0;
			loadLatest();
		});
		refresh();
	}

	@Override
	protected void shutDown()
	{
		clientToolbar.removeNavigation(navButton);
		navButton = null;
		panel = null;

		clientThread.invoke(() ->
		{
			saveIfDirty();
			highlighter.setColors(Collections.emptyMap());
			highlighter.apply(client.getWidget(InterfaceID.ClansMembers.NAME));
			setRecord(null);
		});
	}

	/** Closing the client does not call shutDown, so this is the last chance to keep today's activity. */
	@Subscribe
	public void onClientShutdown(ClientShutdown event)
	{
		final Future<?> save = saveIfDirty();
		if (save != null)
		{
			event.waitFor(save);
		}
	}

	private void renameInConfig(String key, String value, String oldName, String newName)
	{
		final String renamed = ConfigText.replaceName(value, oldName, newName);
		if (!renamed.equals(value))
		{
			configManager.setConfiguration(ClanTenureConfig.GROUP, key, renamed);
		}
	}

	/**
	 * The roster arrives shortly after login, and this is the event that tells us it is ready.
	 */
	@Subscribe
	public void onClanChannelChanged(ClanChannelChanged event)
	{
		if (!event.isGuest())
		{
			refresh();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		final GameState state = event.getGameState();
		if (state == GameState.LOGIN_SCREEN)
		{
			saveIfDirty();
		}
		if (state == GameState.LOGGED_IN || state == GameState.LOGIN_SCREEN)
		{
			refresh();
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (ClanTenureConfig.GROUP.equals(event.getGroup()))
		{
			refresh();
		}
	}

	@Subscribe
	public void onClanMemberJoined(ClanMemberJoined event)
	{
		markSeen(event.getClanChannel(), Collections.singletonList(event.getClanMember()));
	}

	@Subscribe
	public void onClanMemberLeft(ClanMemberLeft event)
	{
		markSeen(event.getClanChannel(), Collections.singletonList(event.getClanMember()));
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.CLAN_CHAT || !recordMatches(client.getClanSettings()))
		{
			return;
		}
		synchronized (recordLock)
		{
			dirty |= record.markSpoke(Text.removeTags(event.getName()), System.currentTimeMillis());
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		ticks++;
		// Rank changes have no event of their own, and tenure moves on at midnight UTC.
		if (ticks % ROSTER_CHECK_TICKS == 0 && fingerprint(client.getClanSettings()) != rosterFingerprint)
		{
			refresh();
		}
		if (ticks % ACTIVITY_TICKS == 0)
		{
			markEveryoneOnline();
			if (System.currentTimeMillis() - lastSaved >= SAVE_INTERVAL)
			{
				saveIfDirty();
			}
		}
	}

	@Subscribe
	public void onClientTick(ClientTick event)
	{
		if (highlighter != null)
		{
			highlighter.apply(client.getWidget(InterfaceID.ClansMembers.NAME));
		}
	}

	private static int fingerprint(@Nullable ClanSettings settings)
	{
		if (settings == null || settings.getMembers() == null)
		{
			return 0;
		}
		int hash = LocalDate.now(ZoneOffset.UTC).hashCode();
		for (ClanMember member : settings.getMembers())
		{
			hash = 31 * hash + Objects.hash(member.getName(), member.getRank(), member.getJoinDate());
		}
		return hash;
	}

	/**
	 * Re-reads the roster and settings, then hands the finished view to Swing.
	 */
	void refresh()
	{
		clientThread.invoke(this::refreshOnClientThread);
	}

	private void refreshOnClientThread()
	{
		final ClanTenurePanel target = panel;
		if (target == null)
		{
			return;
		}

		final long now = System.currentTimeMillis();
		final LocalDate today = LocalDate.now(ZoneOffset.UTC);
		final RankLadder ladder = RankLadder.parse(config.eligibleRanks(), config.tenureThresholds());
		final MemberRules rules = MemberRules.parse(config.ignoredMembers(), config.joinDateOverrides(), today);

		final ClanSettings settings = client.getClanSettings();
		rosterFingerprint = fingerprint(settings);
		if (settings != null && settings.getName() != null && !recordMatches(settings))
		{
			load(settings.getName());
		}

		synchronized (recordLock)
		{
			final boolean live = recordMatches(settings);
			boolean changed = false;
			if (live)
			{
				final boolean first = record.members.isEmpty();
				changed = !record.update(ClanTenureService.readRoster(settings), now).isEmpty()
					|| first != record.members.isEmpty();
				markEveryoneOnline();
			}

			final ClanSnapshot snapshot = service.snapshot(ladder, rules, record);
			// Until the saved record is in, there is no telling who was already due.
			if (loading == null)
			{
				final List<MemberTenure> newlyDue = promotionWatcher.update(snapshot);
				if (config.notifyOnPromotion() && !newlyDue.isEmpty())
				{
					notifier.notify(PromotionWatcher.message(newlyDue));
				}
				if (live && snapshot.getState() == ClanSnapshot.State.OK
					&& !promotionWatcher.getLastDue().equals(record.due))
				{
					record.due = promotionWatcher.getLastDue();
					changed = true;
				}
			}
			if (changed)
			{
				dirty = true;
				saveIfDirty();
			}

			highlighter.setColors(config.highlightMembers() ? highlights(snapshot) : Collections.emptyMap());

			// Only show remembered details beside the clan they belong to.
			final ClanRecord shown = live || snapshot.getState() == ClanSnapshot.State.OFFLINE ? record : null;
			final ClanView view = buildView(snapshot, ladder, rules, shown, today, now);
			SwingUtilities.invokeLater(() -> target.display(view));
		}
	}

	private ClanView buildView(ClanSnapshot snapshot, RankLadder ladder, MemberRules rules, @Nullable ClanRecord shown,
		LocalDate today, long now)
	{
		final ClanView.ClanViewBuilder view = ClanView.builder()
			.snapshot(snapshot)
			.ladder(ladder)
			.exceptionNames(rules.referencedNames().keySet())
			.soonDays(config.dueSoonDays())
			.quietDays(config.quietDays())
			.announcementTitle(config.announcementTitle())
			.today(today)
			.now(now);
		if (shown != null)
		{
			view.saved(new HashMap<>(shown.members))
				.history(new ArrayList<>(shown.history))
				.promoted(Promotion.since(now - PROMOTED_WINDOW, shown.history, ladder))
				.savedAt(shown.savedAt)
				.daysWatched(Activity.daysWatched(shown.watchedDays, config.quietDays(), today));
		}
		return view.build();
	}

	private Map<String, Color> highlights(ClanSnapshot snapshot)
	{
		final Map<String, Color> colors = new HashMap<>();
		for (MemberTenure member : snapshot.getMembers())
		{
			final String key = ConfigText.normalize(member.getName());
			if (member.getStatus() == TenureStatus.DUE_PROMOTION)
			{
				colors.put(key, config.dueColor());
			}
			else if (member.getStatus() == TenureStatus.OVER_RANKED)
			{
				colors.put(key, config.overRankedColor());
			}
			else if (member.isDueWithin(config.dueSoonDays()))
			{
				colors.put(key, config.dueSoonColor());
			}
		}
		return colors;
	}

	// Activity

	private void markEveryoneOnline()
	{
		final ClanChannel channel = client.getClanChannel();
		if (channel != null)
		{
			markSeen(channel, channel.getMembers());
		}
	}

	private void markSeen(@Nullable ClanChannel channel, Collection<ClanChannelMember> members)
	{
		// Guest and group ironman channels raise the same events.
		if (channel == null || channel != client.getClanChannel() || !recordMatches(client.getClanSettings()))
		{
			return;
		}
		final List<String> names = members.stream()
			.map(ClanChannelMember::getName)
			.filter(Objects::nonNull)
			.collect(Collectors.toList());
		synchronized (recordLock)
		{
			record.markSeen(names, System.currentTimeMillis());
			record.markWatched(LocalDate.now(ZoneOffset.UTC));
			dirty = true;
		}
	}

	// Saved record

	private boolean recordMatches(@Nullable ClanSettings settings)
	{
		return record != null && settings != null && settings.getName() != null
			&& ConfigText.normalize(settings.getName()).equals(ConfigText.normalize(record.clanName));
	}

	private void setRecord(@Nullable ClanRecord record)
	{
		synchronized (recordLock)
		{
			this.record = record;
		}
	}

	/** Shows the last clan before anyone has logged in. */
	private void loadLatest()
	{
		final RecordFiles source = files;
		executor.submit(() ->
		{
			try
			{
				final ClanRecord latest = source.loadLatest();
				clientThread.invoke(() ->
				{
					if (latest != null && record == null && loading == null && source == files)
					{
						use(latest);
					}
				});
			}
			catch (IOException e)
			{
				log.warn("Clan tenure: could not read the last saved roster", e);
			}
		});
	}

	private void load(String clanName)
	{
		if (clanName.equals(loading) || clanName.equals(unreadable))
		{
			return;
		}
		saveIfDirty();
		setRecord(null);
		loading = clanName;

		final RecordFiles source = files;
		executor.submit(() ->
		{
			ClanRecord loaded = null;
			boolean failed = false;
			try
			{
				loaded = source.load(clanName);
			}
			catch (IOException e)
			{
				failed = true;
				log.warn("Clan tenure: could not read the saved roster for this clan", e);
			}

			final ClanRecord result = loaded == null ? new ClanRecord(clanName) : loaded;
			final boolean unusable = failed;
			clientThread.invoke(() ->
			{
				if (source != files || !clanName.equals(loading))
				{
					return;
				}
				loading = null;
				if (unusable)
				{
					unreadable = clanName;
					refresh();
					return;
				}
				use(result);
			});
		});
	}

	private void use(ClanRecord loaded)
	{
		setRecord(loaded);
		if (loaded.due != null)
		{
			promotionWatcher.seed(loaded.clanName, loaded.due);
		}
		refresh();
	}

	/**
	 * Queues a write if anything has changed. The executor runs one task at a time, so writes stay in
	 * order and a load queued after one sees its result.
	 */
	@Nullable
	private Future<?> saveIfDirty()
	{
		final ClanRecord copy;
		synchronized (recordLock)
		{
			if (!dirty || record == null)
			{
				return null;
			}
			dirty = false;
			lastSaved = System.currentTimeMillis();
			record.savedAt = lastSaved;
			copy = record.copy();
		}

		final RecordFiles target = files;
		return executor.submit(() ->
		{
			try
			{
				target.save(copy);
			}
			catch (IOException e)
			{
				log.warn("Clan tenure: could not save the clan roster", e);
			}
		});
	}

	@Provides
	ClanTenureConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ClanTenureConfig.class);
	}
}
