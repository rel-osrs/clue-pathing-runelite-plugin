package com.shortestclue;

import static net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirements.item;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Set;
import net.runelite.api.Item;
import net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirement;
import org.junit.Test;

/**
 * An emote clue's items waiting in its STASH unit: the path goes to the unit first, unless the player already wears
 * and carries all of them.
 */
public class TakeOutFirstTest
{
	private static final int ITEM_COUNT = 20;
	private static final int HAT = 1;
	private static final int BOOTS = 2;
	private static final ItemRequirement[] HAT_AND_BOOTS = {item(HAT), item(BOOTS)};

	private static List<Set<Integer>> missing(int... carried)
	{
		Item[] items = new Item[carried.length];
		for (int i = 0; i < carried.length; i++)
		{
			items[i] = new Item(carried[i], 1);
		}
		return ShortestCluePlugin.itemsNeeded(HAT_AND_BOOTS, items, ITEM_COUNT, id -> false);
	}

	@Test
	public void aFilledUnitIsVisitedFirst()
	{
		assertTrue(ShortestCluePlugin.takeOutFirst(true, missing()));
	}

	@Test
	public void aFilledUnitIsVisitedFirstWhenOnlySomeItemsAreCarried()
	{
		assertTrue(ShortestCluePlugin.takeOutFirst(true, missing(HAT)));
	}

	@Test
	public void carryingEveryItemGoesStraightToTheEmoteSpot()
	{
		// A second set, or a search that wasn't noticed: the unit still counts as filled
		assertFalse(ShortestCluePlugin.takeOutFirst(true, missing(HAT, BOOTS)));
	}

	@Test
	public void aUnitNotKnownToBeFilledIsNotVisited()
	{
		assertFalse(ShortestCluePlugin.takeOutFirst(false, missing()));
	}
}
