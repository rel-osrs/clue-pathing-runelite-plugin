package com.shortestclue.debug;

import com.google.inject.Provides;
import com.shortestclue.ActivityLog;
import com.shortestclue.ShortestCluePlugin;
import com.shortestclue.TestHooks;
import com.shortestclue.TestTools;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapOverlay;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;

/**
 * Test tools for Shortest Clue, in src/test only: never in the plugin jar, so never on the Plugin Hub. The test
 * launcher ({@code ShortestCluePluginTest}) starts it next to Shortest Clue. It adds the debug clue picker, its world
 * map icons, the test tools panel and the activity log (see docs/TESTING.md), and reaches into Shortest Clue and
 * RuneLite's clue plugin by reflection, so Shortest Clue itself has no debug code.
 */
@PluginDescriptor(
	name = "Shortest Clue Debug",
	description = "Test tools for Shortest Clue: a clue picker, test cases, pretend items, STASH units and hot/cold clues",
	tags = {"clue", "debug", "test"}
)
public class ShortestClueDebugPlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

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
	private PluginManager pluginManager;

	@Inject
	private EventBus eventBus;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ShortestClueDebugConfig config;

	private DebugClueController controller;
	private TestHooks hooks;
	private ActivityLog activityLog;

	@Provides
	ShortestClueDebugConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ShortestClueDebugConfig.class);
	}

	@Override
	protected void startUp()
	{
		// A plugin dependency only gives a plugin's services, so both plugins are found among the loaded ones
		ShortestCluePlugin shortestClue = find(ShortestCluePlugin.class);
		ClueScrollPlugin clueScrollPlugin = find(ClueScrollPlugin.class);

		TestTools tools = new TestTools(shortestClue, clueScrollPlugin, client, itemManager, configManager,
			() -> controller == null ? null : controller.getFakeClue());
		controller = new DebugClueController(shortestClue, clueScrollPlugin, client, config, clientToolbar, clientThread,
			itemManager, worldMapPointManager, overlayManager, worldMapOverlay, mouseManager, tools);
		controller.start();

		hooks = new TestHooks(shortestClue, clueScrollPlugin, client);
		clientThread.invoke(hooks::install);
		eventBus.register(hooks);

		activityLog = new ActivityLog(client);
		activityLog.status = tools::status;
		activityLog.allSettings = tools::allSettings;
		eventBus.register(activityLog);
	}

	@Override
	protected void shutDown()
	{
		eventBus.unregister(activityLog);
		activityLog = null;
		eventBus.unregister(hooks);
		final TestHooks installed = hooks;
		clientThread.invoke(installed::uninstall);
		hooks = null;
		controller.shutdown();
		controller = null;
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		controller.onGameTick();
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (ShortestClueDebugConfig.GROUP.equals(event.getGroup()))
		{
			controller.handleConfigChanged(event.getKey());
		}
	}

	private <T> T find(Class<T> type)
	{
		return pluginManager.getPlugins().stream()
			.filter(type::isInstance)
			.map(type::cast)
			.findFirst()
			.orElseThrow(() -> new IllegalStateException(type.getSimpleName() + " is not loaded"));
	}
}
