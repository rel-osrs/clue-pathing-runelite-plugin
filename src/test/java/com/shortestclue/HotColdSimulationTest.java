package com.shortestclue;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdArea;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdLocation;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdSolver;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdTemperature;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdTemperatureChange;
import org.junit.Test;

/**
 * Plays every master and every beginner hot/cold clue to the end, once with each spot as the answer, the way the
 * plan says: feel here or a step away, take a teleport, or go to the nearest spot left. The readings come from the
 * answer's distance, and RuneLite's own solver narrows the spots alongside the planner's copy of its rules.
 */
public class HotColdSimulationTest
{
	private static final WorldPoint JORRAL = new WorldPoint(2436, 3347, 0);
	private static final WorldPoint RELDO = new WorldPoint(3211, 3494, 0);

	/** Teleport landings a well-equipped player might have (roughly where they land). */
	static final List<HotColdPlanner.Place> LANDINGS = places(
		"Varrock Teleport", 3213, 3424, "Lumbridge Teleport", 3222, 3218, "Falador Teleport", 2965, 3378,
		"Camelot Teleport", 2757, 3477, "Ardougne Teleport", 2662, 3305, "Watchtower Teleport", 2584, 3097,
		"Trollheim Teleport", 2890, 3676, "Kourend Castle Teleport", 1643, 3673, "Amulet of glory: Draynor", 3105, 3251,
		"Amulet of glory: Al Kharid", 3293, 3163, "Amulet of glory: Edgeville", 3087, 3496,
		"Amulet of glory: Karamja", 2918, 3176, "Kharyrll Teleport", 3493, 3472, "Teleport crystal: Lletya", 2330, 3172,
		"Enchanted lyre: Rellekka", 2643, 3676, "Games necklace: Burthorpe", 2898, 3553,
		"Ring of dueling: Castle Wars", 2440, 3090, "Feldip hills: Gu'Tanoth", 2513, 3046,
		"Desert amulet: Nardah", 3423, 2917, "Pollnivneach Teleport", 3359, 2972, "Ectophial", 3659, 3517,
		"Skills necklace: Fishing Guild", 2611, 3392, "Games necklace: Barbarian Outpost", 2519, 3571,
		"Xeric's talisman: Hosidius", 1744, 3517, "Skills necklace: Farming Guild", 1249, 3718,
		"Mount Karuulm Teleport", 1311, 3796, "Fairy ring: Mos Le'Harmless", 3684, 2970,
		"Fairy ring: Wilderness", 3129, 3496, "Burning amulet: Chaos Temple", 3236, 3638, "Fairy ring: Ape Atoll", 2740, 2738,
		"Tithe Farm Minigame Teleport", 1792, 3501, "Castle Wars Minigame Teleport", 2442, 3093);

	private static final double MIN_CLEARED = 0.10;

	static final class Result
	{
		int readings;
		int steps;
		int teleports;
		int digs;
		boolean solved;
		int left;
		/** Roughly how long the clue took: teleports, steps and walks, and each reading. */
		int ticks;
	}

	@Test
	public void everyMasterSpotIsFoundAndNeverRuledOut()
	{
		report("Master", play(false, JORRAL, LANDINGS));
	}

	@Test
	public void everyBeginnerSpotIsFoundAndNeverRuledOut()
	{
		report("Beginner", play(true, RELDO, LANDINGS));
	}

	@Test
	public void withNoTeleportsStepsAndDigsStillFindEverySpot()
	{
		report("Master, no teleports", play(false, JORRAL, List.of()));
	}

	@Test
	public void theDeviceMessagesReadBackAsTheSameReading()
	{
		for (HotColdTemperature temperature : HotColdTemperature.values())
		{
			Set<HotColdTemperature> set = EnumSet.copyOf(HotColdTemperature.MASTER_HOT_COLD_TEMPERATURES);
			if (!set.contains(temperature))
			{
				set = HotColdTemperature.BEGINNER_HOT_COLD_TEMPERATURES;
			}
			for (HotColdTemperatureChange change : new HotColdTemperatureChange[]{null, HotColdTemperatureChange.WARMER,
				HotColdTemperatureChange.COLDER, HotColdTemperatureChange.SAME})
			{
				String message = HotColdPlanner.message(temperature, change);
				assertEquals(message, temperature, HotColdTemperature.getFromTemperatureSet(set, message));
				assertEquals(message, change, HotColdTemperatureChange.of(message));
			}
		}
	}

	@Test
	public void aTeleportClearingTooLittleIsNotSuggested()
	{
		// Two spots far apart, both the same distance from the only landing: a reading there clears nothing
		List<HotColdLocation> two = List.of(HotColdLocation.values()[0], HotColdLocation.values()[1]);
		HotColdPlanner.Plan plan = HotColdPlanner.plan(two, null, new WorldPoint(0, 0, 0), List.of(), List.of(),
			HotColdTemperature.MASTER_HOT_COLD_TEMPERATURES, List.of(), 1.0);
		assertEquals(HotColdPlanner.Kind.DIG, plan.kind);
	}

	@Test
	public void justLandedFeelsOnTheLandingTile()
	{
		// After a reading at Jorral, land at each teleport: feel where you landed, unless a tile a step away clears
		// at least STAY_MARGIN more of the spots
		Set<HotColdTemperature> temperatures = HotColdTemperature.MASTER_HOT_COLD_TEMPERATURES;
		List<HotColdLocation> master = Arrays.stream(HotColdLocation.values())
			.filter(l -> !l.isBeginnerClue()).collect(Collectors.toList());
		HotColdTemperature cold = HotColdTemperature.COLD;
		List<HotColdLocation> remaining = HotColdPlanner.keep(master, JORRAL, null, cold, null);
		List<HotColdPlanner.Reading> readings = List.of(new HotColdPlanner.Reading(JORRAL, cold));
		Map<HotColdLocation, Integer> weights = HotColdPlanner.weights(remaining, readings, temperatures);
		int stayed = 0;
		int stepped = 0;
		for (HotColdPlanner.Place landing : LANDINGS)
		{
			HotColdPlanner.Plan plan = HotColdPlanner.plan(remaining, JORRAL, landing.point, stepTiles(landing.point),
				List.of(), temperatures, readings, MIN_CLEARED);
			if (plan.kind != HotColdPlanner.Kind.STEP)
			{
				continue;
			}
			if (plan.feelAt.equals(landing.point))
			{
				stayed++;
				continue;
			}
			stepped++;
			double here = HotColdPlanner.cleared(remaining, weights, JORRAL, landing.point, temperatures);
			assertTrue(landing.how + ": a step only when it clears clearly more",
				here < MIN_CLEARED || plan.cleared >= here + HotColdPlanner.STAY_MARGIN);
		}
		System.out.printf("HOTCOLD landings: feel where you landed %d, a step away %d%n", stayed, stepped);
		assertTrue("most landings feel where you landed", stayed > 2 * stepped);
	}

	@Test
	public void theWildernessBoxHoldsExactlyTheWildernessSpots()
	{
		for (HotColdLocation spot : HotColdLocation.values())
		{
			assertEquals(spot.name(), spot.getHotColdArea() == HotColdArea.WILDERNESS,
				HotColdPlanner.inWilderness(spot.getWorldPoint()));
		}
	}

	@Test
	public void aWildernessTeleportOnlyWhenEverySpotLeftIsThere()
	{
		List<HotColdPlanner.Place> wildOnly = places("Level 19 Wilderness", 3227, 3667);
		WorldPoint lumbridge = new WorldPoint(3222, 3218, 0);
		HotColdLocation outside = Arrays.stream(HotColdLocation.values())
			.filter(l -> !l.isBeginnerClue() && l.getHotColdArea() != HotColdArea.WILDERNESS).findFirst().orElseThrow();
		List<HotColdLocation> mixed = List.of(HotColdLocation.WILDERNESS_20, HotColdLocation.WILDERNESS_27, outside);
		HotColdPlanner.Plan plan = HotColdPlanner.plan(mixed, lumbridge, lumbridge, List.of(), wildOnly,
			HotColdTemperature.MASTER_HOT_COLD_TEMPERATURES, List.of(), MIN_CLEARED);
		assertEquals("spots outside are left: no Wilderness teleport", HotColdPlanner.Kind.DIG, plan.kind);
		assertEquals(List.of(outside.getWorldPoint()), HotColdPlanner.outsideWildernessFirst(
			mixed.stream().map(HotColdLocation::getWorldPoint).collect(Collectors.toList())));

		List<HotColdLocation> wild = List.of(HotColdLocation.WILDERNESS_20, HotColdLocation.WILDERNESS_27);
		plan = HotColdPlanner.plan(wild, lumbridge, lumbridge, List.of(), wildOnly,
			HotColdTemperature.MASTER_HOT_COLD_TEMPERATURES, List.of(), MIN_CLEARED);
		assertEquals("every spot left is in the Wilderness", HotColdPlanner.Kind.TELEPORT, plan.kind);
		assertEquals(2, HotColdPlanner.outsideWildernessFirst(
			wild.stream().map(HotColdLocation::getWorldPoint).collect(Collectors.toList())).size());
	}

	@Test
	public void oneSpotLeftIsDug()
	{
		HotColdPlanner.Plan plan = HotColdPlanner.plan(List.of(HotColdLocation.values()[0]), JORRAL, JORRAL,
			List.of(JORRAL), LANDINGS, HotColdTemperature.MASTER_HOT_COLD_TEMPERATURES, List.of(), MIN_CLEARED);
		assertEquals(HotColdPlanner.Kind.DIG, plan.kind);
		assertEquals(1, plan.remaining);
	}

	private static List<Result> play(boolean beginner, WorldPoint start, List<HotColdPlanner.Place> landings)
	{
		Set<HotColdTemperature> temperatures = beginner ? HotColdTemperature.BEGINNER_HOT_COLD_TEMPERATURES
			: HotColdTemperature.MASTER_HOT_COLD_TEMPERATURES;
		List<HotColdLocation> all = Arrays.stream(HotColdLocation.values())
			.filter(l -> l.isBeginnerClue() == beginner).collect(Collectors.toList());
		List<Result> results = new ArrayList<>();
		for (HotColdLocation answer : all)
		{
			results.add(playOne(answer, all, start, landings, temperatures));
		}
		return results;
	}

	static Result playOne(HotColdLocation answer, List<HotColdLocation> all, WorldPoint start,
		List<HotColdPlanner.Place> landings, Set<HotColdTemperature> temperatures)
	{
		HotColdSolver solver = new HotColdSolver(new HashSet<>(all));
		List<HotColdLocation> remaining = new ArrayList<>(all);
		WorldPoint player = start;
		WorldPoint last = null;
		Set<WorldPoint> dugAt = new HashSet<>();
		List<HotColdPlanner.Reading> readings = new ArrayList<>();
		Result result = new Result();
		while (result.readings < 60)
		{
			HotColdPlanner.Plan plan = HotColdPlanner.plan(remaining, last, player, stepTiles(player), landings,
				temperatures, readings, MIN_CLEARED);
			if (remaining.size() == 1)
			{
				result.solved = true;
				break;
			}
			boolean wildernessOk = HotColdPlanner.allInWilderness(remaining) || HotColdPlanner.inWilderness(player);
			if (plan.feelAt != null && !wildernessOk)
			{
				assertTrue("into the Wilderness with spots elsewhere left", !HotColdPlanner.inWilderness(plan.feelAt));
			}
			if (plan.kind == HotColdPlanner.Kind.STEP)
			{
				result.steps++;
				result.ticks += player.distanceTo2D(plan.feelAt) + HotColdPlanner.READING_TICKS;
				player = plan.feelAt;
			}
			else if (plan.kind == HotColdPlanner.Kind.TELEPORT)
			{
				result.teleports++;
				result.ticks += landings.stream().filter(p -> p.point.equals(plan.feelAt) && p.how.equals(plan.how))
					.mapToInt(p -> p.ticks).findFirst().orElse(0) + HotColdPlanner.READING_TICKS;
				player = plan.feelAt;
			}
			else
			{
				// Walk to the nearest spot left not yet tried and feel the device there, one in the Wilderness only
				// when every spot left is there
				WorldPoint from = player;
				List<WorldPoint> allowed = HotColdPlanner.outsideWildernessFirst(remaining.stream()
					.map(HotColdLocation::getWorldPoint).collect(Collectors.toList()));
				HotColdLocation nearest = remaining.stream()
					.filter(l -> allowed.contains(l.getWorldPoint()) || dugAt.containsAll(allowed))
					.filter(l -> !dugAt.contains(l.getWorldPoint()))
					.min(Comparator.comparingInt(l -> l.getWorldPoint().distanceTo2D(from))).orElse(null);
				if (nearest == null)
				{
					break;
				}
				result.digs++;
				result.ticks += player.distanceTo2D(nearest.getWorldPoint()) + HotColdPlanner.READING_TICKS;
				player = nearest.getWorldPoint();
				dugAt.add(player);
				if (nearest == answer)
				{
					// Digging on the answer finds the casket
					result.solved = true;
					remaining.retainAll(List.of(answer));
					break;
				}
			}
			HotColdTemperature temperature = HotColdPlanner.temperatureAt(temperatures,
				player.distanceTo2D(answer.getWorldPoint()));
			HotColdTemperatureChange change = HotColdPlanner.change(answer.getWorldPoint(), player, last);
			result.readings++;
			readings.add(new HotColdPlanner.Reading(player, temperature));
			remaining = HotColdPlanner.keep(remaining, player, last, temperature, change);
			solver.signal(player, temperature, change);
			assertEquals("the planner keeps what RuneLite's solver keeps", new HashSet<>(solver.getPossibleLocations()),
				new HashSet<>(remaining));
			assertTrue(answer + " was ruled out", remaining.contains(answer));
			last = player;
		}
		result.left = remaining.size();
		return result;
	}

	/** The player's tile and the 8 around it (all walkable in this simulation). */
	static List<WorldPoint> stepTiles(WorldPoint player)
	{
		List<WorldPoint> tiles = new ArrayList<>();
		tiles.add(player);
		for (int dx = -1; dx <= 1; dx++)
		{
			for (int dy = -1; dy <= 1; dy++)
			{
				if (dx != 0 || dy != 0)
				{
					tiles.add(player.dx(dx).dy(dy));
				}
			}
		}
		return tiles;
	}

	private static void report(String name, List<Result> results)
	{
		int unsolved = 0;
		int maxReadings = 0;
		double readings = 0;
		double steps = 0;
		double teleports = 0;
		double digs = 0;
		double ticks = 0;
		for (Result r : results)
		{
			ticks += r.ticks;
			unsolved += r.solved ? 0 : 1;
			maxReadings = Math.max(maxReadings, r.readings);
			readings += r.readings;
			steps += r.steps;
			teleports += r.teleports;
			digs += r.digs;
		}
		int n = results.size();
		System.out.printf("HOTCOLD %s: %d spots, unsolved %d, readings avg %.1f max %d, per clue: steps %.1f,"
				+ " teleports %.1f, spots walked to %.1f, ticks %.0f%n", name, n, unsolved, readings / n, maxReadings,
			steps / n, teleports / n, digs / n, ticks / n);
		assertEquals(name + ": every clue solved", 0, unsolved);
	}

	private static List<HotColdPlanner.Place> places(Object... values)
	{
		List<HotColdPlanner.Place> places = new ArrayList<>();
		for (int i = 0; i < values.length; i += 3)
		{
			// Spells and jewellery about 5 ticks; fairy rings a walk to one first; minigame teleports their 24 ticks
			String name = (String) values[i];
			int ticks = name.contains("Minigame") ? 24 : name.startsWith("Fairy ring") ? 40 : 5;
			places.add(new HotColdPlanner.Place(new WorldPoint((int) values[i + 1], (int) values[i + 2], 0), ticks, name));
		}
		return places;
	}
}
