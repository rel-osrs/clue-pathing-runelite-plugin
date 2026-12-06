package com.shortestclue;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Set;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.cluescrolls.clues.CrypticClue;
import net.runelite.client.plugins.cluescrolls.clues.emote.STASHUnit;
import org.junit.Test;

/**
 * A path for another clue, or for the trip back to a STASH unit, clears the path shown first; a new target for the
 * same clue doesn't.
 */
public class ClearFirstTest
{
	private static final Set<WorldPoint> SHOWN = Set.of(new WorldPoint(1802, 9504, 0));

	@Test
	public void anotherClueClearsThePathFirst()
	{
		CrypticClue gloria = CrypticClue.forText("Are you somewhat entertained?");
		CrypticClue wizards = CrypticClue.forText("Probably filled with wizards socks.");
		assertTrue(ShortestCluePlugin.clearsFirst(wizards, gloria, SHOWN));
	}

	@Test
	public void theSameClueDoesNotClear()
	{
		// The key step: the wizards first, then the drawers once the key is carried
		CrypticClue wizards = CrypticClue.forText("Probably filled with wizards socks.");
		assertSame(wizards, CrypticClue.forText("Probably filled with wizards socks."));
		assertFalse(ShortestCluePlugin.clearsFirst(wizards, wizards, SHOWN));
	}

	@Test
	public void nothingShownSendsNoClear()
	{
		CrypticClue wizards = CrypticClue.forText("Probably filled with wizards socks.");
		assertFalse(ShortestCluePlugin.clearsFirst(wizards, null, Set.of()));
	}

	@Test
	public void theTripBackToAStashAndTheNextClueClearFirst()
	{
		CrypticClue wizards = CrypticClue.forText("Probably filled with wizards socks.");
		STASHUnit unit = STASHUnit.BARBARIAN_OUTPOST_OBSTACLE_COURSE;
		assertTrue(ShortestCluePlugin.clearsFirst(unit, wizards, SHOWN));
		assertTrue(ShortestCluePlugin.clearsFirst(wizards, unit, SHOWN));
		assertFalse(ShortestCluePlugin.clearsFirst(unit, unit, SHOWN));
	}
}
