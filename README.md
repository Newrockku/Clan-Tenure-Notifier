# Clan Tenure Ranks

Shows which clan members are due a rank promotion, based on how long they have been in the clan. It
also keeps a history of your roster, shows who has gone quiet, and exports the member list.

**The plugin never changes ranks.** It tells you who to promote, and you promote them in-game.

- [Getting started](#getting-started)
- [Members tab](#members-tab)
- [History tab](#history-tab)
- [Export tab](#export-tab)
- [Coloured names in-game](#coloured-names-in-game)
- [Notifications](#notifications)
- [Settings](#settings)
- [Your data](#your-data)
- [Troubleshooting](#troubleshooting)

## Getting started

1. In RuneLite, open the **Plugin Hub**, search for **Clan Tenure Ranks** and install it.
2. Open the plugin's settings and set up your [rank ladder](#rank-ladder): which ranks members earn
   over time, and how many days each one takes. The default is a ladder from Jade to Zenyte.
3. Log in and click the Clan Tenure Ranks icon in the sidebar.

The top of the panel shows your clan's name, and how many members are tracked, due a promotion and
over-ranked. Every member is included, online or not. While you are logged out, the panel shows the
roster as it was last saved.

## Members tab

Pick a view with **Show**:

| View | Who it lists |
|---|---|
| **Due promotion** | Members whose time in the clan has earned a higher rank than they hold |
| **Due soon** | Members who earn their next rank in the next 14 days |
| **Over-ranked** | Members who hold a higher rank than their time in the clan earns |
| **Quiet** | Members you have not seen online for 60 days |
| **Anniversaries** | Members with a yearly clan anniversary in the next 14 days |
| **All tracked** | Everyone whose rank is on your ladder |
| **Ignored** | Members you chose to leave out |
| **Everyone** | The whole roster |

You can change the 14 and 60 days in the [settings](#panel).

Each member shows their days in the clan, join date, rank, and when you last saw them online. An
arrow, such as `Jade -> Red Topaz`, is a promotion to make.

- **Sort** orders the list by longest tenure, shortest tenure or name. Due soon, Quiet and
  Anniversaries have their own order.
- **Refresh** reads the roster again. The panel also updates by itself.
- **Copy CSV** copies the current view, ready to paste into a spreadsheet.

### Promoting members

1. Choose **Due promotion**.
2. Promote each member in-game. Within a few seconds they move to the bottom of the list, marked
   **Done**.
3. Press **Copy announcement** and paste it into Discord. It names everyone promoted in the last 12
   hours, grouped by rank:

   > **Rank promotions**<br>
   > **Zenyte:** Player One, Player Two<br>
   > **Red Topaz:** Player Three

The copied text contains symbols such as `**` and `\_`. Discord turns these into bold text and plain
underscores when you post it.

### What "seen" means

The game does not say when a member last played. The plugin notes who is in the clan channel while
**you** are logged in, so someone who only plays when you are offline will look quiet. The Quiet view
tells you how many days you were online to see anyone.

Tracking starts when you first use the plugin, so Quiet stays empty until enough days have passed.

## History tab

Lists what has changed in the clan, newest first:

- members who joined, left, or left and rejoined
- rank changes
- name changes

Changes made while you were offline are added the next time you log in. The date shown is when the
plugin noticed the change. Use **Show** to see only joins and leaves, or only rank changes. History
starts from the first time you use the plugin.

Name changes are worked out from a matching join date and rank, so they are marked "Probably renamed".
If you had ignored that member or set a join date for them, press **Move exceptions** to apply it to
their new name.

## Export tab

1. **Who**: choose any of the views from the Members tab.
2. **As**: choose a format.
3. Press **Copy** for the clipboard, or **Save file** to choose where to save it.

| Format | Good for |
|---|---|
| **CSV (spreadsheet)** | Excel or Google Sheets. Includes join date, days, ranks, status, next rank, last seen and last spoke. |
| **Discord message** | Posting the roster, grouped by rank |
| **JSON (bots, tools)** | Discord bots and other programs |

Discord limits a message to 2,000 characters. The panel tells you if a copied roster is longer, so
you can post it in parts or save it as a file.

## Coloured names in-game

Names in **Clan Settings > Members** are coloured:

| Default colour | Meaning |
|---|---|
| Green | Due a promotion |
| Blue | Due a promotion soon |
| Red | Over-ranked |

Only you see the colours. You can change them or turn them off in the [settings](#in-game-member-list).

## Notifications

You get a RuneLite notification when a member becomes due a promotion, including anyone who became
due while RuneLite was closed. Each member is only announced once, and members who were already due
when you first installed the plugin are not announced.

Turn this off with **Notify when someone becomes due**. RuneLite's own notification settings control
whether it shows a popup or plays a sound.

## Settings

Find **Clan Tenure Ranks** in RuneLite's plugin list and open its settings. Lists can be separated by
commas or new lines. Capital letters and extra spaces do not matter, and lines starting with `#` or
`//` are skipped.

### Rank ladder

**Eligible ranks** lists the ranks that members earn over time, **lowest first**:

```
Jade, Red Topaz, Sapphire, Emerald, Ruby, Diamond, Dragonstone, Onyx, Zenyte
```

Use the same rank names as your clan. Members holding any other rank, such as Owner or an event rank,
are not tracked. The first rank is the starting rank and needs no days.

**Tenure thresholds** sets how many days each of the other ranks takes, counted from the join date:

```
120=Red Topaz
240=Sapphire
365=Emerald
485=Ruby
605=Diamond
730=Dragonstone
910=Onyx
1095=Zenyte
```

### Notifications setting

**Notify when someone becomes due** turns [notifications](#notifications) on or off. It is on by
default.

### Member exceptions

**Manual join dates** replaces the join date the game gives for a member. Use it for someone who left
and rejoined, or who was in the clan before it was remade. Put one on each line, as year-month-day:

```
Zezima=2015-03-14
Some Player=2018-11-02
```

These members are marked `(manual)` in the panel.

**Ignored members** leaves members out completely, which is useful for alts:

```
Alt One, Alt Two
```

### Panel

- **Due soon (days)**: how far ahead Due soon and Anniversaries look. Default 14.
- **Quiet after (days)**: how long since you last saw a member before they are listed as Quiet.
  Default 60.
- **Announcement title**: the first line of the promotion announcement. Leave it blank for none.

### In-game member list

- **Colour names**: turns the coloured names on or off.
- **Due promotion**, **Due soon** and **Over-ranked**: the colour for each.

## Your data

The roster, history and activity are saved only on your computer, in
`.runelite/plugin-data/clan-tenure-ranks`. The plugin does not send them anywhere. To start again,
close RuneLite and delete that folder.

## Troubleshooting

**There is an orange warning at the top of the panel.** Something in the settings needs fixing. The
warning says what, such as a misspelled rank, a rank with no days set, a date in the wrong format, or
a player name that matches nobody in the clan.

**It says join dates are not loaded yet.** Open the Clan tab in-game, then press **Refresh**.

**Someone is missing from Due promotion.** Choose **Everyone** and find them. "Not tracked" means
their rank is not in Eligible ranks, and "ignored" means they are in Ignored members.

**A member's days look wrong.** The plugin uses the join date from the game, which starts again if
someone leaves and rejoins. Set the right date under **Manual join dates**. Days are counted in UTC,
the same as the game's own dates, so they can change at a different time from your local midnight.
