package com.shortestclue;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.CrypticClue;
import net.runelite.client.plugins.cluescrolls.clues.EmoteClue;
import net.runelite.client.plugins.cluescrolls.clues.emote.STASHUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

/**
 * Every clue situation with Shortest Clue's three behaviour settings in all 8 on/off combinations: what is asked of
 * Shortest Path follows "Require items", the trip back to a STASH unit follows "Remind to put STASH items back", and
 * neither setting changes anything else.
 */
@RunWith(Parameterized.class)
public class SettingsTest
{
	private static final String DIG = "Dig where only the skilled, the wealthy, or the brave can choose not to visit again.";
	private static final String SPECTRES = "You'll have to plug your nose if you use this source of herbs.";
	private static final String IFFIE = "Cheer at Iffie Nitter. Equip a chef hat and a red cape.";
	private static final String KEY_STEP = "Probably filled with wizards socks.";

	@Parameterized.Parameters(name = "requireItems={0} remindStashPutBack={1} clearPathOnClueLost={2}")
	public static Collection<Object[]> settings()
	{
		List<Object[]> all = new ArrayList<>();
		for (int bits = 0; bits < 8; bits++)
		{
			all.add(new Object[]{(bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0});
		}
		return all;
	}

	private final boolean requireItems;
	private final boolean remindStashPutBack;
	private final ShortestClueConfig config;

	public SettingsTest(boolean requireItems, boolean remindStashPutBack, boolean clearPathOnClueLost)
	{
		this.requireItems = requireItems;
		this.remindStashPutBack = remindStashPutBack;
		Map<String, Boolean> values = Map.of("requireItems", requireItems, "remindStashPutBack", remindStashPutBack,
			"clearPathOnClueLost", clearPathOnClueLost);
		this.config = fake(ShortestClueConfig.class, (name, args) -> values.getOrDefault(name, false));
	}

	@Test
	public void digStepAsksForASpadeOnlyWithRequireItems() throws Exception
	{
		CrypticClue clue = CrypticClue.forText(DIG);
		assertTrue(clue.isRequiresSpade());
		assertEquals(requireItems ? List.of(Set.of(ItemID.SPADE)) : List.of(), requiredItems(plugin(Set.of()), clue));
		assertEquals(Set.of(clue.getLocation(null)), plugin(Set.of()).computeDestinations(clue));
	}

	@Test
	public void killStepAsksForItsItemsOnlyWithRequireItemsAndOnlyWhenNotCarried() throws Exception
	{
		CrypticClue clue = CrypticClue.forText(SPECTRES);
		List<Set<Integer>> needed = ShortestCluePlugin.KILL_ITEMS.get(SPECTRES);
		assertEquals(requireItems ? needed : List.of(), requiredItems(plugin(Set.of()), clue));
		assertEquals(List.of(), requiredItems(plugin(Set.of(ItemID.SLAYER_NOSEPEG)), clue));
		// The places and the outlines don't depend on the setting
		assertEquals(ShortestCluePlugin.KILL_LOCATIONS.get(SPECTRES), plugin(Set.of()).computeDestinations(clue));
		assertEquals(ShortestCluePlugin.KILL_NPCS.get(SPECTRES), plugin(Set.of()).npcsToKill(clue));
	}

	@Test
	public void emoteStepAsksForItsItemsOnlyWithRequireItems() throws Exception
	{
		EmoteClue clue = EmoteClue.forText(IFFIE);
		assertNotNull(clue);
		List<Set<Integer>> asked = requiredItems(plugin(Set.of()), clue);
		if (requireItems)
		{
			assertEquals("a chef's hat and a red cape", 2, asked.size());
			assertTrue(asked.get(0).contains(ItemID.CHEFS_HAT) || asked.get(1).contains(ItemID.CHEFS_HAT));
		}
		else
		{
			assertEquals(List.of(), asked);
		}
	}

	@Test
	public void keyStepGoesToTheNpcWhateverTheSettings() throws Exception
	{
		CrypticClue clue = CrypticClue.forText(KEY_STEP);
		ShortestCluePlugin.KeyStep step = ShortestCluePlugin.KEY_STEPS.get(KEY_STEP);
		assertEquals(step.npcLocations, plugin(Set.of()).computeDestinations(clue));
		assertEquals(Set.of(clue.getLocation(null)), plugin(Set.of(step.keyItemId)).computeDestinations(clue));
		assertEquals(List.of(), requiredItems(plugin(Set.of()), clue));
	}

	@Test
	public void tripBackToAStashUnitOnlyWithTheReminder() throws Exception
	{
		STASHUnit unit = STASHUnit.FINE_CLOTHES_ENTRANCE;
		Map<Integer, Integer> items = Map.of(ItemID.CHEFS_HAT, 1);
		StashReturn stashReturn = new StashReturn(client(unit.getWorldPoints()[0], items), null, config);
		set(stashReturn, "taken", new StashReturn.Taken(unit.getObjectId(), IFFIE, items));

		ClueScroll nextClue = CrypticClue.forText(DIG);
		assertEquals(remindStashPutBack ? unit : null, stashReturn.update(nextClue));
		assertEquals("not while still on the step that uses them", null, stashReturn.update(EmoteClue.forText(IFFIE)));
	}

	@Test
	public void tripBackNeedsTheItemsStillCarried() throws Exception
	{
		STASHUnit unit = STASHUnit.FINE_CLOTHES_ENTRANCE;
		StashReturn stashReturn = new StashReturn(client(unit.getWorldPoints()[0], Map.of()), null, config);
		set(stashReturn, "taken", new StashReturn.Taken(unit.getObjectId(), IFFIE, Map.of(ItemID.CHEFS_HAT, 1)));
		assertEquals(null, stashReturn.update(CrypticClue.forText(DIG)));
	}

	// ---- fakes ----

	/** A plugin with this config that sees the player carrying these items (and an empty bank). */
	private ShortestCluePlugin plugin(Set<Integer> carried) throws Exception
	{
		ShortestCluePlugin plugin = new ShortestCluePlugin()
		{
			@Override
			boolean hasAny(Set<Integer> wanted)
			{
				return wanted.stream().anyMatch(carried::contains);
			}
		};
		Client client = client(new WorldPoint(3200, 3200, 0), Map.of());
		set(plugin, "config", config);
		set(plugin, "client", client);
		ClueScrollPlugin clueScrollPlugin = new ClueScrollPlugin();
		Item[] inventory = carried.stream().map(id -> new Item(id, 1)).toArray(Item[]::new);
		set(clueScrollPlugin, "inventoryItems", inventory);
		set(plugin, "clueScrollPlugin", clueScrollPlugin);
		set(plugin, "stashUnits", new StashUnits(client, null, null));
		return plugin;
	}

	@SuppressWarnings("unchecked")
	private static List<Set<Integer>> requiredItems(ShortestCluePlugin plugin, ClueScroll clue) throws Exception
	{
		Method method = ShortestCluePlugin.class.getDeclaredMethod("requiredItems", ClueScroll.class);
		method.setAccessible(true);
		return (List<Set<Integer>>) method.invoke(plugin, clue);
	}

	/** A client whose player stands here, carrying these items, with 30 000 items that aren't noted. */
	private static Client client(WorldPoint location, Map<Integer, Integer> carried)
	{
		Player player = fake(Player.class, (name, args) -> name.equals("getWorldLocation") ? location : null);
		Item[] items = carried.entrySet().stream().map(e -> new Item(e.getKey(), e.getValue())).toArray(Item[]::new);
		ItemContainer inventory = fake(ItemContainer.class, (name, args) -> name.equals("getItems") ? items : null);
		ItemComposition notNoted = fake(ItemComposition.class, (name, args) -> name.equals("getNote") ? -1 : null);
		return fake(Client.class, (name, args) ->
		{
			switch (name)
			{
				case "getLocalPlayer":
					return player;
				case "getItemContainer":
					return (int) args[0] == InventoryID.INV ? inventory : null;
				case "getItemCount":
					return 30000;
				case "getItemDefinition":
					return notNoted;
				default:
					return null;
			}
		});
	}

	interface Answer
	{
		Object answer(String method, Object[] args);
	}

	/** An interface whose methods give these answers, or else false / 0 / null. */
	@SuppressWarnings("unchecked")
	private static <T> T fake(Class<T> type, Answer answer)
	{
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) ->
		{
			if (method.getName().equals("equals"))
			{
				return proxy == args[0];
			}
			if (method.getName().equals("hashCode"))
			{
				return System.identityHashCode(proxy);
			}
			Object value = answer.answer(method.getName(), args);
			if (value != null)
			{
				return value;
			}
			Class<?> returns = method.getReturnType();
			if (returns == boolean.class)
			{
				return false;
			}
			if (returns == int.class)
			{
				return 0;
			}
			if (returns == long.class)
			{
				return 0L;
			}
			return null;
		});
	}

	private static void set(Object target, String field, Object value) throws Exception
	{
		Class<?> type = target.getClass();
		while (type != null)
		{
			try
			{
				Field f = type.getDeclaredField(field);
				f.setAccessible(true);
				f.set(target, value);
				return;
			}
			catch (NoSuchFieldException e)
			{
				type = type.getSuperclass();
			}
		}
		throw new NoSuchFieldException(field);
	}
}
