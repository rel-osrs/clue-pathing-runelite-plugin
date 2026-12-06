package com.shortestclue.debug;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.shortestclue.Peek;
import com.shortestclue.ShortestClueConfig;
import com.shortestclue.ShortestCluePlugin;
import com.shortestclue.TestHooks;
import com.shortestclue.TestTools;
import java.io.File;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.runelite.api.Item;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import org.junit.After;
import org.junit.Test;

/**
 * The debug plugin stays out of Shortest Clue, and what it reaches by reflection is still there.
 */
public class DebugPluginTest
{
	@After
	public void clear()
	{
		TestHooks.fakeItems = Map.of();
		TestHooks.stash = Map.of();
	}

	@Test
	public void pluginHasNoDebugCode()
	{
		assertFalse("src/main has a debug package", new File("src/main/java/com/shortestclue/debug").exists());
		assertFalse("src/main has resources (the debug icon?)", new File("src/main/resources").exists());
		for (Method setting : ShortestClueConfig.class.getDeclaredMethods())
		{
			assertFalse(setting.getName(), setting.getName().toLowerCase().contains("debug"));
		}
	}

	/**
	 * Every field and method of Shortest Clue and RuneLite's clue plugin that the debug plugin uses by name, so a
	 * rename shows here and not only in game.
	 */
	@Test
	public void reflectedNamesExist() throws ClassNotFoundException
	{
		has(ShortestCluePlugin.class, "stashUnits", "stashReturn", "currentDests", "killOutlines", "keyOnMap",
			"CHICKEN_KEY_STEP", "stashOutline", "currentRequiredItems", "shownItems", "itemsQuery", "itemsQueryTicks",
			"barbarianSpiritTicksLeft", "config", "hotCold", "clueScrollPlugin", "barbarianSpiritUp()", "requiredItems()", "stashToOutline()");
		has(Class.forName("com.shortestclue.StashUnits"), "client", "filled");
		has(Class.forName("com.shortestclue.StashReturn"), "client", "taken", "returning", "isStep()");
		has(Class.forName("com.shortestclue.KillOutlines"), "npcIds");
		has(Class.forName("com.shortestclue.StashOutline"), "unit", "text", "units");
		has(Class.forName("com.shortestclue.HotColdHelper"), "solver", "plan", "readings", "landings", "pending");
		has(ClueScrollPlugin.class, "inventoryItems", "resetClue()", "updateClue()");
	}

	/** RuneLite may start the debug plugin before Shortest Clue: its status waits instead of failing. */
	@Test
	public void waitsForShortestClueToStart()
	{
		ShortestCluePlugin plugin = new ShortestCluePlugin();
		TestTools tools = new TestTools(plugin, null, null, null, null, () -> null);
		assertFalse(tools.shortestClueStarted());
		assertEquals("Shortest Clue hasn't started.", tools.status());
		assertNull(tools.allSettings());
		Peek.set(plugin, "clueScrollPlugin", new ClueScrollPlugin());
		assertTrue(tools.shortestClueStarted());
	}

	@Test
	public void pretendItemsJoinRuneLitesInventoryAndLeaveAgain()
	{
		ClueScrollPlugin clues = new ClueScrollPlugin();
		Item[] real = {new Item(995, 100)};
		Peek.set(clues, "inventoryItems", real);
		TestHooks hooks = new TestHooks(new ShortestCluePlugin(), clues, null);

		TestHooks.fakeItems = Map.of(952, 1);
		hooks.applyItems();
		Item[] patched = Peek.get(clues, "inventoryItems");
		assertEquals(List.of(995, 952), Arrays.stream(patched).map(Item::getId).collect(java.util.stream.Collectors.toList()));

		// The same list next tick isn't patched twice
		hooks.applyItems();
		assertEquals(2, ((Item[]) Peek.get(clues, "inventoryItems")).length);

		// RuneLite reads a new inventory: the pretend items join that one
		Item[] newer = {new Item(995, 50), new Item(1, 1)};
		Peek.set(clues, "inventoryItems", newer);
		hooks.applyItems();
		assertEquals(3, ((Item[]) Peek.get(clues, "inventoryItems")).length);

		TestHooks.fakeItems = Map.of();
		hooks.applyItems();
		assertTrue(Peek.get(clues, "inventoryItems") == newer);
	}

	@Test
	public void pretendStashStatesAnswerLookupsButTheRealOnesAreKept() throws Exception
	{
		Map<Integer, Boolean> real = new TreeMap<>(Map.of(1, true, 2, false));
		Class<?> type = Class.forName("com.shortestclue.TestHooks$PretendFilled");
		java.lang.reflect.Constructor<?> make = type.getDeclaredConstructor(Map.class);
		make.setAccessible(true);
		@SuppressWarnings("unchecked")
		Map<Integer, Boolean> filled = (Map<Integer, Boolean>) make.newInstance(real);

		TestHooks.stash = Map.of(1, TestHooks.StashState.UNKNOWN, 2, TestHooks.StashState.FILLED,
			3, TestHooks.StashState.EMPTY);
		assertFalse(filled.containsKey(1));
		assertNull(filled.get(1));
		assertEquals(Boolean.TRUE, filled.get(2));
		assertEquals(Boolean.FALSE, filled.get(3));
		assertTrue(filled.containsKey(3));
		// What gets saved is still the real states
		assertEquals(Map.of(1, true, 2, false), new TreeMap<>(filled));

		TestHooks.stash = Map.of();
		assertEquals(Boolean.TRUE, filled.get(1));
		assertFalse(filled.containsKey(3));
	}

	private static void has(Class<?> type, String... names)
	{
		for (String name : names)
		{
			boolean found;
			if (name.endsWith("()"))
			{
				String method = name.substring(0, name.length() - 2);
				found = Arrays.stream(type.getDeclaredMethods()).anyMatch(m -> m.getName().equals(method));
			}
			else
			{
				found = Arrays.stream(type.getDeclaredFields()).anyMatch(f -> f.getName().equals(name));
			}
			assertTrue(type.getSimpleName() + "." + name + " is gone: update the debug plugin (src/test)", found);
		}
	}
}
