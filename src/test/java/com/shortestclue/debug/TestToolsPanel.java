package com.shortestclue.debug;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.EmoteClue;
import net.runelite.client.plugins.cluescrolls.clues.HotColdClue;
import net.runelite.client.ui.PluginPanel;
import com.shortestclue.NoPlaceClue;
import com.shortestclue.TestHooks;
import com.shortestclue.TestTools;

/**
 * Test tools only (src/test, never in the plugin jar, see docs/TESTING.md): a sidebar panel to try each feature
 * without real clues. It picks each test case's clue in the debug picker and pretends items, keys and STASH unit
 * states.
 */
class TestToolsPanel extends PluginPanel
{
	/** One row of the test plan: which feature, what to pick, what to do and look for. */
	static final class Case
	{
		final String feature;
		final String title;
		/** The start (or else a part) of the clue's text in the picker, or null for no clue to pick. */
		final String search;
		final String look;

		Case(String feature, String title, String search, String look)
		{
			this.feature = feature;
			this.title = title;
			this.search = search;
			this.look = look;
		}

		@Override
		public String toString()
		{
			return feature + "  " + title;
		}
	}

	private static final String KEY = " Then press \"This step's key\": the route moves on to the chest or drawers."
		+ " \"Clear pretend items\": back to the NPC.";

	static final Case[] CASES = {
		new Case("Hot/cold", "Feel tiles and teleports", null,
			"Hot/cold simulator: \"Start master hot/cold\". A tile marked \"Feel\" appears under you or a step away:"
				+ " stand on it and the device is felt for you (or untick the box and press \"Feel the device here\"; the"
				+ " reading shows in the chat box). Repeat. When a step"
				+ " no longer clears enough, the path goes to a teleport's landing tile (teleport there yourself) and the"
				+ " \"Feel\" tile is there. With one spot left, the path goes to it (spade asked for with Require items)."
				+ " \"Show the answer\" to check. RuneLite's clue plugin shows the same clue: its possible-locations box, world"
				+ " map spots, spade tiles under 10 spots. Try Feel tile color and \"Feel when it clears at least\"."
				+ " \"Stop the pretend hot/cold clue\" when done (it also clears RuneLite's clue)."),

		// Kill for a key
		new Case("Keys", "Key: chickens (Seers')", "In a town where everyone has perfect vision",
			"Route goes to the quickest of 19 chicken spots. Open the world map: the clue icons at the map's edge must not"
				+ " flicker." + KEY),
		new Case("Keys", "Key: barbarians (Exam Centre)", "The dead, red dragon watches",
			"Route goes to male barbarians in Barbarian Village OR Barbarian Outpost, whichever is quicker."
				+ " Try it from Varrock and from Camelot/Seers'." + KEY),
		new Case("Keys", "Key: guard (East Ardougne)", "In a town where thieves steal from stalls",
			"Route goes to a guard in East Ardougne (2661, 3306)." + KEY),
		new Case("Keys", "Key: man (Yanille)", "In a town where wizards are known to gather",
			"Route goes to a man in Yanille (2594, 3105)." + KEY),
		new Case("Keys", "Key: wizard (Wizards' Tower)", "Probably filled with wizards socks",
			"Route goes to a wizard at the Wizards' Tower (3109, 3164)." + KEY),
		new Case("Keys", "Key: guard dog (Handelmort)", "In a town where the guards are armed with maces",
			"Route goes to a guard dog at Handelmort Mansion (2635, 3313)." + KEY),
		new Case("Keys", "Key: market guard (Rellekka)", "Go to this building to be illuminated",
			"Route goes to a market guard in Rellekka (2643, 3677)." + KEY),
		new Case("Keys", "Key: Burthorpe", "Go to the village being attacked by trolls",
			"Route goes to Penda / a toad / a chicken in Burthorpe (2909, 3539)." + KEY),
		new Case("Keys", "Key: pirate (Brimhaven)", "Search the upstairs drawers of a house in a village where pirates",
			"Route goes to a pirate in Brimhaven (2794, 3185)." + KEY),
		new Case("Keys", "Key: hill giant", "A graceful man of many colours",
			"Route goes to the hill giants at 1444, 3613." + KEY),
		new Case("Keys", "Key: monk (Ardougne Monastery)", "You'll need to look for a town with a central fountain",
			"Route goes to a monk at the Ardougne Monastery (2615, 3209)." + KEY),
		new Case("Keys", "Key: King Black Dragon", "Scattered coins and gems fill the floor",
			"Route goes to the King Black Dragon, through the Wilderness even with Shortest Path's \"Avoid wilderness\" on." + KEY),
		new Case("Keys", "Key on the world map", "Probably filled with wizards socks.",
			"Open the world map: the key's picture at the Wizards' Tower (zoomed out or scrolled away, it sits at the map's"
				+ " edge). Press \"This step's key\": the picture goes. \"Clear pretend items\": it's back."),

		// Kill clue places
		new Case("Kill", "Kill: spectres + nose peg", "You'll have to plug your nose",
			"Route goes to the nearest spectre place. No nose peg or Slayer helmet anywhere: straight there, and Shortest Path's"
				+ " text names just \"Nose peg\". One in your bank: a bank stop first. Press \"This step's items\": no item is"
				+ " asked any more (status: Items asked for: nothing)."),
		new Case("Kill", "Kill: basilisks + shield", "Reflection is the weakness for these eyes of evil",
			"Route goes to basilisks. Asks for a mirror shield or V's shield (bank stop if banked, else the text names"
				+ " \"Mirror shield\"). \"This step's items\": no item asked."),
		new Case("Kill", "Kill: Ankou", "Ghostly bones", "Route goes to the nearest of 7 Ankou places."),
		new Case("Kill", "Kill: waterfiends", "Let's hope you don't meet a watery death", "Ancient Cavern or Iorwerth Dungeon."),
		new Case("Kill", "Kill: rock crabs", "You might have to turn over a few stones", "Nearest of 10 rock crab places."),
		new Case("Kill", "Kill: bloodveld", "You'll get licked", "Nearest of 16 bloodveld places."),
		new Case("Kill", "Kill: aviansies", "You will have to fly high", "God Wars Dungeon or the Wilderness one."),
		new Case("Kill", "Kill: green dragons", "Mix yellow with blue",
			"With \"Avoid wilderness\" on: Myths' Guild basement or the Ancient Cavern."),
		new Case("Kill", "Kill: crocodiles", "In a while...", "Along the River Elid or near Unkah / Ullek."),
		new Case("Kill", "Kill: hellhounds", "A demon's best friend", "Nearest of 13 hellhound places."),
		new Case("Kill", "Kill: frost nagua", "Banish a chilling spirit",
			"Ruins of Tapoyauik, through the Twilight Temple lift (needs The Heart of Darkness)."),
		new Case("Kill", "Kill: earthen nagua", "Crush the spirited earth", "Tonali Cavern (needs The Final Dawn)."),
		new Case("Kill", "Kill: barbarian spirit", "Surround my bones in fire",
			"1) Without an axe, logs and a tinderbox carried: bank stop if banked. Press \"This step's items\": no bank stop."
				+ " Route goes to the barbarians in the Ancient Cavern. 2) \"Carry mangled bones\": route moves to the pyre"
				+ " sites by Otto's Grotto. 3) \"Burn the bones\": route STAYS at the pyre, asking for no items; status shows"
				+ " the spirit's ticks left. 4) \"End the spirit's 3 minutes\": back to the barbarians."),
		new Case("Kill", "Kill outline", "You might have to turn over",
			"Go near rock crabs (Rellekka): they have an outline in the highlight color. Untick the clue: the outlines go. Any kill step"
				+ " works the same."),
		new Case("Kill", "Kill outline: barbarian spirit", "Surround my bones",
			"Ancient Cavern: the confused and lost barbarians are outlined. \"Carry mangled bones\": they aren't any more"
				+ " (the spirit is, once it appears at the pyre)."),

		// Upstairs NPCs
		new Case("Upstairs", "Soar Leader Pitri", "BXJA", "Climbs to the top of the Hunter Guild [1558, 3046, 2]."),
		new Case("Upstairs", "Bolkoy", "BY LOOK", "Climbs the ladder to Bolkoy's shop in Tree Gnome Village [2529, 3162, 1]."),
		new Case("Upstairs", "Eohric", "HEORIC", "Goes upstairs in Burthorpe Castle [2900, 3565, 1]."),
		new Case("Upstairs", "Wizard Traiborn", "XJABSE", "Goes up to the first floor of the Wizards' Tower [3112, 3162, 1]."),
		new Case("Upstairs", "Donovan", "Donovan", "Goes upstairs in Sinclair Mansion [2743, 3578, 1] (Shortest Path #923)."),
		new Case("Upstairs", "Kamfreena", "watches the giants", "Top floor of the Warriors' Guild [2845, 3539, 2]."),
		new Case("Upstairs", "Lucy", "party-goer", "Upstairs at the Falador Party Room bar [3046, 3383, 1]."),

		// Underground places
		new Case("Underground", "Brimstail", "BAIL TRIMS", "Into Brimstail's cave, not just its entrance [2407, 9816, 0]."),
		new Case("Underground", "Martin Thwait", "RAT MAT", "Down the trapdoor into the Rogues' Den [3044, 4969, 1]."),
		new Case("Underground", "Prifddinas coordinate", "[3246, 6083", "Into Prifddinas west of the Tower of Voices [3246, 6083, 0]."),
		new Case("Underground", "Prospector Percy", "COPPER ORE",
			"Into the Motherlode Mine past the rockfalls with a pickaxe [3756, 5666, 0] (Shortest Path #924)."),

		// Emote items and STASH units
		new Case("Emote items", "Emote: items you don't own", "jiggig",
			"Route goes straight to the emote spot; Shortest Path's text names ONE item per group (e.g. \"Rune helm (h1)\"),"
				+ " no noted copies."),
		new Case("Emote items", "Emote: items in your bank", "iffie",
			"Put the step's items in your bank (see the clue's items in RuneLite's clue overlay), carry none: a bank stop first,"
				+ " then Iffie. Press \"This step's items\": straight to Iffie, nothing asked."),
		new Case("Emote items", "Emote: STASH unit states", "iffie",
			"Change \"STASH unit\": Built and filled -> no items asked. Built, not known -> the \"STASH unit: not known\" box"
				+ " shows (with Require items on). Built and empty -> items asked again. Not built -> no box. Then set it back"
				+ " to \"As the game says\"."),
		new Case("Emote items", "Require items off", "iffie",
			"Untick Shortest Clue's \"Require items\": straight to Iffie, no bank stop, no \"Not found\" text. Tick it again."),

		// Put STASH items back
		new Case("STASH", "Put back: path back", null,
			"Stand next to (or walk to) a STASH unit. Press \"Pick clue: nearest STASH unit\" (must be under"
				+ " 32 tiles), then \"Take the items out\". Now untick the clue in the picker (or pick another): the route goes"
				+ " back to the unit. Press \"Put them back\": the route moves on."),
		new Case("STASH", "Put back: teleport skips it", null,
			"As above up to the route back, then teleport: the route back is dropped for good (status: nothing taken out)."),
		new Case("STASH", "Put back: walking away skips it", null,
			"As above, then walk more than 32 tiles away: the route back is dropped."),
		new Case("STASH", "Put back: items dropped", null,
			"As above, then \"Clear pretend items\" (as if dropped): no route back while you don't carry them."),
		new Case("STASH", "Put back: setting off", null,
			"Untick \"Remind to put STASH items back\", do the first row again: no route back. Tick it again."),
		new Case("STASH", "STASH outline: items inside", null,
			"Stand near a STASH unit, \"Pick clue: nearest STASH unit\", set the STASH unit to \"Built and filled\": the unit"
				+ " gets an outline. \"Built and empty\" or \"Not built\": no outline. Set it back to \"As the game says\"."),
		new Case("STASH", "STASH outline: putting back", null,
			"Do \"Put back: path back\": while the route goes back to the unit, it's outlined. \"Put them back\": the outline"
				+ " goes."),

		// Other fixes
		new Case("Clear path", "No known place clears the path", "BXJA",
			"With the route showing, tick \"Pretend this clue has no place\": the route disappears. Untick it: it comes back."),
		new Case("Clear path", "Clue gone", "BXJA",
			"Click the clue in the picker again to untick it: the route goes (with \"Clear path when clue lost\" on)."),
		new Case("Loading", "Loads on RuneLite 1.13.x", null,
			"Shortest Clue is on in the plugin list and the routes above work. Nothing else to do."),
		new Case("Spade", "Spade for dig clues", "Dig near some giant mushrooms",
			"With a spade only in your bank: a bank stop first. With one carried (real, not pretend): straight there."),
		new Case("Places", "Daer Krand", "DARN DRAKE", "Upstairs in the Sisterhood Sanctuary [3821, 9778, 2]."),
		new Case("Places", "Sir Vyvin", "Surviving.", "Second floor of Falador castle [2983, 3338, 2]."),
		new Case("Picker", "Search box doesn't freeze", null, "Type quickly in the picker's search box: no freezing."),
	};

	private final ClientThread clientThread;
	private final TestTools tools;
	private final List<CluePickerPanel.ClueEntry> entries;
	private final Consumer<ClueScroll> setFakeClue;
	private final Supplier<ClueScroll> fakeClue;

	private final JComboBox<Case> caseBox = new JComboBox<>(CASES);
	private final JTextArea lookText = textArea();
	private final JLabel resultLabel = new JLabel(" ");
	private final JTextArea statusText = textArea();
	private final JComboBox<TestHooks.StashState> stashBox = new JComboBox<>(TestHooks.StashState.values());
	private final Timer statusTimer;
	private boolean updatingStashBox;
	/** Feel the pretend device on its own when standing on the Feel tile. */
	private final JCheckBox autoFeel = new JCheckBox("Feel automatically on the Feel tile", true);

	/** The picked clue before "Pretend this clue has no place" was ticked, to go back to. */
	private ClueScroll beforeNoPlace;

	TestToolsPanel(ClientThread clientThread, TestTools tools,
		List<CluePickerPanel.ClueEntry> entries, Consumer<ClueScroll> setFakeClue, Supplier<ClueScroll> fakeClue)
	{
		this.clientThread = clientThread;
		this.tools = tools;
		this.entries = entries;
		this.setFakeClue = setFakeClue;
		this.fakeClue = fakeClue;

		setLayout(new BorderLayout());
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		JPanel body = new JPanel();
		body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

		body.add(heading("Test case (" + CASES.length + ")"));
		this.caseBox.setRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus)
			{
				super.getListCellRendererComponent(list, value, index, selected, focus);
				setText(value == null ? "Choose a test case..." : (index < 0 ? "" : (index + 1) + ". ") + value);
				return this;
			}
		});
		this.caseBox.setSelectedIndex(-1);
		this.caseBox.addActionListener(event -> pickCase());
		body.add(full(this.caseBox));
		JPanel prevNext = new JPanel(new GridLayout(1, 2, 4, 0));
		prevNext.add(button("< Previous", () -> step(-1)));
		prevNext.add(button("Next >", () -> step(1)));
		body.add(full(prevNext));
		body.add(full(this.lookText));

		body.add(heading("Pretend I carry"));
		body.add(buttons(
			button("This step's key", () -> run(tools::carryKey)),
			button("This step's items", () -> run(tools::carryStepItems)),
			button("Carry mangled bones", () -> run(tools::carryMangledBones)),
			button("Burn the bones (drop them)", () -> run(tools::dropMangledBones)),
			button("Clear pretend items", () -> run(tools::clearItems))));
		JTextField itemField = new JTextField();
		itemField.setToolTipText("An item id, or a tradeable item's name");
		JPanel addRow = new JPanel(new BorderLayout(4, 0));
		addRow.add(itemField, BorderLayout.CENTER);
		addRow.add(button("Add", () -> run(() -> tools.addByIdOrName(itemField.getText()))), BorderLayout.EAST);
		body.add(full(addRow));

		body.add(heading("STASH unit of this emote clue"));
		this.stashBox.addActionListener(event ->
		{
			if (!this.updatingStashBox)
			{
				TestHooks.StashState state = (TestHooks.StashState) this.stashBox.getSelectedItem();
				run(() -> tools.setStash(state));
			}
		});
		body.add(full(this.stashBox));
		body.add(buttons(
			button("Pick clue: nearest STASH unit", this::pickNearestStashClue),
			button("Take the items out", () -> run(tools::takeOutOfStash)),
			button("Put them back", () -> run(tools::putBackInStash))));
		body.add(buttons(
			button("Forget STASH units (new install)", () -> run(tools::forgetStash))));

		body.add(heading("Hot/cold simulator"));
		body.add(buttons(
			button("Start master hot/cold (random spot)", () -> startHotCold(TestTools.MASTER_HOT_COLD)),
			button("Start master hot/cold (random Wilderness spot)", () -> startHotCold(TestTools.MASTER_HOT_COLD, true)),
			button("Start beginner hot/cold (random spot)", () -> startHotCold(TestTools.BEGINNER_HOT_COLD)),
			button("Feel the device here", () -> run(tools::feelHotCold)),
			button("Show the answer", () -> run(tools::showHotColdAnswer)),
			button("Stop the pretend hot/cold clue", this::stopHotCold)));
		body.add(full(this.autoFeel));

		body.add(heading("Other"));
		JCheckBox noPlace = new JCheckBox("Pretend this clue has no place");
		noPlace.addActionListener(event ->
		{
			// A test clue with no place stands in for the clue while ticked
			if (noPlace.isSelected())
			{
				this.beforeNoPlace = this.fakeClue.get();
				this.setFakeClue.accept(NoPlaceClue.INSTANCE);
				run(() -> "Pretending the clue has no place.");
			}
			else
			{
				this.setFakeClue.accept(this.beforeNoPlace);
				run(() -> "The clue is back.");
			}
		});
		body.add(full(noPlace));
		body.add(buttons(button("End the spirit's 3 minutes", () -> run(tools::endSpirit))));

		this.resultLabel.setFont(this.resultLabel.getFont().deriveFont(Font.ITALIC));
		body.add(full(this.resultLabel));
		body.add(heading("What Shortest Clue is doing"));
		this.statusText.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
		body.add(full(this.statusText));

		add(body, BorderLayout.NORTH);

		this.statusTimer = new Timer(600, event -> refreshStatus());
		this.statusTimer.start();
	}

	void stop()
	{
		this.statusTimer.stop();
	}

	private void step(int by)
	{
		int index = this.caseBox.getSelectedIndex() + by;
		if (index >= 0 && index < CASES.length)
		{
			this.caseBox.setSelectedIndex(index);
		}
	}

	private void pickCase()
	{
		Case picked = (Case) this.caseBox.getSelectedItem();
		if (picked == null)
		{
			return;
		}
		this.lookText.setText(picked.feature + " " + picked.title + "\n" + picked.look);
		if (picked.search == null)
		{
			this.resultLabel.setText("No clue to pick for this row.");
			return;
		}
		CluePickerPanel.ClueEntry entry = find(picked.search);
		if (entry == null)
		{
			this.resultLabel.setText("Clue \"" + picked.search + "\" not found: search it in the picker.");
			return;
		}
		this.setFakeClue.accept(entry.getClue());
		this.resultLabel.setText("Picked: " + shorten(entry.getLabel()));
	}

	/** The clue whose text starts with the words, else the first that contains them, case ignored. */
	CluePickerPanel.ClueEntry find(String search)
	{
		return find(this.entries, search);
	}

	static CluePickerPanel.ClueEntry find(List<CluePickerPanel.ClueEntry> entries, String search)
	{
		String words = search.toLowerCase(Locale.ROOT);
		for (CluePickerPanel.ClueEntry entry : entries)
		{
			if (entry.getLabel().toLowerCase(Locale.ROOT).startsWith(words))
			{
				return entry;
			}
		}
		for (CluePickerPanel.ClueEntry entry : entries)
		{
			if (entry.getLabel().toLowerCase(Locale.ROOT).contains(words))
			{
				return entry;
			}
		}
		return null;
	}

	private void pickNearestStashClue()
	{
		List<EmoteClue> emotes = new ArrayList<>();
		for (CluePickerPanel.ClueEntry entry : this.entries)
		{
			if (entry.getClue() instanceof EmoteClue && ((EmoteClue) entry.getClue()).getStashUnit() != null)
			{
				emotes.add((EmoteClue) entry.getClue());
			}
		}
		this.clientThread.invoke(() ->
		{
			EmoteClue nearest = this.tools.nearestStashClue(emotes);
			int distance = nearest == null ? -1 : this.tools.stashDistance(nearest.getStashUnit());
			SwingUtilities.invokeLater(() ->
			{
				if (nearest == null)
				{
					this.resultLabel.setText("Not logged in?");
					return;
				}
				this.setFakeClue.accept(nearest);
				this.resultLabel.setText(nearest.getStashUnit() + ": " + distance + " tiles away"
					+ (distance > 32 ? " (too far: walk closer)" : ""));
			});
		});
	}

	/** Picks the hot/cold clue with this text, reset, in the debug picker, and gives it a random answer. */
	private void startHotCold(String text)
	{
		startHotCold(text, false);
	}

	private void startHotCold(String text, boolean inWilderness)
	{
		HotColdClue clue = HotColdClue.forText(text, -1);
		this.setFakeClue.accept(clue);
		run(() -> tools.startHotCold(clue, inWilderness));
	}

	private void stopHotCold()
	{
		this.setFakeClue.accept(null);
		run(tools::stopHotCold);
	}

	private void run(Supplier<String> action)
	{
		this.clientThread.invoke(() ->
		{
			String result = action.get();
			SwingUtilities.invokeLater(() -> this.resultLabel.setText("<html>" + result + "</html>"));
		});
	}

	private void refreshStatus()
	{
		if (this.autoFeel.isSelected())
		{
			// Also while the panel is hidden: the Feel tiles are in the game view
			this.clientThread.invoke(() ->
			{
				String felt = this.tools.autoFeelHotCold();
				if (felt != null)
				{
					SwingUtilities.invokeLater(() -> this.resultLabel.setText("<html>" + felt + "</html>"));
				}
			});
		}
		if (!isShowing())
		{
			return;
		}
		this.clientThread.invoke(() ->
		{
			String status = this.tools.status();
			ClueScroll clue = this.tools.currentClue();
			TestHooks.StashState state = clue instanceof EmoteClue && ((EmoteClue) clue).getStashUnit() != null
				? TestHooks.stash.getOrDefault(((EmoteClue) clue).getStashUnit().getObjectId(), TestHooks.StashState.REAL)
				: TestHooks.StashState.REAL;
			SwingUtilities.invokeLater(() ->
			{
				if (!status.equals(this.statusText.getText()))
				{
					this.statusText.setText(status);
				}
				if (state != this.stashBox.getSelectedItem())
				{
					this.updatingStashBox = true;
					this.stashBox.setSelectedItem(state);
					this.updatingStashBox = false;
				}
			});
		});
	}

	private static String shorten(String text)
	{
		return text.length() > 60 ? text.substring(0, 57) + "..." : text;
	}

	private static JTextArea textArea()
	{
		JTextArea area = new JTextArea();
		area.setEditable(false);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		area.setOpaque(false);
		return area;
	}

	private static JLabel heading(String text)
	{
		JLabel label = new JLabel(text);
		label.setFont(label.getFont().deriveFont(Font.BOLD));
		label.setBorder(BorderFactory.createEmptyBorder(10, 0, 4, 0));
		label.setAlignmentX(Component.LEFT_ALIGNMENT);
		return label;
	}

	private static JButton button(String text, Runnable action)
	{
		JButton button = new JButton(text);
		button.addActionListener(event -> action.run());
		return button;
	}

	private static JPanel buttons(JButton... buttons)
	{
		JPanel panel = new JPanel(new GridLayout(0, 1, 0, 4));
		for (JButton button : buttons)
		{
			panel.add(button);
		}
		return full(panel);
	}

	private static <T extends Component> T full(T component)
	{
		if (component instanceof javax.swing.JComponent)
		{
			((javax.swing.JComponent) component).setAlignmentX(Component.LEFT_ALIGNMENT);
		}
		return component;
	}
}
