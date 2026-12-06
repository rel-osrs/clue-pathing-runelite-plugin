package com.shortestclue;

import com.shortestclue.debug.ShortestClueDebugPlugin;
import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

/**
 * Starts RuneLite with Shortest Clue and the Shortest Clue Debug plugin (its test tools, src/test only) built in.
 * See docs/TESTING.md.
 */
public class ShortestCluePluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(ShortestCluePlugin.class, ShortestClueDebugPlugin.class);
		RuneLite.main(args);
	}
}
