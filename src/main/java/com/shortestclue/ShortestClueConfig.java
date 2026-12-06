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
		description = "Adds a sidebar panel that lets you force any clue to be treated as the active clue, for testing path integration.",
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
		description = "While the debug picker is open, draws an icon on the world map at each currently filtered clue destination. Clicking an icon sets that clue as the active fake clue.",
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
		description = "Clears the displayed path when the active clue disappears (e.g. the clue scroll is stored or the step is completed).",
		position = 0
	)
	default boolean clearPathOnClueLost()
	{
		return true;
	}

	@ConfigItem(
		keyName = "requireItems",
		name = "Require items",
		description = "Asks Shortest Path to bring items needed for the clue step, visiting a bank when necessary.",
		position = 1
	)
	default boolean requireItems()
	{
		return true;
	}

	@ConfigItem(
		keyName = "remindStashPutBack",
		name = "Remind to put STASH items back",
		description = "After taking an emote clue's items out of its STASH unit, paths back to the unit once the step is done. Going far away, teleporting, reading or picking up a clue skips it.",
		position = 2
	)
	default boolean remindStashPutBack()
	{
		return true;
	}

	@ConfigItem(
		keyName = "askStashCheck",
		name = "Ask to check STASH units",
		description = "With Require items on, shows a box asking you to read Watson's noticeboard or the S.T.A.S.H chart"
			+ " when it isn't known whether an emote clue's STASH unit holds its items.",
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
		description = "The color of the outlines on the monsters a kill step needs and on the STASH unit to visit, and of the STASH unit's text.",
		position = 4
	)
	default Color highlightColor()
	{
		return new Color(0, 200, 255);
	}

	@ConfigItem(
		keyName = "hotColdHelp",
		name = "Hot/cold clue help",
		description = "On hot/cold clues, marks where to feel the strange device next (a tile nearby or a teleport's"
			+ " landing). Off: the path goes to the nearest spot still possible.",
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
		description = "The color of the tile marked \"Feel\" on a hot/cold clue: where to feel the strange device next.",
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
		description = "On a hot/cold clue, a tile or teleport is suggested for feeling the strange device when a reading"
			+ " there is expected to rule out at least this share of the spots still possible. Otherwise the path goes"
			+ " to the nearest spot.",
		position = 7
	)
	default int feelMinCleared()
	{
		return 10;
	}
}
