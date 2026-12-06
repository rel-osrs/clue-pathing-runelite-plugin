package com.shortestclue.debug;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

/**
 * Settings of the Shortest Clue Debug plugin (src/test, never in the plugin jar).
 */
@ConfigGroup(ShortestClueDebugConfig.GROUP)
public interface ShortestClueDebugConfig extends Config
{
	String GROUP = "shortestcluedebug";

	@ConfigItem(
		keyName = "showMapIcons",
		name = "Show clue icons on world map",
		description = "Shows each clue in the picker's list on<br>"
			+ "the world map. Click an icon to make that<br>"
			+ "clue the active one.",
		position = 0
	)
	default boolean showMapIcons()
	{
		return false;
	}

	@ConfigItem(
		keyName = "showTestTools",
		name = "Show test tools panel",
		description = "Adds the grey TEST TOOLS sidebar panel:<br>"
			+ "test cases, pretend items, STASH units and<br>"
			+ "hot/cold clues, and the activity log.",
		position = 1
	)
	default boolean showTestTools()
	{
		return true;
	}
}
