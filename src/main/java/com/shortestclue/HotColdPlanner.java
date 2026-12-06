package com.shortestclue;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdLocation;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdTemperature;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdTemperatureChange;

/**
 * Where to feel a hot/cold clue's strange device next. For each place the player could feel it, every dig spot still
 * possible is taken in turn as the answer: it gives a reading there (a temperature, and warmer, colder or the same as
 * the last reading), and RuneLite's solver would then keep the spots that fit that reading. The place where the
 * fewest spots are expected to be left clears the most. The rules are RuneLite's own (see {@code HotColdSolver}):
 * a temperature means the spot's centre is that many tiles away (chess-board distance), give or take the spot's dig
 * radius, and warmer or colder compares the spot's distance from here and from the last reading.
 */
public final class HotColdPlanner
{
	private HotColdPlanner()
	{
	}

	/** What to do next. */
	public enum Kind
	{
		/** Feel the device on a tile here or one step away. */
		STEP,
		/** Go to a teleport's landing tile and feel the device there. */
		TELEPORT,
		/** No reading clears enough: go to the nearest spot still possible (with a spade). */
		DIG
	}

	/** A place the player can feel the device: a tile, the ticks to get there, and how (a teleport's name). */
	public static final class Place
	{
		final WorldPoint point;
		final int ticks;
		final String how;

		public Place(WorldPoint point, int ticks, String how)
		{
			this.point = point;
			this.ticks = ticks;
			this.how = how;
		}

		@Override
		public boolean equals(Object o)
		{
			return o instanceof Place && ((Place) o).point.equals(point) && ((Place) o).ticks == ticks
				&& Objects.equals(((Place) o).how, how);
		}

		@Override
		public int hashCode()
		{
			return Objects.hash(point, ticks, how);
		}

		@Override
		public String toString()
		{
			return how + " " + point.getX() + "," + point.getY() + "," + point.getPlane() + " (" + ticks + " ticks)";
		}
	}

	/** A reading of the device: where it was felt and the temperature it gave. */
	public static final class Reading
	{
		final WorldPoint at;
		final HotColdTemperature temperature;

		public Reading(WorldPoint at, HotColdTemperature temperature)
		{
			this.at = at;
			this.temperature = temperature;
		}

		@Override
		public String toString()
		{
			return temperature + " at " + at.getX() + "," + at.getY();
		}
	}

	/** The next thing to do: feel the device at a tile (STEP or TELEPORT), or dig (DIG). */
	public static final class Plan
	{
		public final Kind kind;
		/** Where to feel the device, null for DIG. */
		@Nullable
		public final WorldPoint feelAt;
		/** The share of the remaining spots a reading there is expected to clear, 0 for DIG. */
		public final double cleared;
		/** How many spots are still possible. */
		public final int remaining;
		/** For TELEPORT, the teleport's name as Shortest Path gives it; else null. */
		@Nullable
		public final String how;

		Plan(Kind kind, @Nullable WorldPoint feelAt, double cleared, int remaining, @Nullable String how)
		{
			this.kind = kind;
			this.feelAt = feelAt;
			this.cleared = cleared;
			this.remaining = remaining;
			this.how = how;
		}

		@Override
		public String toString()
		{
			String at = feelAt == null ? "" : " at " + feelAt.getX() + "," + feelAt.getY() + "," + feelAt.getPlane();
			String share = kind == Kind.DIG ? "" : String.format(" clears %.0f%%", cleared * 100);
			return kind + at + (how == null ? "" : " (" + how + ")") + share + ", " + remaining + " spots left";
		}
	}

	/**
	 * What to do next.
	 *
	 * @param remaining   the dig spots still possible
	 * @param last        where the device was last felt, or null before the first reading
	 * @param player      where the player stands
	 * @param stepTiles   the tiles the player can feel on without travelling: their own tile and the walkable tiles one
	 *                    step away
	 * @param landings    teleport landing tiles the player can get to, with their ticks
	 * @param readings    the readings so far, to tell which spots fit them best (see {@link #weights})
	 * @param minCleared  the share of the remaining spots a reading must clear to be worth it (0.1 for 10%)
	 */
	public static Plan plan(Collection<HotColdLocation> remaining, @Nullable WorldPoint last, WorldPoint player,
		Collection<WorldPoint> stepTiles, Collection<Place> landings, Set<HotColdTemperature> temperatures,
		List<Reading> readings, double minCleared)
	{
		return plan(remaining, last, player, stepTiles, landings, temperatures, readings, minCleared, null);
	}

	/**
	 * As above, the teleport (or null) coming from teleport when given: the teleport doesn't depend on where the
	 * player stands, so the caller can work it out once for the readings so far.
	 */
	public static Plan plan(Collection<HotColdLocation> remaining, @Nullable WorldPoint last, WorldPoint player,
		Collection<WorldPoint> stepTiles, Collection<Place> landings, Set<HotColdTemperature> temperatures,
		List<Reading> readings, double minCleared, @Nullable Supplier<Plan> teleport)
	{
		Map<HotColdLocation, Integer> weights = weights(remaining, readings, temperatures);
		int count = remaining.size();
		if (count <= 1)
		{
			return new Plan(Kind.DIG, null, 0, count, null);
		}

		// Into the Wilderness only when every spot left is there
		boolean wildernessOk = allInWilderness(remaining);
		boolean keepOut = !wildernessOk && !inWilderness(player);

		// Here or a step away first: it costs nothing
		WorldPoint bestStep = null;
		double bestStepCleared = -1;
		for (WorldPoint tile : stepTiles)
		{
			if (tile.equals(last))
			{
				// Felt here last time: the same reading again
				continue;
			}
			if (keepOut && inWilderness(tile))
			{
				continue;
			}
			double cleared = cleared(remaining, weights, last, tile, temperatures);
			// Ties go to the player's own tile, then to the first listed
			boolean better = cleared > bestStepCleared + 1e-9
				|| (Math.abs(cleared - bestStepCleared) <= 1e-9 && tile.equals(player));
			if (better)
			{
				bestStep = tile;
				bestStepCleared = cleared;
			}
		}
		// Where the player stands, unless a step clears clearly more: landing from a teleport, the tile felt on is the
		// tile landed on
		if (!player.equals(last) && stepTiles.contains(player))
		{
			double here = cleared(remaining, weights, last, player, temperatures);
			if (here >= minCleared && here >= bestStepCleared - STAY_MARGIN)
			{
				return new Plan(Kind.STEP, player, here, count, null);
			}
		}
		if (bestStep != null && bestStepCleared >= minCleared)
		{
			return new Plan(Kind.STEP, bestStep, bestStepCleared, count, null);
		}

		// Then a teleport clearing enough
		Plan best = teleport != null ? teleport.get()
			: bestTeleport(remaining, weights, last, landings, temperatures, minCleared);
		if (best != null)
		{
			return best;
		}

		return new Plan(Kind.DIG, null, 0, count, null);
	}

	/**
	 * The teleport whose reading on landing clears enough and which, with the readings a step at a time after it,
	 * rules out the most spots for the time it all takes, so a slow teleport (a minigame teleport's long animation) has
	 * to clear a lot more than a quick one; null when none clears enough.
	 */
	@Nullable
	public static Plan bestTeleport(Collection<HotColdLocation> remaining, Map<HotColdLocation, Integer> weights,
		@Nullable WorldPoint last, Collection<Place> landings, Set<HotColdTemperature> temperatures, double minCleared)
	{
		boolean wildernessOk = allInWilderness(remaining);
		int count = remaining.size();
		Place bestPlace = null;
		double bestPlaceCleared = 0;
		double bestRate = -1;
		Map<WorldPoint, double[]> scored = new HashMap<>();
		for (Place place : landings)
		{
			if (!wildernessOk && inWilderness(place.point))
			{
				continue;
			}
			// {cleared on landing, halvings expected with the steps after, steps expected}
			double[] score = scored.computeIfAbsent(place.point, p ->
			{
				double first = cleared(remaining, weights, last, p, temperatures);
				if (first < minCleared)
				{
					return new double[]{first, 0, 0};
				}
				double[] after = expectFrom(remaining, weights, last, p, temperatures, minCleared, FOLLOW_UPS);
				return new double[]{first, log2(count) - after[0], after[1]};
			});
			if (score[0] < minCleared)
			{
				continue;
			}
			double rate = rate(score[1], place.ticks + score[2] * (STEP_TICKS + READING_TICKS));
			if (rate > bestRate)
			{
				bestPlace = place;
				bestPlaceCleared = score[0];
				bestRate = rate;
			}
		}
		return bestPlace == null ? null : new Plan(Kind.TELEPORT, bestPlace.point, bestPlaceCleared, count, bestPlace.how);
	}

	/** How many readings a step at a time after the one on landing a teleport is scored with. */
	static final int FOLLOW_UPS = 1;

	/** The walk to a tile a step away. */
	static final int STEP_TICKS = 1;

	/**
	 * Feeling the device here (the last reading at last), then a step at a time while a step clears enough, up to
	 * steps more readings, as the plan would: the spots expected left after them, as a power of 2 (so each halving
	 * counts the same, however few spots are left), and the steps expected taken.
	 */
	private static double[] expectFrom(Collection<HotColdLocation> spots, Map<HotColdLocation, Integer> weights,
		@Nullable WorldPoint last, WorldPoint at, Set<HotColdTemperature> temperatures, double minCleared, int steps)
	{
		// The answers giving each reading here
		Map<List<Object>, Integer> answers = new HashMap<>();
		for (HotColdLocation answer : spots)
		{
			int w = weights.getOrDefault(answer, 1);
			if (w == 0)
			{
				continue;
			}
			List<Object> reading = new ArrayList<>(2);
			reading.add(temperatureAt(temperatures, at.distanceTo2D(answer.getWorldPoint())));
			reading.add(change(answer.getWorldPoint(), at, last));
			answers.merge(reading, w, Integer::sum);
		}
		double left = 0;
		double taken = 0;
		double weight = 0;
		for (Map.Entry<List<Object>, Integer> entry : answers.entrySet())
		{
			HotColdTemperature temperature = (HotColdTemperature) entry.getKey().get(0);
			HotColdTemperatureChange change = (HotColdTemperatureChange) entry.getKey().get(1);
			int w = entry.getValue();
			weight += w;
			List<HotColdLocation> kept = keep(spots, at, last, temperature, change);
			if (steps == 0 || kept.size() <= 1)
			{
				left += w * log2(kept.size());
				continue;
			}
			// The spots whose centre fits this reading too
			Map<HotColdLocation, Integer> keptWeights = new HashMap<>();
			boolean any = false;
			for (HotColdLocation spot : kept)
			{
				boolean fits = weights.getOrDefault(spot, 1) > 0
					&& temperatureAt(temperatures, at.distanceTo2D(spot.getWorldPoint())) == temperature;
				keptWeights.put(spot, fits ? 1 : 0);
				any |= fits;
			}
			if (!any)
			{
				kept.forEach(spot -> keptWeights.put(spot, 1));
			}
			// The best tile a step away, kept out of the Wilderness unless every spot left is there
			boolean keepOut = !inWilderness(at) && !allInWilderness(kept);
			WorldPoint next = null;
			double nextCleared = -1;
			for (int dx = -1; dx <= 1; dx++)
			{
				for (int dy = -1; dy <= 1; dy++)
				{
					WorldPoint tile = at.dx(dx).dy(dy);
					if ((dx == 0 && dy == 0) || (keepOut && inWilderness(tile)))
					{
						continue;
					}
					double cleared = cleared(kept, keptWeights, at, tile, temperatures);
					if (cleared > nextCleared)
					{
						next = tile;
						nextCleared = cleared;
					}
				}
			}
			if (next == null || nextCleared < minCleared)
			{
				left += w * log2(kept.size());
				continue;
			}
			double[] after = expectFrom(kept, keptWeights, at, next, temperatures, minCleared, steps - 1);
			left += w * after[0];
			taken += w * (1 + after[1]);
		}
		return weight == 0 ? new double[]{log2(spots.size()), 0} : new double[]{left / weight, taken / weight};
	}

	private static double log2(int count)
	{
		return Math.log(Math.max(1, count)) / Math.log(2);
	}

	/** The Wilderness above ground, where all its hot/cold spots are: the same box as Shortest Path's. */
	private static final int WILDERNESS_WEST = 2944;
	private static final int WILDERNESS_SOUTH = 3525;
	private static final int WILDERNESS_SIZE = 448;

	/** Whether the tile is in the Wilderness (above ground). */
	public static boolean inWilderness(WorldPoint tile)
	{
		return tile.getX() >= WILDERNESS_WEST && tile.getX() < WILDERNESS_WEST + WILDERNESS_SIZE
			&& tile.getY() >= WILDERNESS_SOUTH && tile.getY() < WILDERNESS_SOUTH + WILDERNESS_SIZE;
	}

	/** Whether every one of the spots is in the Wilderness: only then is going there worth it. */
	public static boolean allInWilderness(Collection<HotColdLocation> spots)
	{
		return spots.stream().allMatch(spot -> inWilderness(spot.getWorldPoint()));
	}

	/** The tiles outside the Wilderness, or all of them when every one is in it. */
	public static List<WorldPoint> outsideWildernessFirst(Collection<WorldPoint> tiles)
	{
		List<WorldPoint> outside = new ArrayList<>();
		for (WorldPoint tile : tiles)
		{
			if (tile != null && !inWilderness(tile))
			{
				outside.add(tile);
			}
		}
		return outside.isEmpty() ? new ArrayList<>(tiles) : outside;
	}

	/**
	 * The ticks a reading takes besides getting there (feeling the device, a look at the result), so a teleport twice
	 * as slow as another needn't clear twice as much.
	 */
	static final int READING_TICKS = 10;

	/**
	 * How much more of the spots a tile a step away must clear than the player's own tile to be worth the step:
	 * 10 percentage points.
	 */
	static final double STAY_MARGIN = 0.10;

	/**
	 * How much the time counts against the spots ruled out: a teleport taking twice as long (with its reading and any
	 * steps after) has to rule out 1.4 times (2 to this power) as many to score the same. Tried in the simulation
	 * against 1x (time ignored) to 16x: about 3-4% quicker clues than 2x, with a few more slow teleports, and fewer
	 * long teleports than lower values.
	 */
	static final double TIME_WEIGHT = 0.5;

	/**
	 * How fast a teleport rules spots out: what it clears against the ticks it, its reading and any steps after take,
	 * weighed by {@link #TIME_WEIGHT}.
	 */
	static double rate(double cleared, double ticks)
	{
		return cleared / Math.pow(Math.max(0, ticks) + READING_TICKS, TIME_WEIGHT);
	}

	/**
	 * How likely each remaining spot is to be the answer, as a weight: 1 when its centre fits every reading so far,
	 * else 0. RuneLite's solver also keeps a spot when only the edge of its dig area fits a reading (the spots'
	 * centres may be a little off); scoring such a spot like the others made the plan step on and on, waiting for a
	 * reading that told it apart. When no spot's centre fits, every spot weighs 1.
	 */
	public static Map<HotColdLocation, Integer> weights(Collection<HotColdLocation> remaining, List<Reading> readings,
		Set<HotColdTemperature> temperatures)
	{
		Map<HotColdLocation, Integer> weights = new HashMap<>();
		boolean any = false;
		for (HotColdLocation spot : remaining)
		{
			boolean fits = true;
			for (Reading reading : readings)
			{
				if (temperatureAt(temperatures, reading.at.distanceTo2D(spot.getWorldPoint())) != reading.temperature)
				{
					fits = false;
					break;
				}
			}
			weights.put(spot, fits ? 1 : 0);
			any |= fits;
		}
		if (!any)
		{
			remaining.forEach(spot -> weights.put(spot, 1));
		}
		return weights;
	}

	/**
	 * The share of the remaining spots a reading at this tile is expected to clear, each spot as likely to be the
	 * answer as its weight says.
	 */
	public static double cleared(Collection<HotColdLocation> remaining, Map<HotColdLocation, Integer> weights,
		@Nullable WorldPoint last, WorldPoint at, Set<HotColdTemperature> temperatures)
	{
		int count = remaining.size();
		Map<List<Object>, Integer> left = new HashMap<>();
		double total = 0;
		double weight = 0;
		for (HotColdLocation answer : remaining)
		{
			int w = weights.getOrDefault(answer, 1);
			if (w == 0)
			{
				continue;
			}
			HotColdTemperature temperature = temperatureAt(temperatures, at.distanceTo2D(answer.getWorldPoint()));
			HotColdTemperatureChange change = change(answer.getWorldPoint(), at, last);
			List<Object> reading = new ArrayList<>(2);
			reading.add(temperature);
			reading.add(change);
			total += w * (double) left.computeIfAbsent(reading, r -> keep(remaining, at, last, temperature, change).size());
			weight += w;
		}
		return weight == 0 ? 0 : 1 - total / weight / count;
	}

	/** The temperature the device reads this many tiles from the spot, or null when out of every range. */
	@Nullable
	public static HotColdTemperature temperatureAt(Set<HotColdTemperature> temperatures, int distance)
	{
		for (HotColdTemperature temperature : temperatures)
		{
			if (distance >= temperature.getMinDistance() && distance <= temperature.getMaxDistance())
			{
				return temperature;
			}
		}
		return null;
	}

	/** Warmer, colder or the same, for a spot here, felt at a tile after the last one; null for the first reading. */
	@Nullable
	public static HotColdTemperatureChange change(WorldPoint spot, WorldPoint at, @Nullable WorldPoint last)
	{
		if (last == null)
		{
			return null;
		}
		int now = spot.distanceTo2D(at);
		int before = spot.distanceTo2D(last);
		return now < before ? HotColdTemperatureChange.WARMER
			: now > before ? HotColdTemperatureChange.COLDER : HotColdTemperatureChange.SAME;
	}

	/**
	 * The spots RuneLite's solver keeps after this reading at this tile, the last reading having been at last.
	 */
	public static List<HotColdLocation> keep(Collection<HotColdLocation> spots, WorldPoint at, @Nullable WorldPoint last,
		@Nullable HotColdTemperature temperature, @Nullable HotColdTemperatureChange change)
	{
		List<HotColdLocation> kept = new ArrayList<>();
		if (temperature == null)
		{
			return kept;
		}
		Rectangle max = square(at, temperature.getMaxDistance());
		Rectangle min = square(at, temperature.getMinDistance());
		for (HotColdLocation spot : spots)
		{
			Rectangle rect = spot.getRect();
			if (min.contains(rect) || !max.intersects(rect))
			{
				continue;
			}
			if (last != null && change != null)
			{
				int now = spot.getWorldPoint().distanceTo2D(at);
				int before = spot.getWorldPoint().distanceTo2D(last);
				if (change == HotColdTemperatureChange.COLDER ? now <= before
					: change == HotColdTemperatureChange.WARMER ? now >= before : now != before)
				{
					continue;
				}
			}
			kept.add(spot);
		}
		return kept;
	}

	/** The message the device gives for this reading, as RuneLite's clue plugin reads it. */
	public static String message(HotColdTemperature temperature, @Nullable HotColdTemperatureChange change)
	{
		String start = "The device is " + temperature.getText();
		if (change == null)
		{
			return start + ".";
		}
		// The words HotColdTemperatureChange.of looks for
		String words = change == HotColdTemperatureChange.WARMER ? "and warmer than"
			: change == HotColdTemperatureChange.COLDER ? "but colder than" : "and the same temperature as";
		return start + ", " + words + " last time.";
	}

	private static Rectangle square(WorldPoint centre, int radius)
	{
		return new Rectangle(centre.getX() - radius, centre.getY() - radius, 2 * radius + 1, 2 * radius + 1);
	}
}
