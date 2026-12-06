package com.shortestclue;

import java.util.Set;
import java.util.function.Function;
import javax.inject.Inject;
import net.runelite.api.NPC;
import net.runelite.client.game.npcoverlay.HighlightedNpc;
import net.runelite.client.game.npcoverlay.NpcOverlayService;

/**
 * Outlines the monsters a kill step needs killed.
 */
class KillOutlines
{
	private final NpcOverlayService npcOverlayService;
	private final ShortestClueConfig config;
	private final Function<NPC, HighlightedNpc> highlighter = this::highlight;

	/** The NPC ids to outline; empty when none. */
	private volatile Set<Integer> npcIds = Set.of();

	@Inject
	KillOutlines(NpcOverlayService npcOverlayService, ShortestClueConfig config)
	{
		this.npcOverlayService = npcOverlayService;
		this.config = config;
	}

	/** Redraws the outlines, e.g. in a new color. */
	void rebuild()
	{
		npcOverlayService.rebuild();
	}

	void startUp()
	{
		npcOverlayService.registerHighlighter(highlighter);
	}

	void shutDown()
	{
		npcIds = Set.of();
		npcOverlayService.unregisterHighlighter(highlighter);
	}

	/**
	 * Outlines these NPCs (by id) instead of the ones before; the outlines are only rebuilt when the ids change.
	 */
	void show(Set<Integer> ids)
	{
		if (ids.equals(npcIds))
		{
			return;
		}
		npcIds = ids;
		npcOverlayService.rebuild();
	}

	private HighlightedNpc highlight(NPC npc)
	{
		if (!npcIds.contains(npc.getId()))
		{
			return null;
		}
		return HighlightedNpc.builder()
			.npc(npc)
			.highlightColor(config.highlightColor())
			.outline(true)
			.build();
	}
}
