package io.github.wiktorodoc.betterboats.boattest.client;

import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import io.github.wiktorodoc.betterboats.boattest.common.DrivePayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Bottom left, as the mod's overlay is on the right. */
public final class TestOverlay {
	private static final int MARGIN = 4;
	private static final int PADDING = 3;
	private static final int BOTTOM = 50;

	private TestOverlay() {
	}

	public static void extract(GuiGraphicsExtractor graphics) {
		Minecraft client = Minecraft.getInstance();
		SyncMeter meter = BoatTestClient.meter();
		// Not over the chat, where the commands are typed
		if (meter == null || client.gui.hud.isHidden() || client.gui.screen() != null) {
			return;
		}
		List<String> lines = new ArrayList<>();
		DrivePayload drive = BoatTestClient.drive();
		if (BoatTest.isRider()) {
			lines.add(drive != null && drive.followPlayer() ? "RIDER, camera on you" : "RIDER");
		} else {
			lines.add(drive == null ? "Boat test, waiting" : "Boat test: " + drive.pattern() + " (/boattest)");
		}
		SyncMeter.Summary summary = meter.summary();
		if (summary != null) {
			lines.add(BoatTest.isRider() ? "Your real position vs. this screen:" : "Rider's real position vs. your screen:");
			lines.add(String.format("vanilla %.1f blocks", summary.vanilla()));
			lines.add(String.format("predicted %.1f blocks (%+.1f)", summary.predicted(), summary.ahead()));
		}

		int lineHeight = client.font.lineHeight + 1;
		int width = lines.stream().mapToInt(client.font::width).max().orElse(0);
		int top = graphics.guiHeight() - BOTTOM - lines.size() * lineHeight - 2 * PADDING;
		graphics.fill(MARGIN, top, MARGIN + width + 2 * PADDING, graphics.guiHeight() - BOTTOM, 0x90000000);
		int y = top + PADDING;
		for (String line : lines) {
			graphics.text(client.font, line, MARGIN + PADDING, y, 0xFFFFFFFF);
			y += lineHeight;
		}
	}
}
