package com.shortestclue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.HotColdClue;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdArea;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdLocation;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdSolver;
import net.runelite.client.plugins.cluescrolls.clues.hotcold.HotColdTemperature;

/**
 * Hot/cold clues: where to feel the strange device next ({@link HotColdPlanner}). It keeps the readings of the clue
 * RuneLite's solver is narrowing down, and after each reading asks Shortest Path, without showing anything, for the
 * route to each area's remaining spots: a route's teleports land where the player can get quickly, and those landing
 * tiles are the places tried for the next reading.
 */
@Singleton
class HotColdHelper
{
	static final Set<Integer> DEVICES = Set.of(ItemID.MASTER_DEVICE, ItemID.BEGINNER_DEVICE);
	private static final String QUERY_PREFIX = "shortestclue-hotcold-";
	/** A transport moving the player at least this far counts as a teleport whose landing tile can be used. */
	private static final int TELEPORT_DISTANCE = 30;
	/** Shortest Path cancels queries when it shows a new path; each is asked again this many times. */
	private static final int QUERY_RETRIES = 3;
	/** Queries with no answer by then (no Shortest Path, say) are given up, so the path isn't held up. */
	private static final int QUERY_TICKS = 20;
	/** Hot/cold spots are all on the main map, below this y; caves, houses and instances are above it. */
	private static final int MAIN_MAP_TOP = 4200;
	/** A Feel tile further than this from the player is worked out again; nearer, it stays until the reading. */
	private static final int KEEP_STEP_DISTANCE = 2;

	private final Client client;
	private final ShortestClueConfig config;

	/** Posts a query: its id and its targets. */
	private BiConsumer<String, Set<WorldPoint>> postQuery;

	/** The solver the readings and landings belong to; a new one (the clue read again) starts over. */
	private HotColdSolver solver;
	private HotColdClue clue;
	private final List<HotColdPlanner.Reading> readings = new ArrayList<>();
	/** What the landings were asked for: the spots left and the last reading's tile. */
	private int askedCount = -1;
	private WorldPoint askedLast;
	private final Map<WorldPoint, HotColdPlanner.Place> landings = new LinkedHashMap<>();
	/** Queries waiting for an answer, by id: their targets. */
	private final Map<String, Set<WorldPoint>> pending = new HashMap<>();
	private final Map<String, Integer> tries = new HashMap<>();
	private int queryCount;
	private int askedTick;

	private volatile HotColdPlanner.Plan plan;
	/** The step tile chosen since the last reading, kept while the player walks onto it. */
	private HotColdPlanner.Plan step;
	/** The best teleport (or null) and what it was worked out for. */
	private List<Object> teleportKey;
	private HotColdPlanner.Plan teleportPlan;

	@Inject
	HotColdHelper(Client client, ShortestClueConfig config)
	{
		this.client = client;
		this.config = config;
	}

	void setQuerySender(BiConsumer<String, Set<WorldPoint>> postQuery)
	{
		this.postQuery = postQuery;
	}

	/**
	 * Works out what to do next for this clue, once a tick on the client thread. Null clears it.
	 *
	 * @param carriesDevice whether the player has the strange device
	 */
	void update(@Nullable ClueScroll clue, boolean carriesDevice)
	{
		if (!(clue instanceof HotColdClue) || client.getLocalPlayer() == null)
		{
			reset();
			return;
		}
		HotColdClue hotCold = (HotColdClue) clue;
		HotColdSolver current = hotCold.getHotColdSolver();
		if (current != this.solver)
		{
			reset();
			this.solver = current;
		}
		this.clue = hotCold;
		Set<HotColdLocation> remaining = current.getPossibleLocations();
		WorldPoint last = current.getLastWorldPoint();
		if (!carriesDevice && last == null)
		{
			// The device comes first, from Reldo or Jorral
			this.plan = null;
			return;
		}

		if (remaining.size() != this.askedCount || !Objects.equals(last, this.askedLast))
		{
			this.askedCount = remaining.size();
			this.askedLast = last;
			this.step = null;
			askForLandings(remaining);
		}
		if (!this.pending.isEmpty() && client.getTickCount() - this.askedTick > QUERY_TICKS)
		{
			this.pending.clear();
		}

		WorldPoint player = client.getLocalPlayer().getWorldLocation();
		if (this.step != null && this.step.feelAt.distanceTo2D(player) <= KEEP_STEP_DISTANCE
			&& this.step.feelAt.getPlane() == player.getPlane())
		{
			// Walking onto the Feel tile doesn't move it: from the next tile another may score a little better
			this.plan = this.step;
			return;
		}
		List<HotColdPlanner.Reading> readingsNow = List.copyOf(this.readings);
		Set<HotColdTemperature> temperatures = temperatures(hotCold);
		double minCleared = config.feelMinCleared() / 100.0;
		// The teleport doesn't depend on where the player stands: worked out again only when the readings, the landings
		// or the setting change
		List<Object> key = Arrays.asList(remaining.size(), last, List.copyOf(this.landings.values()), readingsNow.size(),
			minCleared);
		Supplier<HotColdPlanner.Plan> teleport = () ->
		{
			if (!key.equals(this.teleportKey))
			{
				this.teleportPlan = HotColdPlanner.bestTeleport(remaining,
					HotColdPlanner.weights(remaining, readingsNow, temperatures), last, this.landings.values(),
					temperatures, minCleared);
				this.teleportKey = key;
			}
			return this.teleportPlan;
		};
		HotColdPlanner.Plan next = HotColdPlanner.plan(remaining, last, player, stepTiles(player),
			this.landings.values(), temperatures, readingsNow, minCleared, teleport);
		this.step = next.kind == HotColdPlanner.Kind.STEP ? next : null;
		this.plan = next;
	}

	/** Whether the tile is on the main map, where the hot/cold spots are; not in a cave, a house or an instance. */
	static boolean onMainMap(WorldPoint tile)
	{
		return tile.getY() < MAIN_MAP_TOP;
	}

	/** What to do next, or null when it isn't a hot/cold clue or the device is still to get. */
	@Nullable
	HotColdPlanner.Plan plan()
	{
		return this.plan;
	}

	/** Where to feel the device, for the overlay; null when nowhere. */
	@Nullable
	WorldPoint feelTile()
	{
		HotColdPlanner.Plan current = this.plan;
		return current == null ? null : current.feelAt;
	}

	/** Whether the path is going to a place to feel the device (no spade needed yet). */
	boolean feeling()
	{
		return feelTile() != null;
	}

	/** Whether Shortest Path's answers are awaited: a new path now would cancel them. */
	boolean waiting()
	{
		return !this.pending.isEmpty();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.GAMEMESSAGE && event.getType() != ChatMessageType.SPAM)
		{
			return;
		}
		if (this.clue != null && client.getLocalPlayer() != null)
		{
			recordReading(this.clue, event.getMessage(), client.getLocalPlayer().getWorldLocation());
		}
	}

	/** Notes a device message for this clue, felt at this tile, the way RuneLite's clue plugin reads it. */
	void recordReading(HotColdClue clue, String message, WorldPoint at)
	{
		HotColdTemperature temperature = HotColdTemperature.getFromTemperatureSet(temperatures(clue), message);
		if (temperature != null)
		{
			this.readings.add(new HotColdPlanner.Reading(WorldPoint.getMirrorPoint(at, true), temperature));
		}
	}

	/**
	 * Shortest Path's answer to one of the landing queries; false when the answer isn't for one of them.
	 */
	boolean onResult(Map<String, Object> data)
	{
		Object id = data.get("id");
		if (!(id instanceof String) || !((String) id).startsWith(QUERY_PREFIX))
		{
			return false;
		}
		Set<WorldPoint> targets = this.pending.remove(id);
		if (targets == null)
		{
			// An answer for spots since narrowed down
			return true;
		}
		int tried = this.tries.getOrDefault(id, 1);
		if ("CANCELLED".equals(data.get("reason")) && tried <= QUERY_RETRIES)
		{
			ask(targets, tried + 1);
			return true;
		}
		addLandings(data.get("path"), data.get("transports"), data.get("cost"));
		return true;
	}

	/**
	 * The landing tiles of the teleports on this route, with the ticks to get there: every transport on it that moves
	 * the player far and lands on the main map. The ticks come from the route's cost, which counts each teleport's
	 * time (a minigame teleport's 24 ticks, say), less one tick per step after the landing.
	 */
	void addLandings(Object path, Object transports, Object cost)
	{
		if (!(transports instanceof Collection))
		{
			return;
		}
		List<?> points = path instanceof List ? (List<?>) path : List.of();
		for (Object transport : (Collection<?>) transports)
		{
			if (!(transport instanceof Map))
			{
				continue;
			}
			Map<?, ?> edge = (Map<?, ?>) transport;
			Object origin = edge.get("origin");
			Object destination = edge.get("destination");
			if (!(origin instanceof WorldPoint) || !(destination instanceof WorldPoint)
				|| ((WorldPoint) origin).distanceTo2D((WorldPoint) destination) < TELEPORT_DISTANCE)
			{
				continue;
			}
			WorldPoint landing = (WorldPoint) destination;
			if (!onMainMap(landing))
			{
				continue;
			}
			int index = points.indexOf(landing);
			int ticks = index < 0 ? points.size() : index;
			if (index >= 0 && cost instanceof Number && ((Number) cost).intValue() >= 0)
			{
				ticks = Math.max(ticks, ((Number) cost).intValue() - (points.size() - 1 - index));
			}
			Object how = edge.get("displayInfo");
			HotColdPlanner.Place known = this.landings.get(landing);
			if (known == null || ticks < known.ticks)
			{
				this.landings.put(landing, new HotColdPlanner.Place(landing, ticks, how == null ? "teleport" : how.toString()));
			}
		}
	}

	/** One query per area of the remaining spots: the route to the nearest of them. */
	private void askForLandings(Collection<HotColdLocation> remaining)
	{
		this.landings.clear();
		this.pending.clear();
		this.tries.clear();
		if (remaining.size() <= 1 || this.postQuery == null)
		{
			return;
		}
		Map<HotColdArea, Set<WorldPoint>> byArea = new EnumMap<>(HotColdArea.class);
		boolean wildernessOk = HotColdPlanner.allInWilderness(remaining);
		for (HotColdLocation spot : remaining)
		{
			if (!wildernessOk && HotColdPlanner.inWilderness(spot.getWorldPoint()))
			{
				// Not worth a route into the Wilderness while spots elsewhere are left
				continue;
			}
			byArea.computeIfAbsent(spot.getHotColdArea(), area -> new java.util.HashSet<>()).add(spot.getWorldPoint());
		}
		this.askedTick = client.getTickCount();
		byArea.values().forEach(targets -> ask(targets, 1));
	}

	private void ask(Set<WorldPoint> targets, int tried)
	{
		String id = QUERY_PREFIX + (++this.queryCount);
		this.pending.put(id, targets);
		this.tries.put(id, tried);
		this.postQuery.accept(id, targets);
	}

	/** The player's tile and the walkable tiles around it. */
	private List<WorldPoint> stepTiles(WorldPoint player)
	{
		List<WorldPoint> tiles = new ArrayList<>();
		WorldView view = client.getTopLevelWorldView();
		if (!onMainMap(player) || view == null || view.isInstance())
		{
			// No reading here tells anything about spots on the main map
			return tiles;
		}
		tiles.add(player);
		CollisionData[] maps = view == null ? null : view.getCollisionMaps();
		for (int dx = -1; dx <= 1; dx++)
		{
			for (int dy = -1; dy <= 1; dy++)
			{
				if (dx == 0 && dy == 0)
				{
					continue;
				}
				WorldPoint tile = player.dx(dx).dy(dy);
				LocalPoint local = view == null ? null : LocalPoint.fromWorld(view, tile);
				if (maps == null || local == null)
				{
					continue;
				}
				int flags = maps[view.getPlane()].getFlags()[local.getSceneX()][local.getSceneY()];
				if ((flags & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0)
				{
					tiles.add(tile);
				}
			}
		}
		return tiles;
	}

	static Set<HotColdTemperature> temperatures(HotColdClue clue)
	{
		return clue.isBeginner() ? HotColdTemperature.BEGINNER_HOT_COLD_TEMPERATURES
			: HotColdTemperature.MASTER_HOT_COLD_TEMPERATURES;
	}

	private void reset()
	{
		this.solver = null;
		this.clue = null;
		this.plan = null;
		this.readings.clear();
		this.landings.clear();
		this.pending.clear();
		this.tries.clear();
		this.askedCount = -1;
		this.askedLast = null;
		this.step = null;
		this.teleportKey = null;
		this.teleportPlan = null;
	}

}
