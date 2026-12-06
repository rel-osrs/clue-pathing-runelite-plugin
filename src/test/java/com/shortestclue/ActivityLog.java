package com.shortestclue;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Map;
import java.util.function.Supplier;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.events.GameTick;
import net.runelite.client.RuneLite;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PluginMessage;

/**
 * Test tools only (src/test, never in the plugin jar, see docs/TESTING.md): writes what Shortest Clue does to
 * {@code .runelite/shortest-clue-activity.log} (its status whenever it changes, what it would do under every setting,
 * every message to and from Shortest Path, setting changes), so a clue done in game can be checked afterwards.
 */
public class ActivityLog
{
	static final File FILE = new File(RuneLite.RUNELITE_DIR, "shortest-clue-activity.log");

	private final Client client;
	private String lastStatus;
	private String lastAll;

	/** Shortest Clue's status text. */
	public Supplier<String> status;

	/** What Shortest Clue would do under every combination of its three settings. */
	public Supplier<String> allSettings;

	@Inject
	public ActivityLog(Client client)
	{
		this.client = client;
	}

	private synchronized void log(String text)
	{
		try (PrintWriter out = new PrintWriter(new FileWriter(FILE, true)))
		{
			out.println(LocalTime.now().truncatedTo(ChronoUnit.MILLIS) + " tick " + client.getTickCount() + "  " + text);
		}
		catch (IOException e)
		{
			// A line that can't be written is skipped
		}
	}

	@Subscribe
	public void onGameTick(final GameTick event)
	{
		String now = status == null ? null : status.get();
		if (now != null && !now.equals(lastStatus))
		{
			lastStatus = now;
			log("STATUS\n    " + now.replace("\n", "\n    "));
		}
		String all = allSettings == null ? null : allSettings.get();
		if (all != null && !all.equals(lastAll))
		{
			lastAll = all;
			log("ALL 8 SETTINGS\n    " + all.replace("\n", "\n    "));
		}
	}

	@Subscribe
	public void onPluginMessage(final PluginMessage event)
	{
		if (!"shortestpath".equals(event.getNamespace()) && !"shortestclue".equals(event.getNamespace()))
		{
			return;
		}
		StringBuilder text = new StringBuilder("MESSAGE " + event.getNamespace() + " " + event.getName());
		for (Map.Entry<String, Object> entry : event.getData().entrySet())
		{
			Object value = entry.getValue();
			String shown = value instanceof Collection ? ((Collection<?>) value).size() + " " + value : String.valueOf(value);
			if (shown.length() > 400)
			{
				shown = shown.substring(0, 400) + "...";
			}
			text.append("\n    ").append(entry.getKey()).append(" = ").append(shown);
		}
		log(text.toString());
	}

	@Subscribe
	public void onConfigChanged(final ConfigChanged event)
	{
		if ("shortestclue".equals(event.getGroup()) || "shortestpath".equals(event.getGroup()))
		{
			log("SETTING " + event.getGroup() + "." + event.getKey() + " = " + event.getNewValue());
		}
	}
}
