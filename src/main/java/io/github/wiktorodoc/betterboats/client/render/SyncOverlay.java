package io.github.wiktorodoc.betterboats.client.render;

import io.github.wiktorodoc.betterboats.client.BetterBoatsConfig;
import io.github.wiktorodoc.betterboats.client.track.BoatTrack;
import io.github.wiktorodoc.betterboats.client.track.BoatTracker;
import io.github.wiktorodoc.betterboats.client.track.OwnBoatTrack;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * Live numbers while you drive, averaged over the last 3 seconds.
 *
 * <p>On the right, as the left has the debug screen and most info mods. Normally in the top corner, below effect icons.
 * Debug text can fill the top of both sides, so while there is any, it's drawn above the hotbar's height instead, on
 * top of that text.
 */
public final class SyncOverlay {
	private static final int MARGIN = 4;
	private static final int HOTBAR_CLEARANCE = 50;
	private static final int BENEFICIAL_EFFECTS_BOTTOM = 25;
	private static final int HARMFUL_EFFECTS_BOTTOM = 51;
	private static final int PADDING = 3;
	private static final int BACKGROUND = 0x90000000;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int VANILLA_COLOR = 0xFFFF7070;
	private static final int PREDICTED_COLOR = 0xFF70B8FF;

	private SyncOverlay() {
	}

	/** Part of the HUD. */
	public static void extract(GuiGraphicsExtractor graphics) {
		Minecraft client = Minecraft.getInstance();
		if (!isDebugTextShown(client)) {
			draw(client, graphics, MARGIN + effectIconsBottom(client), false);
		}
	}

	/** Runs after the debug text, to be on top of it. */
	public static void extractAboveDebug(GuiGraphicsExtractor graphics) {
		Minecraft client = Minecraft.getInstance();
		// Unlike the HUD this is also drawn over screens
		if (isDebugTextShown(client) && client.gui.screen() == null) {
			graphics.nextStratum();
			draw(client, graphics, graphics.guiHeight() - HOTBAR_CLEARANCE, true);
		}
	}

	private static boolean isDebugTextShown(Minecraft client) {
		return client.debugEntries.isOverlayVisible() || !client.debugEntries.getCurrentlyEnabled().isEmpty();
	}

	private static int effectIconsBottom(Minecraft client) {
		int bottom = 0;
		if (client.player != null) {
			for (MobEffectInstance effect : client.player.getActiveEffects()) {
				if (effect.showIcon()) {
					bottom = Math.max(bottom, effect.getEffect().value().isBeneficial() ? BENEFICIAL_EFFECTS_BOTTOM : HARMFUL_EFFECTS_BOTTOM);
				}
			}
		}
		return bottom;
	}

	/** @param edge the box's top, or its bottom if {@code upwards} */
	private static void draw(Minecraft client, GuiGraphicsExtractor graphics, int edge, boolean upwards) {
		if (!BetterBoatsConfig.get().overlay || client.gui.hud.isHidden()) {
			return;
		}
		BoatTrack track = BoatTracker.INSTANCE.ownTrack();
		if (track == null || track.own() == null) {
			return;
		}

		List<Line> lines = new ArrayList<>();
		BetterBoatsConfig.SpeedUnit unit = BetterBoatsConfig.get().speedUnit;
		double speed = track.boat().getDeltaMovement().horizontalDistance() * unit.perBlockPerTick;
		lines.add(new Line(Component.translatable("betterboats.overlay.speed", String.format("%.2f", speed), unit.label), TEXT_COLOR));
		// Not in singleplayer, where there's no connection to measure
		OptionalDouble ping = BoatTracker.INSTANCE.pings().ownRoundTrip();
		if (ping.isPresent()) {
			lines.add(new Line(Component.translatable("betterboats.overlay.ping", Math.round(ping.getAsDouble())), TEXT_COLOR));
		}
		OptionalDouble delay = BoatTracker.INSTANCE.echoDelay().get();
		lines.add(new Line(delay.isPresent()
				? Component.translatable("betterboats.overlay.delay", Math.round(delay.getAsDouble()))
				: Component.translatable("betterboats.overlay.delay.unknown"), TEXT_COLOR));

		OwnBoatTrack own = track.own();
		if (!own.vanillaError().isEmpty()) {
			String error = blocks(own.vanillaError().average());
			lines.add(new Line(own.vanillaMsBehind().isEmpty()
					? Component.translatable("betterboats.overlay.vanilla.stopped", error)
					: Component.translatable("betterboats.overlay.vanilla", error, Math.round(own.vanillaMsBehind().average())),
					VANILLA_COLOR));
		}
		if (!own.predictedError().isEmpty()) {
			lines.add(new Line(Component.translatable("betterboats.overlay.predicted",
					blocks(own.predictedError().average()), blocks(own.predictedError().max())), PREDICTED_COLOR));
		}

		int width = lines.stream().mapToInt(line -> client.font.width(line.text())).max().orElse(0);
		int lineHeight = client.font.lineHeight + 1;
		int height = lines.size() * lineHeight + 2 * PADDING;
		int top = upwards ? edge - height : edge;
		int right = graphics.guiWidth() - MARGIN;
		graphics.fill(right - width - 2 * PADDING, top, right, top + height, BACKGROUND);
		int y = top + PADDING;
		for (Line line : lines) {
			// Each line on its own, so changing numbers don't move the other lines
			graphics.text(client.font, line.text(), right - PADDING - client.font.width(line.text()), y, line.color());
			y += lineHeight;
		}
	}

	private static String blocks(double value) {
		return String.format("%.1f", value);
	}

	private record Line(Component text, int color) {
	}
}
