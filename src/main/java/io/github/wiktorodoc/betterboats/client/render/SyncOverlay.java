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

/** Live numbers while you drive, averaged over the last 3 seconds. */
public final class SyncOverlay {
	private static final int MARGIN = 4;
	private static final int PADDING = 3;
	private static final int BACKGROUND = 0x90000000;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int VANILLA_COLOR = 0xFFFF7070;
	private static final int PREDICTED_COLOR = 0xFF70B8FF;

	private SyncOverlay() {
	}

	public static void extract(GuiGraphicsExtractor graphics) {
		Minecraft client = Minecraft.getInstance();
		if (!BetterBoatsConfig.get().overlay || client.gui.hud.isHidden() || client.debugEntries.isOverlayVisible()) {
			return;
		}
		BoatTrack track = BoatTracker.INSTANCE.ownTrack();
		if (track == null || track.own() == null) {
			return;
		}

		List<Line> lines = new ArrayList<>();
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
		graphics.fill(MARGIN, MARGIN, MARGIN + width + 2 * PADDING, MARGIN + lines.size() * lineHeight + 2 * PADDING, BACKGROUND);
		int y = MARGIN + PADDING;
		for (Line line : lines) {
			graphics.text(client.font, line.text(), MARGIN + PADDING, y, line.color());
			y += lineHeight;
		}
	}

	private static String blocks(double value) {
		return String.format("%.1f", value);
	}

	private record Line(Component text, int color) {
	}
}
