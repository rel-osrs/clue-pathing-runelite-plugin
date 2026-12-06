package com.shortestclue;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

import com.google.inject.Provides;
import com.shortestclue.debug.DebugClueController;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemVariationMapping;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import net.runelite.client.plugins.cluescrolls.ClueScrollService;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.EmoteClue;
import net.runelite.client.plugins.cluescrolls.clues.CrypticClue;
import net.runelite.client.plugins.cluescrolls.clues.FaloTheBardClue;
import net.runelite.client.plugins.cluescrolls.clues.HotColdClue;
import net.runelite.client.plugins.cluescrolls.clues.LocationClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.LocationsClueScroll;
import net.runelite.client.plugins.cluescrolls.clues.SkillChallengeClue;
import net.runelite.client.plugins.cluescrolls.clues.emote.STASHUnit;
import net.runelite.client.plugins.cluescrolls.clues.item.ItemRequirement;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapOverlay;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;

@PluginDescriptor(
	name = "Shortest Clue",
	description = "Integrates with Shortest Path to find and display the shortest path to your current clue scroll location.",
	tags = {"clue", "path"}
)
@PluginDependency(ClueScrollPlugin.class)
public class ShortestCluePlugin extends Plugin
{
	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ShortestCluePlugin.class);

	@Inject
	private Client client;

	@Inject
	private ConfigManager configManager;

	@Inject
	private PluginManager pluginManager;

	private ClueScrollPlugin clueScrollPlugin;

	@Inject
	private ClueScrollService clueService;

	@Inject
	EventBus eventBus;

	@Inject
	private ShortestClueConfig config;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ItemManager itemManager;

	@Inject
	private WorldMapPointManager worldMapPointManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private WorldMapOverlay worldMapOverlay;

	@Inject
	private MouseManager mouseManager;

	@Inject
	private StashUnits stashUnits;

	@Inject
	private StashOverlay stashOverlay;

	@Inject
	private StashReturn stashReturn;

	@Inject
	private StashOutline stashOutline;

	private DebugClueController debugController;

	/** The real clue last seen, to tell when another one is picked up or read. */
	private ClueScroll lastRealClue;

	@Inject
	private KillOutlines killOutlines;

	@Inject
	private HotColdHelper hotCold;

	@Inject
	private FeelOverlay feelOverlay;

	private Set<WorldPoint> currentDests;

	// What the path shown is for: the clue, or the STASH unit the last clue's items go back in
	private Object pathOwner;

	private List<Set<Integer>> currentRequiredItems = List.of();

	/**
	 * The id of the query asking Shortest Path which required items it finds, while the path waits for its answer.
	 */
	private String itemsQuery;

	private int itemsQueryCount;

	private int itemsQueryTicks;

	private int itemsQueryRetries;

	/**
	 * The items sent with the shown path, where a group Shortest Path found nowhere is cut to one item; null until
	 * the path to the current targets is sent.
	 */
	private List<Set<Integer>> shownItems;

	/**
	 * Whether the bank changed since Shortest Path was last asked which items it finds.
	 */
	private boolean bankChanged;

	private EmoteClue emoteItemsClue;

	private Item[] emoteItemsCarried;

	private List<Set<Integer>> emoteItems = List.of();

	/**
	 * Whether the emote clue's STASH unit is built but not known to be filled or empty.
	 */
	private volatile boolean stashUnknown;

	/**
	 * The key step whose key is on the world map, or null.
	 */
	private KeyStep keyOnMap;

	/**
	 * Clue steps that are only reachable through the Wilderness, so their path is
	 * allowed to ignore the user's {@code avoidWilderness} setting. The clue
	 * destination is mandatory, so there is no non-wilderness alternative.
	 */
	private static final Set<WorldPoint> WILDERNESS_REQUIRED_TARGETS = Set.of(
		new WorldPoint(2288, 4702, 0), // Cryptic: Kill the King Black Dragon (#25)
		new WorldPoint(2273, 4695, 0), // Cryptic: the King Black Dragon, for that step's key
		new WorldPoint(2205, 4838, 0), // Emote: Flap at the death altar (#19)
		new WorldPoint(2011, 4712, 1), // Emote: Blow at Iban's temple (#34), currently only reachable via Abyss -> death altar -> portal
		new WorldPoint(2271, 4680, 0), // Emote: Dance in the King Black Dragon's lair
		new WorldPoint(3039, 4834, 0), // Anagram: Dark Mage, centre of the Abyss
		new WorldPoint(3049, 4839, 0), // Cryptic: Dig next to the law rift in the Abyss
		new WorldPoint(1863, 4639, 0)  // Cryptic: Thorgel, a dwarf approaching death (reachable via death altar portal)
	);

	/**
	 * Certain clues report a destination that differs from the walkable tile, so their
	 * destination is remapped before pathing (see https://github.com/runelite/runelite/pull/19302).
	 */
	private static final Map<WorldPoint, WorldPoint> REMAPPED_DESTINATIONS = Map.ofEntries(
		// Heckel Funch, same tile but on plane 1
		Map.entry(new WorldPoint(2490, 3488, 0), new WorldPoint(2490, 3488, 1)),
		// Ardougne Mill (#22) same tile but on plane 3
		Map.entry(new WorldPoint(2635, 3385, 3), new WorldPoint(2635, 3385, 2)),
		// Ambassador Spanfipple, same tile but on plane 1
		Map.entry(new WorldPoint(2979, 3340, 0), new WorldPoint(2979, 3340, 1)),
		// Iban's temple (#34) same tile but on plane 1
		Map.entry(new WorldPoint(2011, 4712, 0), new WorldPoint(2011, 4712, 1)),
		// Hazelmere, same tile but on plane 1
		Map.entry(new WorldPoint(2677, 3088, 0), new WorldPoint(2677, 3088, 1)),
		// Wizard Traiborn, same tile but on plane 1
		Map.entry(new WorldPoint(3112, 3162, 0), new WorldPoint(3112, 3162, 1)),
		// Bolkoy, up the ladder in the Tree Gnome Village general store on plane 1
		Map.entry(new WorldPoint(2526, 3162, 0), new WorldPoint(2529, 3162, 1)),
		// Eohric, top floor of Burthorpe Castle on plane 1
		Map.entry(new WorldPoint(2897, 3565, 0), new WorldPoint(2900, 3565, 1)),
		// Donovan the Family Handyman, top floor of Sinclair Mansion on plane 1
		Map.entry(new WorldPoint(2737, 3580, 0), new WorldPoint(2743, 3578, 1)),
		// Lucy, bar of the Falador Party Room on plane 1
		Map.entry(new WorldPoint(3046, 3382, 0), new WorldPoint(3046, 3383, 1)),
		// Kamfreena, top floor of the Warriors' Guild on plane 2
		Map.entry(new WorldPoint(2840, 3538, 0), new WorldPoint(2845, 3539, 2)),
		// Soar Leader Pitri, top of the Hunter Guild on plane 2
		Map.entry(new WorldPoint(1559, 3045, 0), new WorldPoint(1558, 3046, 2)),

		// Guardian Mummy (#36, #30) redirect to outside pyramid plunder
		Map.entry(new WorldPoint(1934, 4427, 0), new WorldPoint(3289, 2787, 0)),
		// 7th room of Pyramid Plunder (#29) redirect to outside pyramid plunder
		Map.entry(new WorldPoint(1944, 4427, 0), new WorldPoint(3289, 2787, 0)),
		// Mogre Camp (#24) redirect to Murphy
		Map.entry(new WorldPoint(2953, 9523, 1), new WorldPoint(2668, 3162, 0)),
		// Top of the Agility Pyramid (#28) redirect to start of Agility Pyramid
		Map.entry(new WorldPoint(3043, 4697, 3), new WorldPoint(3354, 2829, 0)),
		// Port Sarim jail bucket (#11) redirect to Shantay Pass
		Map.entry(new WorldPoint(3013, 3179, 0), new WorldPoint(3305, 3120, 0)),

		// Brimstail, redirect from the cave entrance to inside his cave
		Map.entry(new WorldPoint(2402, 3419, 0), new WorldPoint(2407, 9816, 0)),
		// Martin Thwait, redirect from the trapdoor in Burthorpe to inside the Rogues' Den
		Map.entry(new WorldPoint(2906, 3537, 0), new WorldPoint(3044, 4969, 1)),
		// Prospector Percy (#48), redirect from the Falador mine stairs to inside the Motherlode Mine
		Map.entry(new WorldPoint(3061, 3377, 0), new WorldPoint(3756, 5666, 0)),
		// Elite coordinate west of the Tower of Voices, redirect from the overworld to inside Prifddinas
		Map.entry(new WorldPoint(2222, 3331, 0), new WorldPoint(3246, 6083, 0)),
		// Daer Krand (DARN DRAKE), upstairs in the Sisterhood Sanctuary
		Map.entry(new WorldPoint(3728, 3302, 0), new WorldPoint(3821, 9778, 2)),
		// Sir Vyvin (Surviving.), on the second floor of Falador castle
		Map.entry(new WorldPoint(2983, 3338, 0), new WorldPoint(2983, 3338, 2))
	);

	/**
	 * Elite "kill" steps have no location in RuneLite, so they path to the nearest place the monster is
	 * found, keyed by the clue text. Places are the spawns listed on each monster's OSRS Wiki page, one
	 * tile per group of spawns; areas only open on a Slayer task or during a quest are left out.
	 */
	static final Map<String, Set<WorldPoint>> KILL_LOCATIONS = Map.ofEntries(
		// Aberrant or Deviant spectre (Wiki: Deviant spectre, Aberrant spectre)
		Map.entry("You'll have to plug your nose if you use this source of herbs.", Set.of(
			new WorldPoint(1651, 9989, 0), // Catacombs of Kourend
			new WorldPoint(1609, 10011, 0), // Catacombs of Kourend
			new WorldPoint(2055, 9209, 0), // Deepfin Mine
			new WorldPoint(3428, 3543, 1) // Slayer Tower
		)),
		// Ankou (Wiki: Ankou)
		Map.entry("Ghostly bones.", Set.of(
			new WorldPoint(1643, 9996, 0), // Catacombs of Kourend
			new WorldPoint(2056, 9173, 0), // Deepfin Mine
			new WorldPoint(2977, 3748, 0), // The Forgotten Cemetery
			new WorldPoint(2322, 5227, 0), // Stronghold of Security: Sepulchre of Death
			new WorldPoint(2326, 5201, 0), // Stronghold of Security: Sepulchre of Death
			new WorldPoint(2359, 5241, 0), // Stronghold of Security: Sepulchre of Death
			new WorldPoint(3361, 10076, 0) // Wilderness Slayer Cave
		)),
		// Waterfiend (Wiki: Waterfiend)
		Map.entry("Let's hope you don't meet a watery death when you encounter this fiend.", Set.of(
			new WorldPoint(1752, 5351, 0), // Ancient Cavern
			new WorldPoint(3163, 12454, 0), // Iorwerth Dungeon
			new WorldPoint(3187, 12451, 0), // Iorwerth Dungeon
			new WorldPoint(3179, 12475, 0) // Iorwerth Dungeon
		)),
		// Basilisk (Wiki: Basilisk, Basilisk Knight)
		Map.entry("Reflection is the weakness for these eyes of evil.", Set.of(
			new WorldPoint(2742, 10008, 0), // Fremennik Slayer Dungeon
			new WorldPoint(2467, 10398, 0), // Jormungand's Prison
			new WorldPoint(2421, 10384, 0) // Jormungand's Prison
		)),
		// Rock crab (Wiki: Rock Crab)
		Map.entry("You might have to turn over a few stones to progress.", Set.of(
			new WorldPoint(2687, 3724, 0), // North of Rellekka
			new WorldPoint(2529, 3740, 0), // Waterbirth Island
			new WorldPoint(2521, 3756, 0), // Waterbirth Island
			new WorldPoint(2531, 3721, 0), // Waterbirth Island
			new WorldPoint(1204, 3557, 0), // West of Mount Quidamortem
			new WorldPoint(2456, 10161, 0), // Waterbirth Island Dungeon
			new WorldPoint(2748, 10166, 0), // Brine Rat Cavern
			new WorldPoint(2739, 10153, 0), // Brine Rat Cavern
			new WorldPoint(2706, 10159, 0), // Brine Rat Cavern
			new WorldPoint(2650, 2411, 0) // Charred Island
		)),
		// Bloodveld (Wiki: Bloodveld, Mutated Bloodveld)
		Map.entry("You'll get licked.", Set.of(
			new WorldPoint(2886, 5323, 2), // God Wars Dungeon
			new WorldPoint(2886, 5359, 2), // God Wars Dungeon
			new WorldPoint(2928, 5356, 2), // God Wars Dungeon
			new WorldPoint(2845, 5283, 2), // God Wars Dungeon
			new WorldPoint(2873, 5299, 2), // God Wars Dungeon
			new WorldPoint(2854, 5355, 2), // God Wars Dungeon
			new WorldPoint(2862, 5336, 2), // God Wars Dungeon
			new WorldPoint(3572, 9741, 0), // Meiyerditch Laboratories
			new WorldPoint(3594, 9742, 0), // Meiyerditch Laboratories
			new WorldPoint(3417, 3565, 1), // Slayer Tower
			new WorldPoint(3036, 10139, 0), // Wilderness God Wars Dungeon
			new WorldPoint(2092, 10096, 0), // Buccaneers' Laboratory
			new WorldPoint(1631, 10032, 0), // Catacombs of Kourend
			new WorldPoint(1678, 10073, 0), // Catacombs of Kourend
			new WorldPoint(1691, 10016, 0), // Catacombs of Kourend
			new WorldPoint(3239, 12433, 0) // Iorwerth Dungeon
		)),
		// Aviansie (Wiki: Aviansie)
		Map.entry("You will have to fly high where a sword cannot help you.", Set.of(
			new WorldPoint(2855, 5283, 2), // God Wars Dungeon
			new WorldPoint(3025, 10152, 0) // Wilderness God Wars Dungeon
		)),
		// Green or brutal green dragon (Wiki: Green dragon, Brutal green dragon)
		Map.entry("Mix yellow with blue and add heat, make sure you bring protection.", Set.of(
			new WorldPoint(3339, 3694, 0), // East of the Bone Yard
			new WorldPoint(2982, 3618, 0), // West of the Dark Warriors' Fortress
			new WorldPoint(3140, 3700, 0), // North of the Graveyard of Shadows
			new WorldPoint(3158, 3708, 0), // North of the Graveyard of Shadows
			new WorldPoint(3078, 3810, 0), // South of the Lava Maze
			new WorldPoint(3107, 3812, 0), // South of the Lava Maze
			new WorldPoint(3415, 10068, 0), // Wilderness Slayer Cave
			new WorldPoint(3396, 10119, 0), // Wilderness Slayer Cave
			new WorldPoint(1939, 8991, 1), // Myths' Guild basement
			new WorldPoint(1771, 5340, 0) // Ancient Cavern
		)),
		// Crocodile (Wiki: Crocodile)
		Map.entry("In a while...", Set.of(
			new WorldPoint(3347, 2927, 0), // Along the River Elid
			new WorldPoint(3301, 2920, 0), // Along the River Elid
			new WorldPoint(3268, 2854, 0), // Along the River Elid
			new WorldPoint(3190, 2825, 0), // Near the Ruins of Unkah
			new WorldPoint(3421, 2772, 0) // Near the Ruins of Ullek
		)),
		// Hellhound (Wiki: Hellhound)
		Map.entry("A demon's best friend holds the next step of this clue.", Set.of(
			new WorldPoint(3176, 3950, 0), // Outside the Wilderness Resource Area
			new WorldPoint(3180, 3917, 0), // Outside the Wilderness Resource Area
			new WorldPoint(2740, 9688, 0), // Witchaven Dungeon
			new WorldPoint(2861, 9837, 0), // Taverley Dungeon
			new WorldPoint(1643, 10063, 0), // Catacombs of Kourend
			new WorldPoint(2629, 8864, 0), // Charred Dungeon
			new WorldPoint(1340, 10198, 2), // Karuulm Slayer Dungeon
			new WorldPoint(2078, 10070, 0), // Buccaneers' Laboratory
			new WorldPoint(2881, 5324, 2), // God Wars Dungeon
			new WorldPoint(2837, 5335, 2), // God Wars Dungeon
			new WorldPoint(2892, 5302, 2), // God Wars Dungeon
			new WorldPoint(2915, 5345, 2), // God Wars Dungeon
			new WorldPoint(3440, 10085, 0) // Wilderness Slayer Cave
		)),
		// Frost nagua (Wiki: Frost Nagua)
		Map.entry("Banish a chilling spirit.", Set.of(
			new WorldPoint(1638, 9630, 0) // Ruins of Tapoyauik
		)),
		// Earthen nagua (Wiki: Earthen Nagua)
		Map.entry("Crush the spirited earth.", Set.of(
			new WorldPoint(1291, 9415, 1), // Tonali Cavern
			new WorldPoint(1295, 9370, 0), // Tonali Cavern
			new WorldPoint(1333, 9378, 0) // Tonali Cavern
		))
	);

	/**
	 * The ferocious barbarian spirit step: kill a barbarian in the Ancient Cavern for mangled bones, then burn
	 * them on a pyre ship, where the spirit appears.
	 */
	static final String BARBARIAN_SPIRIT_STEP = "Surround my bones in fire, ontop the wooden pyre. Finally lay me to rest, before my one last test.";

	/** The barbarians that drop the mangled bones (Wiki: Confused barbarian, Lost barbarian). */
	static final Set<WorldPoint> MANGLED_BONES_BARBARIANS = Set.of(
		new WorldPoint(1767, 5345, 0), // Confused barbarian, Ancient Cavern
		new WorldPoint(1761, 5322, 0) // Lost barbarian, Ancient Cavern
	);

	/** The pyre sites by Otto's Grotto (Wiki: Funeral pyre (Barbarian)). */
	static final Set<WorldPoint> PYRE_SITES = Set.of(
		new WorldPoint(2519, 3519, 0),
		new WorldPoint(2507, 3518, 0),
		new WorldPoint(2503, 3499, 0)
	);

	static final Set<Integer> MANGLED_BONES = Set.of(ItemID.BRUT_BARBARIAN_BONES_BAD);

	/** The confused and lost barbarians, whose mangled bones the barbarian spirit step needs (game cache NPCs). */
	static final Set<Integer> MANGLED_BONES_BARBARIAN_NPCS = Set.of(2920, 2921);

	/** The ferocious barbarian spirit (the game cache's clue helper table 20, row 822). */
	static final Set<Integer> BARBARIAN_SPIRIT_NPCS = Set.of(5566);

	/**
	 * The NPCs that count for each kill step, keyed by the clue text, from the game cache's clue helper table for
	 * kill steps (table 20, cache 2777; row in the comment). The barbarian spirit step is handled on its own.
	 */
	static final Map<String, Set<Integer>> KILL_NPCS = Map.ofEntries(
		// Row 818: Deviant, Repugnant, Aberrant and Abhorrent spectre
		Map.entry("You'll have to plug your nose if you use this source of herbs.", Set.of(7279, 7403, 2, 3, 4, 5, 6, 7, 7402)),
		// Row 819: Ankou, Dark Ankou
		Map.entry("Ghostly bones.", Set.of(7257, 7296, 2514, 2515, 2516, 2517, 2518, 2519, 6608, 7864)),
		// Row 820: Waterfiend
		Map.entry("Let's hope you don't meet a watery death when you encounter this fiend.", Set.of(2916, 2917)),
		// Row 821: Basilisk Youngling, Basilisk, Monstrous Basilisk, Basilisk Knight, Bakuna, Typhor, Vritra
		Map.entry("Reflection is the weakness for these eyes of evil.",
			Set.of(9282, 9283, 9284, 9285, 9286, 9287, 9288, 9293, 9294, 9295, 9296, 9297, 417, 418)),
		// Row 823: Rock Crab
		Map.entry("You might have to turn over a few stones to progress.", Set.of(100, 102)),
		// Row 824: Bloodveld, Mutated Bloodveld
		Map.entry("You'll get licked.", Set.of(3138, 7276, 9610, 9611, 484, 485, 486, 487)),
		// Row 825: Aviansie
		Map.entry("You will have to fly high where a sword cannot help you.",
			Set.of(3169, 3170, 3171, 3172, 3173, 3174, 3175, 3176, 3177, 3178, 3179, 3180, 3181, 3182, 3183)),
		// Row 826: Green dragon, Brutal green dragon
		Map.entry("Mix yellow with blue and add heat, make sure you bring protection.",
			Set.of(7868, 7869, 7870, 260, 261, 262, 263, 264, 2918)),
		// Row 827: Crocodile
		Map.entry("In a while...", Set.of(4184)),
		// Row 828: Cerberus, Hellhound
		Map.entry("A demon's best friend holds the next step of this clue.", Set.of(5862, 7256, 7877, 104, 105)),
		// Row 3688: Frost Nagua
		Map.entry("Banish a chilling spirit.", Set.of(13788)),
		// Row 5181: Earthen Nagua
		Map.entry("Crush the spirited earth.", Set.of(14420, 14421)),
		// Row 7070: Shellbane gryphon (RuneLite has its place)
		Map.entry("Their bane awaits, but don't be going in there without permission.", Set.of(14860))
	);

	/**
	 * Game ticks (3 minutes) the path stays at the pyre after the mangled bones leave the inventory: burning them
	 * takes the bones and the logs, and the spirit disappears if not killed within about 3 minutes, after which new
	 * bones are needed (Wiki: Ferocious barbarian spirit).
	 */
	static final int BARBARIAN_SPIRIT_TICKS = 300;

	/** Game ticks left at the pyre since the mangled bones were last carried; 0 off the barbarian spirit step. */
	private int barbarianSpiritTicksLeft;

	/**
	 * Items a kill step can't be done without, keyed by the clue text: every group is needed, and any one item of a
	 * group will do, with RuneLite's variations of it (e.g. every Slayer helmet).
	 */
	static final Map<String, List<Set<Integer>>> KILL_ITEMS = Map.of(
		// Wiki: Aberrant spectre, Deviant spectre (a nose peg or Slayer helmet is required)
		"You'll have to plug your nose if you use this source of herbs.", List.of(
			anyOf(ItemID.SLAYER_NOSEPEG, ItemID.SLAYER_HELM)),
		// Wiki: Basilisk, Basilisk Knight (players must equip a mirror shield or V's shield)
		"Reflection is the weakness for these eyes of evil.", List.of(
			anyOf(ItemID.SLAYER_MIRROR_SHIELD, ItemID.V_SHIELD)),
		// Wiki: Barbarian Training (a pyre ship needs any woodcutting axe, logs and a tinderbox), Axe
		BARBARIAN_SPIRIT_STEP, List.of(
			anyOf(ItemID.BRONZE_AXE, ItemID.IRON_AXE, ItemID.STEEL_AXE, ItemID.BLACK_AXE, ItemID.MITHRIL_AXE,
				ItemID.ADAMANT_AXE, ItemID.RUNE_AXE, ItemID.DRAGON_AXE, ItemID.CRYSTAL_AXE,
				ItemID.BRONZE_AXE_2H, ItemID.IRON_AXE_2H, ItemID.STEEL_AXE_2H, ItemID.BLACK_AXE_2H, ItemID.MITHRIL_AXE_2H,
				ItemID.ADAMANT_AXE_2H, ItemID.RUNE_AXE_2H, ItemID.DRAGON_AXE_2H, ItemID.CRYSTAL_AXE_2H,
				ItemID.ANMA_AXE, ItemID.TRAIL_GILDED_AXE, ItemID.INFERNAL_AXE, ItemID._3A_AXE, ItemID._3A_AXE_2H),
			anyOf(ItemID.LOGS, ItemID.ACHEY_TREE_LOGS, ItemID.OAK_LOGS, ItemID.WILLOW_LOGS, ItemID.TEAK_LOGS,
				ItemID.ARCTIC_PINE_LOG, ItemID.MAPLE_LOGS, ItemID.MAHOGANY_LOGS, ItemID.YEW_LOGS, ItemID.CAMPHOR_LOGS,
				ItemID.MAGIC_LOGS, ItemID.IRONWOOD_LOGS, ItemID.REDWOOD_LOGS, ItemID.ROSEWOOD_LOGS),
			anyOf(ItemID.TINDERBOX))
	);

	private static Set<Integer> anyOf(int... itemIds)
	{
		// In the order given, which is the order Shortest Path names them in
		Set<Integer> items = new LinkedHashSet<>();
		for (int itemId : itemIds)
		{
			items.addAll(ItemVariationMapping.getVariations(itemId));
		}
		return Collections.unmodifiableSet(items);
	}

	/**
	 * Game ticks to wait for Shortest Path's answer to an items query before the path goes with every item.
	 */
	private static final int ITEMS_QUERY_TICKS = 10;

	/**
	 * Times an items query is asked again after a new Shortest Path path cancelled it.
	 */
	private static final int ITEMS_QUERY_RETRIES = 3;

	/**
	 * Any chicken drops the Seers' Village step's key, so the chicken spots from the OSRS Wiki that are near a
	 * medium clue step or a teleport (one spawn tile each); the path takes the quickest one.
	 */
	private static final WorldPoint[] CHICKENS = {
		new WorldPoint(2649, 3441, 0), // Ranging Guild entrance (the game cache's tile)
		new WorldPoint(2512, 3862, 0), // Miscellania Castle courtyard
		new WorldPoint(2818, 3559, 0), // West of the Warriors' Guild
		new WorldPoint(2691, 3273, 0), // Between Ardougne and Witchaven
		new WorldPoint(2680, 3664, 0), // Rellekka
		new WorldPoint(1254, 3690, 0), // Gordon and Mary's farm
		new WorldPoint(2788, 3061, 0), // Tai Bwo Wannai
		new WorldPoint(3230, 3298, 0), // Lumbridge East Farm
		new WorldPoint(3174, 3297, 0), // Lumbridge West Farm
		new WorldPoint(1669, 3637, 0), // South of Kourend Castle
		new WorldPoint(2966, 3346, 0), // White Knights' Castle courtyard
		new WorldPoint(3018, 3289, 0), // South Falador Farm
		new WorldPoint(2736, 3562, 0), // Sinclair Mansion
		new WorldPoint(2554, 3563, 0), // Barbarian Agility Course
		new WorldPoint(3197, 3353, 0), // Champions' Guild
		new WorldPoint(3109, 9569, 0), // Wizards' Tower basement
		new WorldPoint(1653, 3067, 0), // South-west Outer Fortis
		new WorldPoint(1398, 2895, 3), // Aldarin windmill, top floor
		new WorldPoint(1242, 3136, 0)  // Tal Teklan
	};

	/** Any chicken drops this step's key, so its spots aren't marked on the world map. */
	private static final KeyStep CHICKEN_KEY_STEP = new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE004_KEY, CHICKENS);

	/**
	 * Clue steps whose chest or drawers need a key that an NPC drops, keyed by the clue text. Until the key
	 * is in the inventory, the path goes to the NPC first. The key and the NPC's tile come from
	 * the game cache's clue helper table for key steps, except the chickens' tiles and the Barbarian Outpost's.
	 * When a step lists several tiles, Shortest Path goes to the quickest one.
	 */
	static final Map<String, KeyStep> KEY_STEPS = Map.ofEntries(
		// Guard, East Ardougne
		Map.entry("In a town where thieves steal from stalls, search for some drawers in the upstairs of a house near the bank.",
			new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE003_KEY, new WorldPoint(2661, 3306, 0))),
		// Barbarian, Barbarian Village (the game cache's tile) or Barbarian Outpost (a spawn tile from the OSRS Wiki)
		Map.entry("The dead, red dragon watches over this chest. He must really dig the view.",
			new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE011_KEY, new WorldPoint(3082, 3419, 0), new WorldPoint(2549, 3566, 0))),
		// Man
		Map.entry("In a town where wizards are known to gather, search upstairs in a large house to the north.",
			new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE005_KEY, new WorldPoint(2594, 3105, 0))),
		// Wizard, Wizards' Tower
		Map.entry("Probably filled with wizards socks.",
			new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE014_KEY, new WorldPoint(3109, 3164, 0))),
		// Guard dog, Handelmort Mansion
		Map.entry("In a town where the guards are armed with maces, search the upstairs rooms of the Public House.",
			new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE002_KEY, new WorldPoint(2635, 3313, 0))),
		// Market Guard, Rellekka
		Map.entry("Go to this building to be illuminated, and check the drawers while you are there.",
			new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE012_KEY, new WorldPoint(2643, 3677, 0))),
		// Penda, Toad and Chicken in Burthorpe
		Map.entry("Go to the village being attacked by trolls, search the drawers in one of the houses.",
			new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE008_KEY, new WorldPoint(2909, 3539, 0))),
		// Pirate, Brimhaven
		Map.entry("Search the upstairs drawers of a house in a village where pirates are known to have a good time.",
			new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE007_KEY, new WorldPoint(2794, 3185, 0))),
		// Chicken, anywhere
		Map.entry("In a town where everyone has perfect vision, seek some locked drawers in a house that sits opposite a workshop.",
			CHICKEN_KEY_STEP),
		// Hill Giant
		Map.entry("A graceful man of many colours, his crates must be full of many delights.",
			new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE017_KEY, new WorldPoint(1444, 3613, 0))),
		// Monk, Ardougne Monastery
		Map.entry("You'll need to look for a town with a central fountain. Look for a locked chest in the town's chapel.",
			new KeyStep(ItemID.TRAIL_CLUE_MEDIUM_RIDDLE001_KEY, new WorldPoint(2615, 3209, 0))),
		// King Black Dragon
		Map.entry("Scattered coins and gems fill the floor. The chest you seek is in the north east.",
			new KeyStep(ItemID.TRAIL_ELITE_RIDDLE_KEY32, new WorldPoint(2273, 4695, 0)))
	);

	static final class KeyStep
	{
		final int keyItemId;
		final Set<WorldPoint> npcLocations;

		KeyStep(int keyItemId, WorldPoint... npcLocations)
		{
			this.keyItemId = keyItemId;
			this.npcLocations = Set.of(npcLocations);
		}
	}

	private static final WorldPoint FALO_THE_BARD_LOCATION = new WorldPoint(2689, 3550, 0);
	private static final WorldPoint SHERLOCK_LOCATION = new WorldPoint(2735, 3413, 0);
	private static final WorldPoint CHARLIE_THE_TRAMP_LOCATION = new WorldPoint(3208, 3391, 0);

	@Provides
	ShortestClueConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ShortestClueConfig.class);
	}

	public ShortestCluePlugin() {
		super();
		this.currentDests = new HashSet<>();
	}

	private DebugClueController debug()
	{
		if (this.debugController == null)
		{
			this.debugController = new DebugClueController(this, client, config, clientToolbar, clientThread,
				itemManager, worldMapPointManager, overlayManager, worldMapOverlay, mouseManager);
		}
		return this.debugController;
	}

	public ClueScrollPlugin getClueScrollPlugin()
	{
		return clueScrollPlugin;
	}

	boolean isStashUnknown()
	{
		return stashUnknown;
	}

	@Override
	protected void startUp()
	{
		// Since RuneLite 1.13.1 a plugin dependency only provides its services (ClueScrollService), not the plugin
		// itself, which clue locations still need, so it's found among the loaded plugins
		this.clueScrollPlugin = pluginManager.getPlugins().stream()
			.filter(ClueScrollPlugin.class::isInstance)
			.map(ClueScrollPlugin.class::cast)
			.findFirst()
			.orElse(null);
		eventBus.register(stashUnits);
		eventBus.register(stashReturn);
		eventBus.register(stashOutline);
		eventBus.register(hotCold);
		hotCold.setQuerySender(this::askForRoute);
		overlayManager.add(stashOverlay);
		overlayManager.add(stashOutline);
		overlayManager.add(feelOverlay);
		clientThread.invoke(() ->
		{
			stashUnits.load();
			stashReturn.load();
		});
		if (config.showDebugPanel())
		{
			debug().installPanel();
		}
		debug().updateMapOverlay();
		killOutlines.startUp();
	}

	@Subscribe
	public void onConfigChanged(final ConfigChanged event)
	{
		if (!event.getGroup().equals("shortestclue"))
		{
			return;
		}

		debug().handleConfigChanged(event.getKey(), event.getNewValue());
		if (event.getKey().equals("highlightColor"))
		{
			clientThread.invoke(killOutlines::rebuild);
		}
	}

	@Override
	protected void shutDown()
	{
		clearPathIfOurs();
		eventBus.unregister(stashUnits);
		eventBus.unregister(stashReturn);
		eventBus.unregister(stashOutline);
		eventBus.unregister(hotCold);
		overlayManager.remove(stashOverlay);
		overlayManager.remove(stashOutline);
		overlayManager.remove(feelOverlay);
		hotCold.update(null, false);
		stashOutline.clear();
		stashUnknown = false;
		showKeyOnMap(null);
		killOutlines.shutDown();
		if (this.debugController != null)
		{
			this.debugController.shutdown();
			this.debugController = null;
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		int group = event.getGroupId();
		if (group == InterfaceID.TRAIL_CLUETEXT || (group >= InterfaceID.TRAIL_MAP01 && group <= InterfaceID.TRAIL_MAP11))
		{
			// A real clue scroll read (the same clue again too, such as a hot/cold clue read again): it is the active
			// clue again, not the debug picker's fake one
			debug().clearFakeClue();
		}
	}

	@Subscribe
	public void onGameTick(final GameTick event)
	{
		if (itemsQuery != null && ++itemsQueryTicks > ITEMS_QUERY_TICKS)
		{
			// No answer, e.g. from a Shortest Path without queries: a path not shown yet goes with every item
			itemsQuery = null;
			if (shownItems == null)
			{
				sendPath(currentRequiredItems);
			}
		}

		ClueScroll real = clueService.getClue();
		if (real != null && real != lastRealClue)
		{
			// Another real clue, picked up or read: it wins over the debug picker's fake one
			debug().clearFakeClue();
		}
		lastRealClue = real;

		ClueScroll clue = debug().getFakeClue() != null ? debug().getFakeClue() : real;
		// With hot/cold help off, a hot/cold clue paths to its spots like any other clue with several places
		hotCold.update(config.hotColdHelp() ? clue : null, hasAny(HotColdHelper.DEVICES));
		updateBarbarianSpirit(clue);
		killOutlines.show(npcsToKill(clue));
		showKeyOnMap(clue == null ? null : keyStepToGet(clue));
		stashUnknown = config.requireItems() && config.askStashCheck() && clue instanceof EmoteClue
			&& stashUnits.isUnknown(((EmoteClue) clue).getStashUnit());

		// The items taken out of a STASH unit for the last step go back in first
		STASHUnit putBack = stashReturn.update(clue);
		STASHUnit visit = stashToOutline(clue, putBack);
		stashOutline.show(visit, visit == null ? null : visit == putBack ? StashOutline.PUT_AWAY : StashOutline.TAKE_OUT);
		if (putBack != null)
		{
			Set<WorldPoint> unitTiles = new HashSet<>(Arrays.asList(putBack.getWorldPoints()));
			if (!unitTiles.equals(this.currentDests) || !this.currentRequiredItems.isEmpty())
			{
				pathFor(putBack, unitTiles, List.of());
			}
			debug().updateFakeClueMapPoints(clue);
			return;
		}

		if (clue == null)
		{
			// No answer or bank change brings back a path for a clue that's gone
			itemsQuery = null;
			shownItems = null;
			debug().updateFakeClueMapPoints(null);
			if (config.clearPathOnClueLost())
			{
				clearPathIfOurs();
			}
			return;
		}

		if (clue instanceof HotColdClue && hotCold.waiting())
		{
			// A new path now would cancel Shortest Path's answers about the teleports to try
			debug().updateFakeClueMapPoints(clue);
			return;
		}

		final Set<WorldPoint> newDests;
		try
		{
			newDests = computeDestinations(clue);
		}
		catch (Exception e)
		{
			log.warn("Failed to resolve clue destinations for {}", clue.getClass().getSimpleName(), e);
			debug().updateFakeClueMapPoints(null);
			clearPathIfOurs();
			return;
		}

		List<Set<Integer>> requiredItems = requiredItems(clue);
		// A clue with no known place doesn't keep the last clue's path up
		if (newDests.isEmpty()) {
			clearPathIfOurs();
		}
		else if (!newDests.equals(this.currentDests) || !requiredItems.equals(this.currentRequiredItems)) {
			pathFor(clue, newDests, requiredItems);
		}
		else if (itemsQuery == null && !newDests.isEmpty())
		{
			if (shownItems == null)
			{
				// Not sent yet, e.g. no player when the answer came
				showPath();
			}
			else if (bankChanged && !shownItems.equals(currentRequiredItems))
			{
				// The bank may now hold another item of a group that was cut to one item
				itemsQueryRetries = 0;
				askWhichItemsAreFound();
			}
		}

		debug().updateFakeClueMapPoints(clue);
	}

	/**
	 * The STASH unit that needs a visit: the one to put the last clue's items back in, else the emote clue's unit
	 * while it holds the items; else null.
	 */
	private STASHUnit stashToOutline(ClueScroll clue, STASHUnit putBack)
	{
		if (putBack != null)
		{
			return putBack;
		}
		if (clue instanceof EmoteClue && stashUnits.isFilled(((EmoteClue) clue).getStashUnit()))
		{
			return ((EmoteClue) clue).getStashUnit();
		}
		return null;
	}

	/**
	 * The items needed for the clue step, as groups: every group is needed, and any one item of a group will do.
	 */
	private List<Set<Integer>> requiredItems(ClueScroll clue)
	{
		List<Set<Integer>> items = new ArrayList<>();
		// On a hot/cold clue, the spade waits until the path goes to a spot to dig instead of a tile to feel on
		if (config.requireItems() && clue.isRequiresSpade() && !(clue instanceof HotColdClue && hotCold.feeling()))
		{
			items.add(Set.of(ItemID.SPADE));
		}
		if (config.requireItems() && clue instanceof EmoteClue)
		{
			items.addAll(emoteItems((EmoteClue) clue));
		}
		if (config.requireItems() && clue instanceof CrypticClue)
		{
			items.addAll(killItemsNeeded((CrypticClue) clue));
		}
		return items;
	}

	/**
	 * The emote clue's items that the player neither wears nor carries, worked out again only when the clue or
	 * those items change. None when they wait in the clue's STASH unit.
	 */
	private List<Set<Integer>> emoteItems(EmoteClue clue)
	{
		if (stashUnits.isFilled(clue.getStashUnit()))
		{
			return List.of();
		}

		Item[] carried = carriedItems();
		if (clue != emoteItemsClue || !Arrays.equals(carried, emoteItemsCarried))
		{
			emoteItemsClue = clue;
			emoteItemsCarried = carried;
			emoteItems = itemsNeeded(clue.getItemRequirements(), carried, client.getItemCount(),
				id -> client.getItemDefinition(id).getNote() != -1);
		}
		return emoteItems;
	}

	/**
	 * What the player wears, then what they carry, the way RuneLite's emote clue overlay checks them.
	 */
	private Item[] carriedItems()
	{
		Item[] worn = clueScrollPlugin.getEquippedItems() != null ? clueScrollPlugin.getEquippedItems() : new Item[0];
		Item[] inventory = clueScrollPlugin.getInventoryItems() != null ? clueScrollPlugin.getInventoryItems() : new Item[0];
		return withItems(worn, Arrays.asList(inventory));
	}

	/**
	 * The items still needed for the requirements that what the player wears and carries doesn't meet, as groups:
	 * every group is needed, and any one item of a group will do (e.g. any charge of a ring). When several sets
	 * will do, one of them is asked for. A requirement no item can meet ("nothing on your head") is left out.
	 * The bank isn't looked at: Shortest Path checks it, and visits a bank first when the items are there.
	 *
	 * @param noted whether an item id is a noted copy, which can't be worn, so it's never asked for
	 */
	static List<Set<Integer>> itemsNeeded(ItemRequirement[] requirements, Item[] carried, int itemCount, IntPredicate noted)
	{
		List<Set<Integer>> groups = new ArrayList<>();
		for (ItemRequirement requirement : requirements)
		{
			if (requirement.fulfilledBy(carried))
			{
				continue;
			}

			List<Item> candidates = new ArrayList<>();
			for (int id = 0; id < itemCount; id++)
			{
				if (requirement.fulfilledBy(id) && !noted.test(id))
				{
					candidates.add(new Item(id, 1));
				}
			}
			if (!requirement.fulfilledBy(withItems(carried, candidates)))
			{
				continue;
			}

			// One way to meet it: keep only the items it can't do without, e.g. one item for "any of these"
			List<Item> picked = new ArrayList<>(candidates);
			for (Item item : candidates)
			{
				picked.remove(item);
				if (!requirement.fulfilledBy(withItems(carried, picked)))
				{
					picked.add(item);
				}
			}

			// Each picked item may be swapped for any item that does the same job, e.g. another charge
			for (Item item : picked)
			{
				List<Item> others = new ArrayList<>(picked);
				others.remove(item);
				Set<Integer> group = new LinkedHashSet<>();
				for (Item candidate : candidates)
				{
					others.add(candidate);
					if (requirement.fulfilledBy(withItems(carried, others)))
					{
						group.add(candidate.getId());
					}
					others.remove(others.size() - 1);
				}
				groups.add(group);
			}
		}
		return groups;
	}

	private static Item[] withItems(Item[] items, List<Item> more)
	{
		Item[] all = Arrays.copyOf(items, items.length + more.size());
		for (int i = 0; i < more.size(); i++)
		{
			all[items.length + i] = more.get(i);
		}
		return all;
	}

	/**
	 * The kill step's item groups that the player neither wears nor carries; Shortest Path looks in the bank.
	 */
	List<Set<Integer>> killItemsNeeded(CrypticClue clue)
	{
		if (BARBARIAN_SPIRIT_STEP.equals(clue.getText()) && barbarianSpiritUp())
		{
			return List.of();
		}
		List<Set<Integer>> needed = new ArrayList<>();
		for (Set<Integer> group : KILL_ITEMS.getOrDefault(clue.getText(), List.of()))
		{
			if (!hasAny(group))
			{
				needed.add(group);
			}
		}
		return needed;
	}

	/**
	 * Called once a game tick: on the barbarian spirit step, restarts the spirit's time while the mangled bones are
	 * carried and counts it down once they are gone.
	 */
	void updateBarbarianSpirit(ClueScroll clue)
	{
		if (!(clue instanceof CrypticClue) || !BARBARIAN_SPIRIT_STEP.equals(((CrypticClue) clue).getText()))
		{
			barbarianSpiritTicksLeft = 0;
		}
		else if (hasAny(MANGLED_BONES))
		{
			barbarianSpiritTicksLeft = BARBARIAN_SPIRIT_TICKS;
		}
		else if (barbarianSpiritTicksLeft > 0)
		{
			barbarianSpiritTicksLeft--;
		}
	}

	/**
	 * The NPCs (ids) the clue step needs killed now: on the barbarian spirit step the barbarians until the bones are
	 * carried, then the spirit.
	 */
	Set<Integer> npcsToKill(ClueScroll clue)
	{
		if (!(clue instanceof CrypticClue))
		{
			return Set.of();
		}
		String text = ((CrypticClue) clue).getText();
		if (BARBARIAN_SPIRIT_STEP.equals(text))
		{
			return hasAny(MANGLED_BONES) || barbarianSpiritUp() ? BARBARIAN_SPIRIT_NPCS : MANGLED_BONES_BARBARIAN_NPCS;
		}
		return KILL_NPCS.getOrDefault(text, Set.of());
	}

	/** Whether the mangled bones were burned less than the spirit's time ago, so the spirit is at the pyre. */
	private boolean barbarianSpiritUp()
	{
		return barbarianSpiritTicksLeft > 0 && !hasAny(MANGLED_BONES);
	}

	private void clearPathIfOurs()
	{
		this.itemsQuery = null;
		this.shownItems = null;
		if (this.currentDests.isEmpty())
		{
			return;
		}
		this.currentDests.clear();
		eventBus.post(new PluginMessage("shortestpath", "clear", new HashMap<>()));
	}

	/**
	 * Paths for this clue, or for the trip back to this STASH unit. A path for something else than the one shown
	 * clears the old one first: a new path alone didn't always replace a route the player never got to the end of.
	 * A new target for the same clue, like the drawers once the key is carried, is sent without a clear.
	 */
	private void pathFor(Object owner, Set<WorldPoint> targets, List<Set<Integer>> requiredItems)
	{
		if (clearsFirst(owner, this.pathOwner, this.currentDests))
		{
			clearPathIfOurs();
		}
		this.pathOwner = owner;
		pathTo(targets, requiredItems);
	}

	/** Whether a path for this owner clears the one shown first: one is shown, and it's for something else. */
	static boolean clearsFirst(Object owner, Object shownOwner, Set<WorldPoint> shownTargets)
	{
		return !shownTargets.isEmpty() && owner != shownOwner;
	}

	/**
	 * Paths to the closest target with all required items, visiting a bank when necessary. When a group holds
	 * several items, Shortest Path is first asked which groups it finds (see {@link #onPluginMessage}).
	 */
	public void pathTo(Set<WorldPoint> targets, List<Set<Integer>> requiredItems)
	{
		if (client.getLocalPlayer() == null || targets == null || targets.isEmpty())
		{
			return;
		}

		this.currentDests = new HashSet<>(targets);
		this.currentRequiredItems = List.copyOf(requiredItems);
		this.shownItems = null;
		this.itemsQuery = null;
		showPath();
	}

	private void showPath()
	{
		if (this.currentRequiredItems.stream().anyMatch(group -> group.size() > 1))
		{
			// The query searches with the settings the path will have
			eventBus.post(new PluginMessage("shortestpath", "path", Map.of("config", configOverride())));
			this.itemsQueryRetries = 0;
			askWhichItemsAreFound();
		}
		else
		{
			sendPath(this.currentRequiredItems);
		}
	}

	/**
	 * Shows the path to the current targets, with these items required there.
	 */
	private void sendPath(List<Set<Integer>> requiredItems)
	{
		if (client.getLocalPlayer() == null)
		{
			return;
		}

		this.shownItems = requiredItems;
		Map<String, Object> data = new HashMap<>();
		data.put("start", client.getLocalPlayer().getWorldLocation());
		data.put("target", targetMaps(this.currentDests, requiredItems));
		data.put("config", configOverride());
		eventBus.post(new PluginMessage("shortestpath", "path", data));
	}

	private Map<String, Object> configOverride()
	{
		// Only the identified steps override avoidWilderness; every other path
		// sends back the user's current setting so a prior override doesn't leak.
		boolean wildernessRequired = this.currentDests.stream().anyMatch(WILDERNESS_REQUIRED_TARGETS::contains);
		String avoidWildernessConfig = configManager.getConfiguration("shortestpath", "avoidWilderness");
		boolean avoidWilderness = avoidWildernessConfig == null || Boolean.parseBoolean(avoidWildernessConfig);

		Map<String, Object> configOverride = new HashMap<>();
		configOverride.put("avoidWilderness", wildernessRequired ? Boolean.FALSE : avoidWilderness);
		return configOverride;
	}

	/**
	 * Asks Shortest Path, without showing a path, which required item groups it finds in the inventory, worn
	 * items or bank. It answers with a "result" message.
	 */
	private void askWhichItemsAreFound()
	{
		if (client.getLocalPlayer() == null)
		{
			this.itemsQuery = null;
			return;
		}

		this.itemsQuery = "shortestclue-items-" + (++this.itemsQueryCount);
		this.itemsQueryTicks = 0;
		this.bankChanged = false;
		Map<String, Object> data = new HashMap<>();
		data.put("id", this.itemsQuery);
		data.put("start", client.getLocalPlayer().getWorldLocation());
		data.put("target", targetMaps(this.currentDests, this.currentRequiredItems));
		eventBus.post(new PluginMessage("shortestpath", "query", data));
	}

	/**
	 * Asks Shortest Path, without showing a path, for the route to the nearest of these targets. It answers with a
	 * "result" message carrying this id.
	 */
	private void askForRoute(String id, Set<WorldPoint> targets)
	{
		if (client.getLocalPlayer() == null)
		{
			return;
		}
		Map<String, Object> data = new HashMap<>();
		data.put("id", id);
		data.put("start", client.getLocalPlayer().getWorldLocation());
		data.put("target", targetMaps(targets, List.of()));
		eventBus.post(new PluginMessage("shortestpath", "query", data));
	}

	@Subscribe
	public void onPluginMessage(PluginMessage event)
	{
		if (!"shortestpath".equals(event.getNamespace()) || !"result".equals(event.getName()))
		{
			return;
		}
		Map<String, Object> data = event.getData();
		if (data != null && hotCold.onResult(data))
		{
			return;
		}
		if (this.itemsQuery == null || data == null || !this.itemsQuery.equals(data.get("id")))
		{
			return;
		}

		// A new Shortest Path path cancels the queries still waiting
		if ("CANCELLED".equals(data.get("reason")) && this.itemsQueryRetries++ < ITEMS_QUERY_RETRIES)
		{
			askWhichItemsAreFound();
			return;
		}

		this.itemsQuery = null;
		Object missing = data.get("missingItems");
		List<Set<Integer>> items = oneItemOfMissingGroups(this.currentRequiredItems,
			missing instanceof Collection ? (Collection<?>) missing : List.of());
		if (!items.equals(this.shownItems))
		{
			sendPath(items);
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		// Asked about again on the next tick when a group was cut to one item, so at most once a tick
		if (event.getContainerId() == InventoryID.BANK)
		{
			this.bankChanged = true;
		}
	}

	/**
	 * The required items with each group Shortest Path found nowhere cut to one item, its lowest id (e.g. "Rune
	 * helm (h1)" for any heraldic rune helm), so Shortest Path's "Not found in inventory or bank" text names one
	 * item instead of every variant. The route stays the same: with an item found nowhere, Shortest Path paths
	 * straight to the target.
	 *
	 * @param missing the groups Shortest Path found nowhere, each a collection of item ids
	 */
	static List<Set<Integer>> oneItemOfMissingGroups(List<Set<Integer>> groups, Collection<?> missing)
	{
		Set<Set<Integer>> missingGroups = new HashSet<>();
		for (Object group : missing)
		{
			if (group instanceof Collection)
			{
				Set<Integer> ids = new HashSet<>();
				for (Object id : (Collection<?>) group)
				{
					if (id instanceof Integer)
					{
						ids.add((Integer) id);
					}
				}
				missingGroups.add(ids);
			}
		}

		List<Set<Integer>> items = new ArrayList<>();
		for (Set<Integer> group : groups)
		{
			items.add(!group.isEmpty() && missingGroups.contains(group) ? Set.of(Collections.min(group)) : group);
		}
		return items;
	}

	private static Set<Map<String, Object>> targetMaps(Set<WorldPoint> targets, List<Set<Integer>> requiredItems)
	{
		Set<Map<String, Object>> targetMaps = new HashSet<>();
		for (WorldPoint target : targets)
		{
			Map<String, Object> targetMap = new HashMap<>();
			targetMap.put("point", target);
			if (!requiredItems.isEmpty())
			{
				targetMap.put("requirements", requiredItems);
			}
			targetMaps.add(targetMap);
		}
		return targetMaps;
	}

	private WorldPoint applyRemap(WorldPoint dest)
	{
		return REMAPPED_DESTINATIONS.getOrDefault(dest, dest);
	}

	/**
	 * Whether the player wears or carries any of these items, as RuneLite's clue plugin last saw them.
	 */
	boolean hasAny(Set<Integer> itemIds)
	{
		return containsAny(clueScrollPlugin.getEquippedItems(), itemIds)
			|| containsAny(clueScrollPlugin.getInventoryItems(), itemIds);
	}

	private boolean inventoryContains(int itemId)
	{
		return containsAny(clueScrollPlugin.getInventoryItems(), Set.of(itemId));
	}

	private static boolean containsAny(Item[] items, Set<Integer> itemIds)
	{
		if (items == null)
		{
			return false;
		}
		for (Item item : items)
		{
			if (itemIds.contains(item.getId()))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * The clue's key step while its key isn't carried yet, else null.
	 */
	private KeyStep keyStepToGet(ClueScroll clue)
	{
		if (!(clue instanceof CrypticClue))
		{
			return null;
		}
		KeyStep keyStep = KEY_STEPS.get(((CrypticClue) clue).getText());
		return keyStep != null && !inventoryContains(keyStep.keyItemId) ? keyStep : null;
	}

	/**
	 * The tiles where a key is on the world map; none when no key is shown.
	 */
	public Set<WorldPoint> keyMapLocations()
	{
		return keyOnMap == null || keyOnMap == CHICKEN_KEY_STEP ? Set.of() : keyOnMap.npcLocations;
	}

	/**
	 * Puts the key on the world map where the NPCs that drop it are, or takes it off (null). The points are only
	 * rebuilt when the step changes, so they don't flicker at the map's edge.
	 */
	private void showKeyOnMap(KeyStep keyStep)
	{
		if (keyStep == keyOnMap)
		{
			return;
		}
		keyOnMap = keyStep;
		worldMapPointManager.removeIf(KeyMapPoint.class::isInstance);
		if (keyStep != null && keyStep != CHICKEN_KEY_STEP)
		{
			BufferedImage keyImage = itemManager.getImage(keyStep.keyItemId);
			for (WorldPoint npcLocation : keyStep.npcLocations)
			{
				worldMapPointManager.add(new KeyMapPoint(npcLocation, keyImage, keyStep.npcLocations.size() == 1));
			}
		}
	}

	public Set<WorldPoint> computeDestinations(ClueScroll clue)
	{
		Set<WorldPoint> newDests = new HashSet<>();
		HotColdPlanner.Plan feel = clue instanceof HotColdClue ? hotCold.plan() : null;
		if (feel != null && feel.feelAt != null)
		{
			// The tile to feel the strange device on next; once no reading clears enough, the spots still possible
			newDests.add(feel.feelAt);
			return newDests;
		}
		if (clue instanceof HotColdClue)
		{
			// The spots still possible, those in the Wilderness only when every one left is there
			for (WorldPoint wp : HotColdPlanner.outsideWildernessFirst(Arrays.asList(
				((HotColdClue)clue).getLocations(clueScrollPlugin))))
			{
				if (wp != null)
				{
					newDests.add(applyRemap(wp));
				}
			}
		}
		else if (clue instanceof LocationsClueScroll)
		{
			for (WorldPoint wp : ((LocationsClueScroll)clue).getLocations(clueScrollPlugin))
			{
				if (wp != null)
				{
					newDests.add(applyRemap(wp));
				}
			}
		}
		else if (clue instanceof LocationClueScroll)
		{
			WorldPoint wp = ((LocationClueScroll)clue).getLocation(clueScrollPlugin);
			if (wp != null)
			{
				newDests.add(applyRemap(wp));
			}
		}
		if (clue instanceof CrypticClue && newDests.isEmpty())
		{
			String text = ((CrypticClue)clue).getText();
			if (BARBARIAN_SPIRIT_STEP.equals(text))
			{
				// Bones first; once they are in the inventory, the pyre sites, where the spirit appears when they burn
				newDests.addAll(hasAny(MANGLED_BONES) || barbarianSpiritUp() ? PYRE_SITES : MANGLED_BONES_BARBARIANS);
			}
			else
			{
				newDests.addAll(KILL_LOCATIONS.getOrDefault(text, Set.of()));
			}
		}
		KeyStep keyStep = keyStepToGet(clue);
		if (keyStep != null)
		{
			// Get the key first; once it is picked up, the path goes on to the chest
			newDests.clear();
			newDests.addAll(keyStep.npcLocations);
		}
		if (clue instanceof FaloTheBardClue) {
			newDests.add(FALO_THE_BARD_LOCATION);
		}
		if (clue instanceof SkillChallengeClue) {
			if (((SkillChallengeClue)clue).getNpcs(clueScrollPlugin)[0].equals("Sherlock"))
			{
				newDests.add(SHERLOCK_LOCATION);
			}
			else
			{
				newDests.add(CHARLIE_THE_TRAMP_LOCATION);
			}
		}
		return newDests;
	}
}
