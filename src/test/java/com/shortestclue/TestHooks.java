package com.shortestclue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import net.runelite.client.plugins.cluescrolls.clues.emote.STASHUnit;

/**
 * Test tools only (src/test, never in the plugin jar): game state the test tools panel pretends, so each feature can
 * be tried without real keys, items or STASH units. Shortest Clue has no hooks for it; while installed:
 * <ul>
 * <li>RuneLite's clue plugin's inventory list (which Shortest Clue reads) gets the pretend items added;</li>
 * <li>StashUnits and StashReturn see the client through a stand-in that adds the pretend items to the inventory
 * and pretends the STASH units' built bits;</li>
 * <li>StashUnits' map of filled units answers with the pretended states (its saved data stays the real one).</li>
 * </ul>
 * Written on the client thread.
 */
public final class TestHooks
{
	public enum StashState
	{
		REAL("As the game says"),
		FILLED("Built and filled"),
		EMPTY("Built and empty"),
		UNKNOWN("Built, not known"),
		NOT_BUILT("Not built");

		private final String label;

		StashState(String label)
		{
			this.label = label;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	/** Items the player pretends to carry in the inventory: item id -> count. */
	public static volatile Map<Integer, Integer> fakeItems = Map.of();

	/** STASH unit object id -> the state to pretend; units not in it are as the game says. */
	public static volatile Map<Integer, StashState> stash = Map.of();

	private static final int[] BUILT_VARPS = {
		VarPlayerID.HH_CONSTRUCTED_EASY, VarPlayerID.HH_CONSTRUCTED_MEDIUM, VarPlayerID.HH_CONSTRUCTED_HARD,
		VarPlayerID.HH_CONSTRUCTED_ELITE, VarPlayerID.HH_CONSTRUCTED_MASTER, VarPlayerID.HH_CONSTRUCTED_BEGINNER
	};

	private final ClueScrollPlugin clueScrollPlugin;
	private final Client client;
	private final StashUnits stashUnits;
	private final StashReturn stashReturn;

	private Map<Integer, Boolean> realFilled;
	private PretendFilled pretendFilled;
	private Item[] patchedInventory;

	public TestHooks(ShortestCluePlugin plugin, ClueScrollPlugin clueScrollPlugin, Client client)
	{
		this.clueScrollPlugin = clueScrollPlugin;
		this.client = client;
		this.stashUnits = Peek.get(plugin, "stashUnits");
		this.stashReturn = Peek.get(plugin, "stashReturn");
	}

	/** Puts the stand-ins in place. Client thread. */
	public void install()
	{
		Client standIn = clientStandIn();
		Peek.set(stashUnits, "client", standIn);
		Peek.set(stashReturn, "client", standIn);
		realFilled = Peek.get(stashUnits, "filled");
		pretendFilled = new PretendFilled(realFilled);
		Peek.set(stashUnits, "filled", pretendFilled);
		applyItems();
	}

	/** Takes the stand-ins away again, keeping what the plugin learned meanwhile. Client thread. */
	public void uninstall()
	{
		fakeItems = Map.of();
		stash = Map.of();
		applyItems();
		Peek.set(stashUnits, "client", client);
		Peek.set(stashReturn, "client", client);
		if (pretendFilled != null)
		{
			realFilled.clear();
			realFilled.putAll(pretendFilled);
			Peek.set(stashUnits, "filled", realFilled);
			pretendFilled = null;
		}
	}

	// Before Shortest Clue's tick (priority 0), so it reads the pretend items
	@Subscribe(priority = 1)
	public void onGameTick(GameTick event)
	{
		applyItems();
	}

	// After RuneLite's clue plugin has read the new inventory
	@Subscribe(priority = -1)
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.INV)
		{
			applyItems();
		}
	}

	/** Adds the pretend items to RuneLite's clue plugin's inventory list, or takes them out again. */
	public void applyItems()
	{
		Item[] now = Peek.get(clueScrollPlugin, "inventoryItems");
		// RuneLite replaces the list on every inventory change; the same list is still the one patched last time
		Item[] real = now != null && now == patchedInventory ? baseInventory : now;
		baseInventory = real;
		Item[] wanted = fakeItems.isEmpty() ? real : withFakeItems(real);
		if (wanted != now)
		{
			Peek.set(clueScrollPlugin, "inventoryItems", wanted);
		}
		patchedInventory = wanted;
	}

	/** RuneLite's own inventory list, before the pretend items were added. */
	private Item[] baseInventory;

	/** What StashUnits learned about a unit (true filled, false empty, null not known), without the pretend states. */
	static Boolean realFilled(StashUnits stashUnits, int unit)
	{
		Map<Integer, Boolean> filled = Peek.get(stashUnits, "filled");
		return filled instanceof PretendFilled ? ((PretendFilled) filled).real(unit) : filled.get(unit);
	}

	static StashState stashState(STASHUnit unit)
	{
		return unit == null ? StashState.REAL : stash.getOrDefault(unit.getObjectId(), StashState.REAL);
	}

	/** The inventory with the pretend items added. */
	static Item[] withFakeItems(Item[] inventory)
	{
		Map<Integer, Integer> fake = fakeItems;
		if (fake.isEmpty())
		{
			return inventory;
		}
		Item[] items = inventory == null ? new Item[0] : inventory;
		Item[] all = Arrays.copyOf(items, items.length + fake.size());
		int i = items.length;
		for (Map.Entry<Integer, Integer> item : fake.entrySet())
		{
			all[i++] = new Item(item.getKey(), item.getValue());
		}
		return all;
	}

	/** The client as StashUnits and StashReturn see it: the pretend items carried, the pretend units built or not. */
	private Client clientStandIn()
	{
		InvocationHandler handler = (proxy, method, args) ->
		{
			Object result = forward(client, method, args);
			if (method.getName().equals("getItemContainer") && args != null && args.length == 1
				&& Integer.valueOf(InventoryID.INV).equals(args[0]) && result != null && !fakeItems.isEmpty())
			{
				return inventoryStandIn((ItemContainer) result);
			}
			if (method.getName().equals("getVarpValue") && args != null && args.length == 1 && args[0] instanceof Integer)
			{
				return builtBits((Integer) args[0], (Integer) result);
			}
			return result;
		};
		return (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class}, handler);
	}

	private static ItemContainer inventoryStandIn(ItemContainer real)
	{
		InvocationHandler handler = (proxy, method, args) ->
		{
			switch (method.getName())
			{
				case "getItems":
					return withFakeItems(real.getItems());
				case "count":
					if (args != null && args.length == 1 && args[0] instanceof Integer)
					{
						return real.count((Integer) args[0]) + fakeItems.getOrDefault(args[0], 0);
					}
					break;
				case "contains":
					if (args != null && args.length == 1 && args[0] instanceof Integer)
					{
						return real.contains((Integer) args[0]) || fakeItems.containsKey(args[0]);
					}
					break;
				default:
					break;
			}
			return forward(real, method, args);
		};
		return (ItemContainer) Proxy.newProxyInstance(ItemContainer.class.getClassLoader(),
			new Class<?>[]{ItemContainer.class}, handler);
	}

	/** A STASH tier's built varp with the bits of the pretended units set (built) or cleared (not built). */
	private int builtBits(int varp, int value)
	{
		int tier = -1;
		for (int i = 0; i < BUILT_VARPS.length; i++)
		{
			if (BUILT_VARPS[i] == varp)
			{
				tier = i + 1;
			}
		}
		if (tier == -1 || stash.isEmpty())
		{
			return value;
		}
		EnumComposition builtEnum = client.getEnum(StashUnits.BUILT_ENUM);
		if (builtEnum == null)
		{
			return value;
		}
		for (Map.Entry<Integer, StashState> pretend : stash.entrySet())
		{
			int tierBit = builtEnum.getIntValue(pretend.getKey());
			if (tierBit == -1 || ((tierBit >> 14) & 0x3FFF) != tier)
			{
				continue;
			}
			int bit = tierBit & 0x3FFF;
			if (bit < 0 || bit >= 32)
			{
				continue;
			}
			value = pretend.getValue() == StashState.NOT_BUILT ? value & ~(1 << bit) : value | (1 << bit);
		}
		return value;
	}

	private static Object forward(Object target, Method method, Object[] args) throws Throwable
	{
		try
		{
			return method.invoke(target, args);
		}
		catch (InvocationTargetException e)
		{
			throw e.getCause();
		}
	}

	/**
	 * StashUnits' map of filled units: it keeps the real states (what gets saved), but answers lookups with the
	 * pretended ones.
	 */
	private static final class PretendFilled extends TreeMap<Integer, Boolean>
	{
		PretendFilled(Map<Integer, Boolean> real)
		{
			super(real);
		}

		Boolean real(Object key)
		{
			return super.get(key);
		}

		@Override
		public Boolean get(Object key)
		{
			StashState state = stash.get(key);
			if (state == null || state == StashState.REAL)
			{
				return super.get(key);
			}
			return state == StashState.FILLED ? Boolean.TRUE : state == StashState.UNKNOWN ? null : Boolean.FALSE;
		}

		@Override
		public boolean containsKey(Object key)
		{
			StashState state = stash.get(key);
			if (state == null || state == StashState.REAL)
			{
				return super.containsKey(key);
			}
			return state != StashState.UNKNOWN;
		}
	}
}
