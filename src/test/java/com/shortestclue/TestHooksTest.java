package com.shortestclue;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.TreeMap;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import net.runelite.client.plugins.cluescrolls.clues.emote.STASHUnit;
import org.junit.After;
import org.junit.Test;

/**
 * The debug plugin's pretend items and STASH unit states, put in place on the real STASH classes from outside, and
 * taken away again.
 */
public class TestHooksTest
{
	/** A unit and its packed tier (2 = medium) and bit (5) in the built enum. */
	private static final STASHUnit UNIT = STASHUnit.values()[0];
	private static final int TIER_BIT = (2 << 14) | 5;

	@After
	public void clear()
	{
		TestHooks.fakeItems = Map.of();
		TestHooks.stash = Map.of();
	}

	@Test
	public void pretendsAndPutsBack()
	{
		Client client = client();
		StashReturn stashReturn = new StashReturn(client, null, null);
		StashUnits stashUnits = new StashUnits(client, null, stashReturn);
		Map<Integer, Boolean> filled = Peek.get(stashUnits, "filled");
		filled.put(UNIT.getObjectId(), true);
		ShortestCluePlugin plugin = new ShortestCluePlugin();
		Peek.set(plugin, "stashUnits", stashUnits);
		Peek.set(plugin, "stashReturn", stashReturn);
		ClueScrollPlugin clues = new ClueScrollPlugin();

		TestHooks hooks = new TestHooks(plugin, clues, client);
		hooks.install();
		assertTrue(stashUnits.isFilled(UNIT));
		assertFalse(stashUnits.isUnknown(UNIT));

		// Pretend items: in what the STASH code sees carried
		TestHooks.fakeItems = Map.of(952, 1);
		Client seen = Peek.get(stashReturn, "client");
		assertEquals(Map.of(995, 10, 952, 1), StashUnits.carried(seen));

		// Pretend states
		TestHooks.stash = Map.of(UNIT.getObjectId(), TestHooks.StashState.UNKNOWN);
		assertTrue(stashUnits.isUnknown(UNIT));
		assertFalse(stashUnits.isFilled(UNIT));
		TestHooks.stash = Map.of(UNIT.getObjectId(), TestHooks.StashState.EMPTY);
		assertFalse(stashUnits.isFilled(UNIT));
		assertFalse(stashUnits.isUnknown(UNIT));
		TestHooks.stash = Map.of(UNIT.getObjectId(), TestHooks.StashState.NOT_BUILT);
		assertFalse(stashUnits.isUnknown(UNIT));
		assertEquals(Boolean.TRUE, TestHooks.realFilled(stashUnits, UNIT.getObjectId()));

		hooks.uninstall();
		assertSame(client, Peek.get(stashUnits, "client"));
		assertSame(client, Peek.get(stashReturn, "client"));
		assertSame(filled, Peek.get(stashUnits, "filled"));
		assertEquals(new TreeMap<>(Map.of(UNIT.getObjectId(), true)), filled);
		assertTrue(stashUnits.isFilled(UNIT));
		assertEquals(Map.of(995, 10), StashUnits.carried(client));
	}

	/** A client whose inventory holds 10 coins and whose only STASH unit is built. */
	private static Client client()
	{
		Item[] coins = {new Item(995, 10)};
		ItemContainer inventory = fake(ItemContainer.class, (method, args) -> method.equals("getItems") ? coins : null);
		EnumComposition builtEnum = fake(EnumComposition.class, (method, args) ->
			method.equals("getIntValue") ? ((Integer) args[0] == UNIT.getObjectId() ? TIER_BIT : -1) : null);
		return fake(Client.class, (method, args) ->
		{
			switch (method)
			{
				case "getItemContainer":
					return Integer.valueOf(InventoryID.INV).equals(args[0]) ? inventory : null;
				case "getEnum":
					return (Integer) args[0] == StashUnits.BUILT_ENUM ? builtEnum : null;
				case "getVarpValue":
					return (Integer) args[0] == VarPlayerID.HH_CONSTRUCTED_MEDIUM ? 1 << 5 : 0;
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
			return returns == long.class ? (Object) 0L : null;
		});
	}
}
