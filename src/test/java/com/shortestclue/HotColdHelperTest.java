package com.shortestclue;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.cluescrolls.clues.HotColdClue;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdLocation;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdSolver;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdTemperature;
import org.junit.Test;

public class HotColdHelperTest
{
	private static final String BEGINNER_TEXT = "Buried beneath the ground, who knows where it's found. Lucky for you,"
		+ " A man called Reldo may have a clue.";

	@Test
	public void aRoutesTeleportsGiveLandingTilesAndItsDoorsDoNot() throws Exception
	{
		HotColdHelper helper = new HotColdHelper(null, null);
		WorldPoint start = new WorldPoint(3200, 3200, 0);
		WorldPoint camelot = new WorldPoint(2757, 3477, 0);
		WorldPoint door = new WorldPoint(2758, 3478, 0);
		List<WorldPoint> path = List.of(start, camelot, door, new WorldPoint(2759, 3479, 0));
		List<Map<String, Object>> transports = List.of(
			Map.of("origin", start, "destination", camelot, "displayInfo", "Camelot Teleport"),
			Map.of("origin", camelot, "destination", door, "displayInfo", "Open Door"));
		// 4 ticks of teleport, then 2 steps and a door
		helper.addLandings(path, transports, 7);

		Map<?, ?> landings = (Map<?, ?>) field(helper, "landings");
		assertEquals(Set.of(camelot), landings.keySet());
		HotColdPlanner.Place place = (HotColdPlanner.Place) landings.get(camelot);
		assertEquals(5, place.ticks);
		assertEquals("Camelot Teleport", place.how);
	}

	@Test
	public void aLandingInAHouseOrCaveIsLeftOut() throws Exception
	{
		HotColdHelper helper = new HotColdHelper(null, null);
		WorldPoint start = new WorldPoint(3200, 3200, 0);
		WorldPoint house = new WorldPoint(1858, 7051, 0);
		helper.addLandings(List.of(start, house), List.of(
			Map.of("origin", start, "destination", house, "displayInfo", "D I Q")), 5);
		assertTrue(((Map<?, ?>) field(helper, "landings")).isEmpty());
	}

	@Test
	public void aSlowTeleportMustClearMoreThanAQuickOne()
	{
		// A minigame teleport (24 ticks) clearing 60% loses to a 4-tick teleport clearing 40%
		assertTrue(HotColdPlanner.rate(0.40, 4) > HotColdPlanner.rate(0.60, 24));
		// but not clearing 68%, nor to a quick one clearing 15%
		assertTrue(HotColdPlanner.rate(0.40, 4) < HotColdPlanner.rate(0.68, 24));
		assertTrue(HotColdPlanner.rate(0.15, 4) < HotColdPlanner.rate(0.68, 24));
		// Twice the time (10 + 10 ticks against 30 + 10) is worth 1.4 times the spots
		assertEquals(HotColdPlanner.rate(1, 10), HotColdPlanner.rate(Math.sqrt(2), 30), 1e-9);
	}

	@Test
	public void answersForOtherQueriesAreLeftAlone()
	{
		HotColdHelper helper = new HotColdHelper(null, null);
		assertFalse(helper.onResult(Map.of("id", "shortestclue-items-1")));
		assertTrue(helper.onResult(Map.of("id", "shortestclue-hotcold-7")));
	}

	@Test
	public void withOneSpotLeftTheClueGivesThatSpotAsItsTarget()
	{
		HotColdClue clue = HotColdClue.forText(BEGINNER_TEXT, -1);
		HotColdSolver solver = clue.getHotColdSolver();
		HotColdLocation answer = HotColdLocation.ICE_MOUNTAIN;
		WorldPoint[] feel = {new WorldPoint(3211, 3494, 0), new WorldPoint(3007, 3490, 0)};
		for (WorldPoint at : feel)
		{
			solver.signal(at, HotColdPlanner.temperatureAt(HotColdTemperature.BEGINNER_HOT_COLD_TEMPERATURES,
				at.distanceTo2D(answer.getWorldPoint())), null);
		}
		assertEquals(Set.of(answer), solver.getPossibleLocations());
		assertArrayEquals(new WorldPoint[]{answer.getWorldPoint()}, clue.getLocations(null));
	}

	private static Object field(Object target, String name) throws Exception
	{
		Field field = target.getClass().getDeclaredField(name);
		field.setAccessible(true);
		return field.get(target);
	}
}
