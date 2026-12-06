package com.shortestclue;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup("shortestclue")
public interface ShortestClueConfig extends Config
{
	@ConfigSection(
		name = "Debug",
		description = "Settings for testing and debugging clue pathing",
		position = 10
	)
	String debugSection = "debug";

	@ConfigItem(
		keyName = "showDebugPanel",
		name = "Show debug clue picker",
		description = "Adds a sidebar panel that makes any clue<br>"
			+ "the active one, for testing paths.",
		position = 0,
		section = debugSection
	)
	default boolean showDebugPanel()
	{
		return false;
	}

	@ConfigItem(
		keyName = "showDebugMapIcons",
		name = "Show clue icons on world map",
		description = "While the debug picker is open, shows each<br>"
			+ "clue in its list on the world map. Click an<br>"
			+ "icon to make that clue the active one.",
		position = 1,
		section = debugSection
	)
	default boolean showDebugMapIcons()
	{
		return false;
	}

	@ConfigItem(
		keyName = "clearPathOnClueLost",
		name = "Clear path when clue lost",
		description = "Clears the path when the clue is gone<br>"
			+ "(banked, or the step is done).",
		position = 0
	)
	default boolean clearPathOnClueLost()
	{
		return true;
	}

	@ConfigItem(
		keyName = "requireItems",
		name = "Require items",
		description = "Asks Shortest Path to bring the step's items,<br>"
			+ "with a bank stop when needed.",
		position = 1
	)
	default boolean requireItems()
	{
		return true;
	}

	@ConfigItem(
		keyName = "remindStashPutBack",
		name = "Remind to put STASH items back",
		description = "After you take an emote clue's items out of its<br>"
			+ "STASH unit, paths back to put them away.<br>"
			+ "Teleporting, going far or a new clue skips it.",
		position = 2
	)
	default boolean remindStashPutBack()
	{
		return true;
	}

	@ConfigItem(
		keyName = "askStashCheck",
		name = "Ask to check STASH units",
		description = "Shows a box asking you to read the STASH<br>"
			+ "chart (or Watson's noticeboard) when it isn't<br>"
			+ "known whether a STASH unit holds the items.<br>"
			+ "Needs Require items.",
		position = 3
	)
	default boolean askStashCheck()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "highlightColor",
		name = "Highlight color",
		description = "Color of the outlines on monsters to kill and<br>"
			+ "on the STASH unit to visit.",
		position = 4
	)
	default Color highlightColor()
	{
		return new Color(0, 200, 255);
	}

	@ConfigItem(
		keyName = "hotColdHelp",
		name = "Hot/cold clue help",
		description = "On hot/cold clues, marks where to feel the<br>"
			+ "strange device next. Off: the path goes to<br>"
			+ "the nearest spot still possible.",
		position = 5
	)
	default boolean hotColdHelp()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "feelTileColor",
		name = "Feel tile color",
		description = "Color of the hot/cold Feel tile.",
		position = 6
	)
	default Color feelTileColor()
	{
		return new Color(0, 200, 255);
	}

	@Range(min = 1, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "feelMinCleared",
		name = "Feel when it clears at least",
		description = "Suggests a tile or teleport to feel on only if<br>"
			+ "it should rule out at least this share of the<br>"
			+ "spots left. Otherwise the path goes to the<br>"
			+ "nearest spot.",
		position = 7
	)
	default int feelMinCleared()
	{
		return 10;
	}
}
