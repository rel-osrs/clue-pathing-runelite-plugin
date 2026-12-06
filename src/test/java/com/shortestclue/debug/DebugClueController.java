package com.shortestclue.debug;

import com.shortestclue.ShortestCluePlugin;
import com.shortestclue.TestTools;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapOverlay;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.util.ImageUtil;

/**
 * Owns the debug features of the Shortest Clue Debug plugin: the clue picker sidebar panel, the picked ("fake")
 * clue, the tier-coloured world map icons and their click handling, and the test tools panel.
 *
 * <p>The picked clue goes to RuneLite's clue plugin, as if it had been read, so Shortest Clue (which reads its clue
 * from there) needs no hook for it. Reading or picking up a real clue replaces it there, which drops the picked one.
 */
public class DebugClueController
{
	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(DebugClueController.class);

	private final ShortestCluePlugin plugin;
	private final ClueScrollPlugin clueScrollPlugin;
	private final Client client;
	private final ShortestClueDebugConfig config;
	private final ClientToolbar clientToolbar;
	private final ClientThread clientThread;
	private final ItemManager itemManager;
	private final WorldMapPointManager worldMapPointManager;
	private final OverlayManager overlayManager;
	private final WorldMapOverlay worldMapOverlay;
	private final MouseManager mouseManager;
	private final TestTools tools;

	/** The picked clue; client thread. */
	private volatile ClueScroll fakeClue;
	/** The clue RuneLite's clue plugin held before a clue was picked, given back when the pick is undone. */
	private ClueScroll realBeforePick;

	private List<CluePickerPanel.ClueEntry> entries;
	private NavigationButton navButton;
	private CluePickerPanel cluePanel;
	private NavigationButton testNavButton;
	private TestToolsPanel testPanel;
	private ClueMapOverlay clueMapOverlay;
	private ClueScroll mapPointsClue;
	private Set<WorldPoint> mapPointsDests = Set.of();

	private volatile List<CluePickerPanel.ClueEntry> visibleEntries = new ArrayList<>();

	DebugClueController(ShortestCluePlugin plugin, ClueScrollPlugin clueScrollPlugin, Client client,
		ShortestClueDebugConfig config, ClientToolbar clientToolbar, ClientThread clientThread, ItemManager itemManager,
		WorldMapPointManager worldMapPointManager, OverlayManager overlayManager, WorldMapOverlay worldMapOverlay,
		MouseManager mouseManager, TestTools tools)
	{
		this.plugin = plugin;
		this.clueScrollPlugin = clueScrollPlugin;
		this.client = client;
		this.config = config;
		this.clientToolbar = clientToolbar;
		this.clientThread = clientThread;
		this.itemManager = itemManager;
		this.worldMapPointManager = worldMapPointManager;
		this.overlayManager = overlayManager;
		this.worldMapOverlay = worldMapOverlay;
		this.mouseManager = mouseManager;
		this.tools = tools;
	}

	/** Adds the picker panel (and the test tools panel when wanted) and the world map icons when wanted. */
	void start()
	{
		// Resolving clue destinations reads varbits and must happen on the client thread, then the Swing panels are
		// built back on the EDT. RuneLite may start this plugin before Shortest Clue: until Shortest Clue has
		// started, it can't resolve them, so this waits (tick by tick)
		this.clientThread.invoke(() ->
		{
			if (!this.tools.shortestClueStarted())
			{
				return false;
			}
			final List<CluePickerPanel.ClueEntry> list = ClueDebugInfo.buildClueEntries(this.clueScrollPlugin,
				this.plugin::computeDestinations);
			SwingUtilities.invokeLater(() ->
			{
				this.entries = list;
				this.cluePanel = new CluePickerPanel(list, this::setFakeClue, () -> setFakeClue(null), this::onPanelFilterChange);
				this.navButton = NavigationButton.builder()
					.icon(icon())
					.tooltip("Shortest Clue debug")
					.panel(this.cluePanel)
					.priority(100)
					.build();
				this.clientToolbar.addNavigation(this.navButton);
				updateTestPanel();
			});
			return true;
		});
		updateMapOverlay();
	}

	void shutdown()
	{
		setFakeClue(null);
		SwingUtilities.invokeLater(() ->
		{
			if (this.navButton != null)
			{
				this.clientToolbar.removeNavigation(this.navButton);
				this.navButton = null;
			}
			this.cluePanel = null;
			removeTestPanel();
		});
		this.clientThread.invoke(this::clearFakeClueMapPoints);
		if (this.clueMapOverlay != null)
		{
			overlayManager.remove(this.clueMapOverlay);
			mouseManager.unregisterMouseListener(this.clueMapOverlay);
			this.clueMapOverlay = null;
		}
	}

	void handleConfigChanged(String key)
	{
		if (key.equals("showMapIcons"))
		{
			updateMapOverlay();
		}
		else if (key.equals("showTestTools"))
		{
			SwingUtilities.invokeLater(this::updateTestPanel);
		}
	}

	/** EDT. */
	private void updateTestPanel()
	{
		if (this.entries == null)
		{
			return;
		}
		if (config.showTestTools() && this.testNavButton == null)
		{
			this.testPanel = new TestToolsPanel(this.clientThread, this.tools, this.entries, this::setFakeClue, this::getFakeClue);
			this.testNavButton = NavigationButton.builder()
				.icon(ImageUtil.grayscaleImage(icon()))
				.tooltip("Shortest Clue TEST TOOLS")
				.panel(this.testPanel)
				.priority(101)
				.build();
			this.clientToolbar.addNavigation(this.testNavButton);
		}
		else if (!config.showTestTools())
		{
			removeTestPanel();
		}
	}

	/** EDT. */
	private void removeTestPanel()
	{
		if (this.testNavButton != null)
		{
			this.testPanel.stop();
			this.clientToolbar.removeNavigation(this.testNavButton);
			this.testNavButton = null;
			this.testPanel = null;
		}
	}

	private static BufferedImage icon()
	{
		return ImageUtil.loadImageResource(DebugClueController.class, "panel_icon.png");
	}

	/** Makes this clue the active one (null: back to the real clue). Any thread. */
	void setFakeClue(ClueScroll clue)
	{
		this.clientThread.invoke(() -> pick(clue));
	}

	/** Client thread. */
	private void pick(ClueScroll clue)
	{
		if (clue != null)
		{
			if (this.fakeClue == null)
			{
				this.realBeforePick = this.clueScrollPlugin.getClue();
			}
			this.fakeClue = clue;
			TestTools.holdClue(this.clueScrollPlugin, clue, false);
		}
		else if (this.fakeClue != null)
		{
			// Still the picked clue in RuneLite's clue plugin: the real one it held before comes back
			if (this.clueScrollPlugin.getClue() == this.fakeClue)
			{
				TestTools.holdClue(this.clueScrollPlugin, this.realBeforePick, false);
			}
			this.fakeClue = null;
			this.realBeforePick = null;
		}
		showPick();
	}

	private void showPick()
	{
		final CluePickerPanel panel = this.cluePanel;
		final ClueScroll clue = this.fakeClue;
		if (panel != null)
		{
			SwingUtilities.invokeLater(() -> panel.setFakeClue(clue));
		}
	}

	ClueScroll getFakeClue()
	{
		return this.fakeClue;
	}

	/**
	 * Each tick: drops the picked clue once RuneLite's clue plugin holds another (a real clue read or picked up), and
	 * marks the active clue's places on the world map. Client thread.
	 */
	void onGameTick()
	{
		if (!this.tools.shortestClueStarted())
		{
			return;
		}
		ClueScroll active = this.clueScrollPlugin.getClue();
		if (this.fakeClue != null && active != this.fakeClue)
		{
			this.fakeClue = null;
			this.realBeforePick = null;
			showPick();
		}
		updateFakeClueMapPoints(active);
	}

	List<CluePickerPanel.ClueEntry> getVisibleEntries()
	{
		return this.visibleEntries;
	}

	void onPanelFilterChange(List<CluePickerPanel.ClueEntry> entries)
	{
		this.visibleEntries = new ArrayList<>(entries);
	}

	private void updateMapOverlay()
	{
		boolean wanted = config.showMapIcons();
		if (wanted && this.clueMapOverlay == null)
		{
			this.clueMapOverlay = new ClueMapOverlay(this, client, worldMapOverlay);
			overlayManager.add(this.clueMapOverlay);
			mouseManager.registerMouseListener(this.clueMapOverlay);
		}
		else if (!wanted && this.clueMapOverlay != null)
		{
			overlayManager.remove(this.clueMapOverlay);
			mouseManager.unregisterMouseListener(this.clueMapOverlay);
			this.clueMapOverlay = null;
		}
	}

	private void updateFakeClueMapPoints(ClueScroll clue)
	{
		if (clue == null)
		{
			clearFakeClueMapPoints();
			return;
		}

		final Set<WorldPoint> dests;
		try
		{
			// Where the key is on the map, the key alone marks the place
			Set<WorldPoint> places = new HashSet<>(plugin.computeDestinations(clue));
			places.removeAll(TestTools.keyMapLocations(plugin));
			dests = places;
		}
		catch (Exception e)
		{
			log.warn("Failed to resolve destinations for clue {}", clue.getClass().getSimpleName(), e);
			clearFakeClueMapPoints();
			return;
		}

		// A new point starts unsnapped, so rebuilding them every tick made icons at the map's edge flash the arrow
		// image for a frame; rebuild only when something changed
		if (clue == this.mapPointsClue && dests.equals(this.mapPointsDests))
		{
			return;
		}
		clearFakeClueMapPoints();
		this.mapPointsClue = clue;
		this.mapPointsDests = dests;
		if (dests.isEmpty())
		{
			return;
		}

		String tooltip = ClueDebugInfo.describeClue(clue, dests, this.clueScrollPlugin);
		for (WorldPoint dest : dests)
		{
			worldMapPointManager.add(new FakeClueWorldMapPoint(dest,
				ClueIcons.fakeClueIcon(itemManager), ClueIcons.clueScrollIcon(itemManager), tooltip));
		}
	}

	private void clearFakeClueMapPoints()
	{
		worldMapPointManager.removeIf(FakeClueWorldMapPoint.class::isInstance);
		this.mapPointsClue = null;
		this.mapPointsDests = Set.of();
	}
}
