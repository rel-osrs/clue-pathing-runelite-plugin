package com.shortestclue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.Item;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.CrypticClue;
import net.runelite.client.plugins.cluescrolls.clues.EmoteClue;
import net.runelite.client.plugins.cluescrolls.clues.HotColdClue;
import net.runelite.client.plugins.cluescrolls.clues.LocationsClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdLocation;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdSolver;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdTemperature;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdTemperatureChange;
import net.runelite.client.plugins.cluescrolls.clues.emote.STASHUnit;
import net.runelite.http.api.item.ItemPrice;

/**
 * Test tools only (src/test, never in the plugin jar, see docs/TESTING.md): what the test tools panel's buttons do,
 * and what Shortest Clue is doing, read from outside the plugin. Every method runs on the client thread and returns a
 * line for the panel to show.
 */
public class TestTools
{
	private final ShortestCluePlugin plugin;
	private final ClueScrollPlugin clueScrollPlugin;
	private final Client client;
	private final ItemManager itemManager;
	private final ConfigManager configManager;
	private final Supplier<ClueScroll> fakeClue;
	private final Random random = new Random();

	/** The pretend hot/cold clue's answer, hidden from the player; kept when the debug plugin is turned off and on. */
	private static HotColdLocation hotColdAnswer;

	/** Where the pretend device was last felt, so standing on a Feel tile feels it once. */
	private static WorldPoint lastFeltAt;

	public static final String MASTER_HOT_COLD = "Buried beneath the ground, who knows where it's found. Lucky for you, A man"
		+ " called Jorral may have a clue.";
	public static final String BEGINNER_HOT_COLD = "Buried beneath the ground, who knows where it's found. Lucky for you, A"
		+ " man called Reldo may have a clue.";

	public TestTools(ShortestCluePlugin plugin, ClueScrollPlugin clueScrollPlugin, Client client, ItemManager itemManager,
		ConfigManager configManager, Supplier<ClueScroll> fakeClue)
	{
		this.plugin = plugin;
		this.clueScrollPlugin = clueScrollPlugin;
		this.client = client;
		this.itemManager = itemManager;
		this.configManager = configManager;
		this.fakeClue = fakeClue;
	}

	/** Whether Shortest Clue has started (it finds RuneLite's clue plugin then), so its clue places can be worked out. */
	public boolean shortestClueStarted()
	{
		return Peek.get(plugin, "clueScrollPlugin") != null;
	}

	/** The clue Shortest Clue paths to: the one RuneLite's clue plugin holds (the picker puts its clue there). */
	public ClueScroll currentClue()
	{
		return clueScrollPlugin.getClue();
	}

	/**
	 * Makes RuneLite's clue plugin hold this clue, as if it had been read (null: none). Shortest Clue reads its clue
	 * from there. Like reading a clue, it restarts the clue held before (a hot/cold clue's readings are gone). With
	 * fromStart, a clue with several places (such as hot/cold) starts again from the beginning too.
	 */
	public static void holdClue(ClueScrollPlugin clueScrollPlugin, @Nullable ClueScroll clue, boolean fromStart)
	{
		if (clue == null || fromStart)
		{
			Peek.call(clueScrollPlugin, "resetClue", false);
		}
		if (clue instanceof LocationsClueScroll && fromStart)
		{
			((LocationsClueScroll) clue).reset();
		}
		if (clue != null)
		{
			Peek.call(clueScrollPlugin, "updateClue", clue);
		}
	}

	/** Pretends to carry one of each item the current step needs (its items, a spade). */
	public String carryStepItems()
	{
		ClueScroll clue = currentClue();
		if (clue == null)
		{
			return "Pick a clue first.";
		}
		List<Integer> items = new ArrayList<>();
		if (clue.isRequiresSpade())
		{
			items.add(ItemID.SPADE);
		}
		if (clue instanceof EmoteClue)
		{
			for (Set<Integer> group : ShortestCluePlugin.itemsNeeded(((EmoteClue) clue).getItemRequirements(), new Item[0],
				client.getItemCount(), id -> client.getItemDefinition(id).getNote() != -1))
			{
				items.add(group.iterator().next());
			}
		}
		if (clue instanceof CrypticClue)
		{
			String text = ((CrypticClue) clue).getText();
			for (Set<Integer> group : ShortestCluePlugin.KILL_ITEMS.getOrDefault(text, List.of()))
			{
				items.add(group.iterator().next());
			}
		}
		if (items.isEmpty())
		{
			return "This step needs no items (for a key, use \"This step's key\").";
		}
		Map<Integer, Integer> fake = new LinkedHashMap<>(TestHooks.fakeItems);
		items.forEach(id -> fake.put(id, 1));
		TestHooks.fakeItems = Map.copyOf(fake);
		return "Pretending to carry " + itemNames(items) + ".";
	}

	/**
	 * Starts a pretend hot/cold clue (already the picker's clue) with a random answer, and pretends the strange
	 * device is carried. With inWilderness, the hidden answer is one of the spots in the Wilderness.
	 */
	public String startHotCold(HotColdClue clue, boolean inWilderness)
	{
		List<HotColdLocation> spots = new ArrayList<>();
		List<HotColdLocation> answers = new ArrayList<>();
		for (HotColdLocation spot : HotColdLocation.values())
		{
			if (spot.isBeginnerClue() == clue.isBeginner())
			{
				spots.add(spot);
				if (!inWilderness || HotColdPlanner.inWilderness(spot.getWorldPoint()))
				{
					answers.add(spot);
				}
			}
		}
		if (answers.isEmpty())
		{
			return "No spot of this clue is in the Wilderness.";
		}
		hotColdAnswer = answers.get(random.nextInt(answers.size()));
		lastFeltAt = null;
		add(clue.isBeginner() ? ItemID.BEGINNER_DEVICE : ItemID.MASTER_DEVICE);
		// From the beginning: no readings yet. RuneLite's clue plugin holds it, so its hints, world map spots and
		// spade tiles show for it too
		holdClue(clueScrollPlugin, clue, true);
		return "Pretend " + (clue.isBeginner() ? "beginner" : "master") + " hot/cold clue: " + spots.size()
			+ " spots, the answer is hidden" + (inWilderness ? " (one of the " + answers.size() + " in the Wilderness)."
			: ".") + " Stand on the \"Feel\" tile (or go where the path says): the device is felt there for you.";
	}

	/** Ends the pretend hot/cold clue: no answer, no device. */
	public String stopHotCold()
	{
		hotColdAnswer = null;
		remove(ItemID.BEGINNER_DEVICE);
		remove(ItemID.MASTER_DEVICE);
		return "Pretend hot/cold clue ended.";
	}

	/**
	 * Feels the pretend device where the player stands: the message the real device would give for the hidden
	 * answer, as a game message in the chat box (only on this computer), which RuneLite's clue plugin and Shortest Clue
	 * read as they read the real device's.
	 */
	public String feelHotCold()
	{
		ClueScroll current = currentClue();
		if (!(current instanceof HotColdClue) || hotColdAnswer == null || client.getLocalPlayer() == null)
		{
			return "Start a pretend hot/cold clue first.";
		}
		HotColdClue clue = (HotColdClue) current;
		WorldPoint at = client.getLocalPlayer().getWorldLocation();
		WorldPoint answer = hotColdAnswer.getWorldPoint();
		HotColdTemperature temperature = HotColdPlanner.temperatureAt(HotColdHelper.temperatures(clue),
			at.distanceTo2D(answer));
		if (temperature == null)
		{
			return "Too far from every spot for a reading.";
		}
		HotColdTemperatureChange change = HotColdPlanner.change(answer, at, clue.getHotColdSolver().getLastWorldPoint());
		String message = HotColdPlanner.message(temperature, change);
		// A game message, as the real device gives (shown only on this computer): RuneLite's clue plugin reads it, which
		// narrows its spots and redraws its world map arrows, and Shortest Clue reads it, each once
		lastFeltAt = at;
		client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", message, null);
		int left = clue.getHotColdSolver().getPossibleLocations().size();
		return message + " " + left + (left == 1 ? " spot left: dig there." : " spots left.")
			+ (at.distanceTo2D(answer) <= 4 ? " You're on the answer: the casket would be here." : "");
	}

	/**
	 * Feels the pretend device when the player stands on the shown Feel tile and hasn't felt there yet, as if the
	 * player had clicked "Feel the device here"; null when there is nothing to feel.
	 */
	@Nullable
	public String autoFeelHotCold()
	{
		ClueScroll current = currentClue();
		if (!(current instanceof HotColdClue) || hotColdAnswer == null || client.getLocalPlayer() == null)
		{
			return null;
		}
		WorldPoint at = client.getLocalPlayer().getWorldLocation();
		WorldPoint feelAt = hotCold().feelTile();
		if (feelAt == null || !feelAt.equals(at) || at.equals(lastFeltAt)
			|| at.equals(((HotColdClue) current).getHotColdSolver().getLastWorldPoint()))
		{
			return null;
		}
		return "On the Feel tile: " + feelHotCold();
	}

	/** Tells the pretend hot/cold clue's answer. */
	public String showHotColdAnswer()
	{
		if (hotColdAnswer == null)
		{
			return "No pretend hot/cold clue.";
		}
		WorldPoint answer = hotColdAnswer.getWorldPoint();
		String away = client.getLocalPlayer() == null ? ""
			: ", " + client.getLocalPlayer().getWorldLocation().distanceTo2D(answer) + " tiles away";
		return hotColdAnswer + ": " + hotColdAnswer.getArea() + " (" + answer.getX() + "," + answer.getY()
			+ away + ")";
	}

	/** Pretends to carry the current key step's key. */
	public String carryKey()
	{
		ClueScroll clue = currentClue();
		ShortestCluePlugin.KeyStep keyStep = clue instanceof CrypticClue
			? ShortestCluePlugin.KEY_STEPS.get(((CrypticClue) clue).getText()) : null;
		if (keyStep == null)
		{
			return "This step has no key.";
		}
		return add(keyStep.keyItemId);
	}

	public String carryMangledBones()
	{
		return add(ItemID.BRUT_BARBARIAN_BONES_BAD);
	}

	public String dropMangledBones()
	{
		return remove(ItemID.BRUT_BARBARIAN_BONES_BAD) + " (as if burned on the pyre)";
	}

	/** Ends the barbarian spirit's 3 minutes at the pyre now. */
	public String endSpirit()
	{
		Peek.set(plugin, "barbarianSpiritTicksLeft", 0);
		return "The spirit's 3 minutes are over.";
	}

	/** Adds an item by id, or by name (tradeable items only). */
	public String addByIdOrName(String typed)
	{
		String text = typed.trim();
		if (text.isEmpty())
		{
			return "Type an item id or name.";
		}
		try
		{
			return add(Integer.parseInt(text));
		}
		catch (NumberFormatException e)
		{
			List<ItemPrice> found = itemManager.search(text);
			if (found.isEmpty())
			{
				return "No tradeable item named \"" + text + "\"; type its id instead.";
			}
			ItemPrice pick = found.stream().filter(item -> item.getName().equalsIgnoreCase(text)).findFirst().orElse(found.get(0));
			return add(pick.getId());
		}
	}

	private String add(int id)
	{
		Map<Integer, Integer> fake = new LinkedHashMap<>(TestHooks.fakeItems);
		fake.put(id, 1);
		TestHooks.fakeItems = Map.copyOf(fake);
		return "Pretending to carry " + itemNames(List.of(id)) + ".";
	}

	private String remove(int id)
	{
		Map<Integer, Integer> fake = new LinkedHashMap<>(TestHooks.fakeItems);
		fake.remove(id);
		TestHooks.fakeItems = Map.copyOf(fake);
		return "No longer carrying " + itemNames(List.of(id));
	}

	public String clearItems()
	{
		TestHooks.fakeItems = Map.of();
		return "Pretend items cleared.";
	}

	/** Pretends a state for the current emote step's STASH unit. */
	public String setStash(TestHooks.StashState state)
	{
		STASHUnit unit = currentUnit();
		if (unit == null)
		{
			return "Pick an emote clue with a STASH unit first.";
		}
		Map<Integer, TestHooks.StashState> stash = new HashMap<>(TestHooks.stash);
		if (state == TestHooks.StashState.REAL)
		{
			stash.remove(unit.getObjectId());
		}
		else
		{
			stash.put(unit.getObjectId(), state);
		}
		TestHooks.stash = Map.copyOf(stash);
		return unit + ": " + state + ".";
	}

	/**
	 * As if the player searched the current step's STASH unit and took its items out: the pretend items (one of each
	 * the step needs, when none are pretended yet) count as what came out.
	 */
	public String takeOutOfStash()
	{
		STASHUnit unit = currentUnit();
		if (unit == null)
		{
			return "Pick an emote clue with a STASH unit first.";
		}
		if (TestHooks.fakeItems.isEmpty())
		{
			carryStepItems();
		}
		if (TestHooks.fakeItems.isEmpty())
		{
			return "This step needs no items to take out.";
		}
		// The put-back code saves them for the step it was given on the last tick, which is this clue
		stashReturn().tookOut(unit, TestHooks.fakeItems);
		setStash(TestHooks.StashState.EMPTY);
		return "Took " + itemNames(TestHooks.fakeItems.keySet()) + " out of " + unit
			+ ". Now pick another clue (or untick this one): the path should go back to the unit.";
	}

	/** Forgets what Shortest Clue knows about STASH units and items to put back, as on a new install. */
	public String forgetStash()
	{
		TestHooks.stash = Map.of();
		Map<Integer, Boolean> filled = Peek.get(stashUnits(), "filled");
		filled.clear();
		configManager.unsetRSProfileConfiguration("shortestclue", StashUnits.CONFIG_KEY);
		configManager.unsetRSProfileConfiguration("shortestclue", StashReturn.CONFIG_KEY);
		stashUnits().load();
		stashReturn().load();
		return "Forgot every STASH unit and the items to put back (saved settings too), as on a new install.";
	}

	/** As if the player put the taken items back in the unit. */
	public String putBackInStash()
	{
		StashReturn.Taken taken = Peek.get(stashReturn(), "taken");
		STASHUnit unit = taken == null ? null : StashUnits.unit(taken.unit);
		if (unit == null)
		{
			return "Nothing was taken out of a STASH unit.";
		}
		TestHooks.fakeItems = Map.of();
		stashReturn().filled(unit.getObjectId());
		Map<Integer, TestHooks.StashState> stash = new HashMap<>(TestHooks.stash);
		stash.put(unit.getObjectId(), TestHooks.StashState.FILLED);
		TestHooks.stash = Map.copyOf(stash);
		return "Put the items back in " + unit + " (pretend items cleared, unit pretended filled).";
	}

	/**
	 * Of these emote clues, the one whose STASH unit is nearest the player (tiles apart, across planes, the way the
	 * put-back code measures it), or null.
	 */
	public EmoteClue nearestStashClue(List<EmoteClue> clues)
	{
		if (client.getLocalPlayer() == null)
		{
			return null;
		}
		WorldPoint player = client.getLocalPlayer().getWorldLocation();
		EmoteClue best = null;
		int bestDistance = Integer.MAX_VALUE;
		for (EmoteClue clue : clues)
		{
			int distance = stashDistance(clue.getStashUnit(), player);
			if (distance < bestDistance)
			{
				best = clue;
				bestDistance = distance;
			}
		}
		return best;
	}

	public int stashDistance(STASHUnit unit)
	{
		return client.getLocalPlayer() == null ? Integer.MAX_VALUE
			: stashDistance(unit, client.getLocalPlayer().getWorldLocation());
	}

	private static int stashDistance(STASHUnit unit, WorldPoint player)
	{
		int best = Integer.MAX_VALUE;
		if (unit == null)
		{
			return best;
		}
		for (WorldPoint point : unit.getWorldPoints())
		{
			best = Math.min(best, Math.max(Math.abs(point.getX() - player.getX()), Math.abs(point.getY() - player.getY())));
		}
		return best;
	}

	private STASHUnit currentUnit()
	{
		ClueScroll clue = currentClue();
		return clue instanceof EmoteClue ? ((EmoteClue) clue).getStashUnit() : null;
	}

	// ---- What Shortest Clue is doing, read from its fields ----

	/** What the plugin is doing right now, in words. */
	public String status()
	{
		if (!shortestClueStarted())
		{
			return "Shortest Clue hasn't started.";
		}
		ClueScroll clue = currentClue();
		StringBuilder sb = new StringBuilder();
		sb.append("Clue: ").append(clue == null ? "none" : clue == NoPlaceClue.INSTANCE ? "test clue with no place"
			: (clue == fakeClue.get() ? "picked " : "REAL ") + clue.getClass().getSimpleName()).append('\n');
		if (clue != null)
		{
			try
			{
				sb.append("Text: ").append(clue.getClass().getMethod("getText").invoke(clue)).append('\n');
			}
			catch (ReflectiveOperationException e)
			{
				// A clue without text
			}
		}
		Set<WorldPoint> dests = Peek.get(plugin, "currentDests");
		sb.append("Targets sent: ").append(dests.size());
		dests.stream().sorted(Comparator.comparing(WorldPoint::toString)).forEach(wp ->
			sb.append(" [").append(wp.getX()).append(',').append(wp.getY()).append(',').append(wp.getPlane()).append(']'));
		sb.append('\n');
		Set<Integer> outlined = Peek.get(Peek.get(plugin, "killOutlines"), "npcIds");
		sb.append("Kill outlines: ").append(outlined.isEmpty() ? "none" : outlined.size() + " NPC ids " + outlined).append('\n');
		Set<WorldPoint> keys = keyMapLocations(plugin);
		sb.append("Key on map: ").append(keys.isEmpty() ? "none" : keys).append('\n');
		sb.append("STASH outline: ").append(stashOutlineState()).append('\n');
		sb.append("Hot/cold: ").append(hotColdState()).append('\n');
		List<Set<Integer>> asked = Peek.get(plugin, "currentRequiredItems");
		List<Set<Integer>> shown = Peek.get(plugin, "shownItems");
		sb.append("Items asked for: ").append(itemGroupNames(asked)).append('\n');
		sb.append("Items in the shown path: ").append(shown == null ? "(path not sent yet)" : itemGroupNames(shown)).append('\n');
		if (Peek.get(plugin, "itemsQuery") != null)
		{
			sb.append("Waiting for Shortest Path's answer (").append((int) Peek.get(plugin, "itemsQueryTicks")).append(" ticks)\n");
		}
		if (clue instanceof EmoteClue)
		{
			STASHUnit unit = ((EmoteClue) clue).getStashUnit();
			sb.append("STASH unit: ").append(unit == null ? "none" : unit.name()).append('\n');
			sb.append("  game says: ").append(realStashState(unit));
			if (TestHooks.stashState(unit) != TestHooks.StashState.REAL)
			{
				sb.append(", PRETENDING: ").append(TestHooks.stashState(unit));
			}
			sb.append("\n  \"not known\" box: ").append(plugin.isStashUnknown() ? "SHOWN" : "hidden").append('\n');
		}
		sb.append("STASH put-back: ").append(stashReturnState()).append('\n');
		if (clue instanceof CrypticClue && ShortestCluePlugin.BARBARIAN_SPIRIT_STEP.equals(((CrypticClue) clue).getText()))
		{
			boolean up = Peek.call(plugin, "barbarianSpiritUp");
			sb.append("Barbarian spirit: ").append(up ? "at the pyre, " + (int) Peek.get(plugin, "barbarianSpiritTicksLeft")
				+ " ticks left" : "not up").append('\n');
		}
		sb.append("Pretend carried: ").append(TestHooks.fakeItems.isEmpty() ? "nothing" : itemNames(TestHooks.fakeItems.keySet()));
		return sb.toString();
	}

	/**
	 * What Shortest Clue would do now under each of the 8 on/off combinations of Require items, Remind to put STASH
	 * items back and Clear path when clue lost, worked out side by side without changing the real settings.
	 */
	@Nullable
	public String allSettings()
	{
		if (!shortestClueStarted())
		{
			return null;
		}
		ClueScroll clue = currentClue();
		ShortestClueConfig real = Peek.get(plugin, "config");
		StringBuilder sb = new StringBuilder();
		try
		{
			for (int bits = 0; bits < 8; bits++)
			{
				boolean require = (bits & 1) != 0;
				boolean remind = (bits & 2) != 0;
				boolean clear = (bits & 4) != 0;
				Peek.set(plugin, "config", java.lang.reflect.Proxy.newProxyInstance(
					ShortestClueConfig.class.getClassLoader(), new Class<?>[]{ShortestClueConfig.class}, (proxy, method, args) ->
					{
						switch (method.getName())
						{
							case "requireItems":
								return require;
							case "remindStashPutBack":
								return remind;
							case "clearPathOnClueLost":
								return clear;
							default:
								return method.invoke(real, args);
						}
					}));
				sb.append(require ? "Items ON " : "Items off").append(remind ? " | Reminder ON " : " | Reminder off")
					.append(clear ? " | Clear ON : " : " | Clear off: ");
				STASHUnit putBack = remind ? wouldReturnTo(clue) : null;
				if (putBack != null)
				{
					sb.append("back to ").append(putBack).append(", no items, outline \"").append(StashOutline.PUT_AWAY).append('"');
				}
				else if (clue == null)
				{
					sb.append("no clue -> path ").append(clear ? "CLEARED" : "kept");
				}
				else
				{
					Set<WorldPoint> dests = plugin.computeDestinations(clue);
					List<Set<Integer>> items = Peek.call(plugin, "requiredItems", clue);
					sb.append(dests.size()).append(" target(s); items: ").append(itemGroupNames(items));
					STASHUnit visit = Peek.call(plugin, "stashToOutline", clue, null);
					if (visit != null)
					{
						sb.append("; outline \"").append(StashOutline.TAKE_OUT).append('"');
					}
					if (require && clue instanceof EmoteClue && stashUnits().isUnknown(((EmoteClue) clue).getStashUnit()))
					{
						sb.append("; \"not known\" box");
					}
				}
				sb.append('\n');
			}
		}
		finally
		{
			Peek.set(plugin, "config", real);
		}
		return sb.toString().trim();
	}

	/** The tiles where Shortest Clue shows a key on the world map; none when no key is shown. */
	public static Set<WorldPoint> keyMapLocations(ShortestCluePlugin plugin)
	{
		ShortestCluePlugin.KeyStep shown = Peek.get(plugin, "keyOnMap");
		ShortestCluePlugin.KeyStep chickens = Peek.getStatic(ShortestCluePlugin.class, "CHICKEN_KEY_STEP");
		return shown == null || shown == chickens ? Set.of() : shown.npcLocations;
	}

	/** The unit the path would go back to with the reminder on, without changing anything. */
	private STASHUnit wouldReturnTo(ClueScroll clue)
	{
		StashReturn.Taken taken = Peek.get(stashReturn(), "taken");
		STASHUnit unit = taken == null ? null : StashUnits.unit(taken.unit);
		Client seen = Peek.get(stashReturn(), "client");
		boolean would = unit != null && client.getLocalPlayer() != null
			&& !(boolean) Peek.callStatic(StashReturn.class, "isStep", clue, taken.clue)
			&& StashReturn.carriesAll(StashUnits.carried(seen), taken.items);
		return would ? unit : null;
	}

	private String stashReturnState()
	{
		StashReturn.Taken taken = Peek.get(stashReturn(), "taken");
		if (taken == null)
		{
			return "nothing taken out";
		}
		boolean returning = Peek.get(stashReturn(), "returning");
		return (returning ? "GOING BACK to " : "items out of ") + StashUnits.unit(taken.unit) + " " + taken.items
			+ " for \"" + taken.clue + "\"";
	}

	private String stashOutlineState()
	{
		Object outline = Peek.get(plugin, "stashOutline");
		STASHUnit unit = Peek.get(outline, "unit");
		String text = Peek.get(outline, "text");
		Map<Integer, TileObject> inScene = Peek.get(outline, "units");
		return unit == null ? "none" : unit + " \"" + text + "\""
			+ (inScene.containsKey(unit.getObjectId()) ? ", in the scene" : ", not in the scene");
	}

	/** What the game says about a unit, without the pretend states. */
	private String realStashState(STASHUnit unit)
	{
		if (unit == null)
		{
			return "none";
		}
		EnumComposition builtEnum = client.getEnum(StashUnits.BUILT_ENUM);
		if (!StashUnits.built(unit.getObjectId(), key -> builtEnum == null ? -1 : builtEnum.getIntValue(key), client::getVarpValue))
		{
			return "not built";
		}
		Boolean isFilled = TestHooks.realFilled(stashUnits(), unit.getObjectId());
		return isFilled == null ? "built, not known" : isFilled ? "built, filled" : "built, empty";
	}

	private String hotColdState()
	{
		HotColdHelper helper = hotCold();
		HotColdSolver solver = Peek.get(helper, "solver");
		if (solver == null)
		{
			return "not a hot/cold clue";
		}
		HotColdPlanner.Plan current = Peek.get(helper, "plan");
		List<?> readings = Peek.get(helper, "readings");
		Map<?, ?> landings = Peek.get(helper, "landings");
		Map<?, ?> pending = Peek.get(helper, "pending");
		return (current == null ? "get the device first" : current.toString())
			+ "; readings " + readings.size() + ", landings " + landings.size()
			+ (pending.isEmpty() ? "" : ", waiting for " + pending.size() + " answers")
			+ (landings.isEmpty() ? "" : " [" + landings.values().stream().map(Object::toString)
			.collect(Collectors.joining("; ")) + "]");
	}

	private HotColdHelper hotCold()
	{
		return Peek.get(plugin, "hotCold");
	}

	private StashUnits stashUnits()
	{
		return Peek.get(plugin, "stashUnits");
	}

	private StashReturn stashReturn()
	{
		return Peek.get(plugin, "stashReturn");
	}

	private String itemGroupNames(List<Set<Integer>> groups)
	{
		if (groups.isEmpty())
		{
			return "nothing";
		}
		List<String> names = new ArrayList<>();
		for (Set<Integer> group : groups)
		{
			String first = group.isEmpty() ? "?" : itemManager.getItemComposition(group.iterator().next()).getName();
			names.add(group.size() > 1 ? first + " (or " + (group.size() - 1) + " others)" : first);
		}
		return String.join(", ", names);
	}

	public String itemNames(Collection<Integer> ids)
	{
		List<String> names = new ArrayList<>();
		for (int id : ids)
		{
			names.add(itemManager.getItemComposition(id).getName() + " (" + id + ")");
		}
		return String.join(", ", names);
	}
}
