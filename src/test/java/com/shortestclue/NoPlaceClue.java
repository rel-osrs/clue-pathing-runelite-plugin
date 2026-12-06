package com.shortestclue;

import java.awt.Graphics2D;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import net.runelite.client.plugins.cluescrolls.clues.ClueScroll;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;

/**
 * Test tools only (src/test, never in the plugin jar): a clue step with no known place, to check what Shortest Clue
 * does with a step it can't locate.
 */
public class NoPlaceClue extends ClueScroll
{
	public static final NoPlaceClue INSTANCE = new NoPlaceClue();

	private NoPlaceClue()
	{
	}

	@Override
	public void makeOverlayHint(PanelComponent panelComponent, ClueScrollPlugin plugin)
	{
		panelComponent.getChildren().add(LineComponent.builder().left("Test clue with no place").build());
	}

	@Override
	public void makeWorldOverlayHint(Graphics2D graphics, ClueScrollPlugin plugin)
	{
	}
}
