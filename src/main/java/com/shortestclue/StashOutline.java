package com.shortestclue;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.GameState;
import net.runelite.api.Point;
import net.runelite.api.TileObject;
import net.runelite.api.events.DecorativeObjectDespawned;
import net.runelite.api.events.DecorativeObjectSpawned;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GroundObjectDespawned;
import net.runelite.api.events.GroundObjectSpawned;
import net.runelite.api.events.WallObjectDespawned;
import net.runelite.api.events.WallObjectSpawned;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.cluescrolls.clues.emote.STASHUnit;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;

/**
 * Outlines the STASH unit to take the emote clue's items out of, or to put the last clue's items back in.
 * Client thread.
 */
class StashOutline extends Overlay
{
	private static final int OUTLINE_WIDTH = 2;
	/** How high above the unit's base its text sits. */
	private static final int TEXT_HEIGHT = 150;
	static final String PUT_AWAY = "Put away";
	static final String TAKE_OUT = "Take out";

	private final ModelOutlineRenderer modelOutlineRenderer;
	private final ShortestClueConfig config;

	/** The STASH units in the scene, by object id. */
	private final Map<Integer, TileObject> units = new HashMap<>();

	/** The unit to outline, or null. */
	private STASHUnit unit;
	/** The text above it. */
	private String text;

	@Inject
	StashOutline(ModelOutlineRenderer modelOutlineRenderer, ShortestClueConfig config)
	{
		this.modelOutlineRenderer = modelOutlineRenderer;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	/** Outlines this unit from now on, with this text above it, or none (null). */
	void show(STASHUnit unit, String text)
	{
		this.unit = unit;
		this.text = text;
	}

	void clear()
	{
		unit = null;
		units.clear();
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		TileObject object = unit == null ? null : units.get(unit.getObjectId());
		if (object != null)
		{
			Color color = config.highlightColor();
			modelOutlineRenderer.drawOutline(object, OUTLINE_WIDTH, color, 0);
			Point textPoint = text == null ? null : object.getCanvasTextLocation(graphics, text, TEXT_HEIGHT);
			if (textPoint != null)
			{
				OverlayUtil.renderTextLocation(graphics, textPoint, text, color);
			}
		}
		return null;
	}

	@Subscribe
	public void onGameStateChanged(final GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOADING)
		{
			units.clear();
		}
	}

	@Subscribe
	public void onGameObjectSpawned(final GameObjectSpawned event)
	{
		spawned(event.getGameObject());
	}

	@Subscribe
	public void onGameObjectDespawned(final GameObjectDespawned event)
	{
		despawned(event.getGameObject());
	}

	@Subscribe
	public void onWallObjectSpawned(final WallObjectSpawned event)
	{
		spawned(event.getWallObject());
	}

	@Subscribe
	public void onWallObjectDespawned(final WallObjectDespawned event)
	{
		despawned(event.getWallObject());
	}

	@Subscribe
	public void onDecorativeObjectSpawned(final DecorativeObjectSpawned event)
	{
		spawned(event.getDecorativeObject());
	}

	@Subscribe
	public void onDecorativeObjectDespawned(final DecorativeObjectDespawned event)
	{
		despawned(event.getDecorativeObject());
	}

	@Subscribe
	public void onGroundObjectSpawned(final GroundObjectSpawned event)
	{
		spawned(event.getGroundObject());
	}

	@Subscribe
	public void onGroundObjectDespawned(final GroundObjectDespawned event)
	{
		despawned(event.getGroundObject());
	}

	private void spawned(TileObject object)
	{
		if (StashUnits.unit(object.getId()) != null)
		{
			units.put(object.getId(), object);
		}
	}

	private void despawned(TileObject object)
	{
		units.remove(object.getId(), object);
	}
}
