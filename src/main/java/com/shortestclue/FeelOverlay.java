package com.shortestclue;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/**
 * Marks the tile to feel a hot/cold clue's strange device on, with "Feel" written on it.
 */
class FeelOverlay extends Overlay
{
	static final String TEXT = "Feel";

	private final Client client;
	private final HotColdHelper hotCold;
	private final ShortestClueConfig config;

	@Inject
	FeelOverlay(Client client, HotColdHelper hotCold, ShortestClueConfig config)
	{
		this.client = client;
		this.hotCold = hotCold;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		WorldPoint tile = hotCold.feelTile();
		WorldView view = client.getTopLevelWorldView();
		if (tile == null || view == null || tile.getPlane() != view.getPlane())
		{
			return null;
		}
		LocalPoint local = LocalPoint.fromWorld(view, tile);
		if (local == null)
		{
			return null;
		}
		Color color = config.feelTileColor();
		Polygon polygon = Perspective.getCanvasTilePoly(client, local);
		if (polygon != null)
		{
			OverlayUtil.renderPolygon(graphics, polygon, color);
		}
		Point text = Perspective.getCanvasTextLocation(client, graphics, local, TEXT, 0);
		if (text != null)
		{
			OverlayUtil.renderTextLocation(graphics, text, TEXT, color);
		}
		return null;
	}
}
