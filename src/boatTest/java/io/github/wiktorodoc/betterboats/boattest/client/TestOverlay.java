package io.github.wiktorodoc.betterboats.boattest.client;

import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import io.github.wiktorodoc.betterboats.boattest.common.DrivePayload;
import io.github.wiktorodoc.betterboats.boattest.common.LapsPayload;
import io.github.wiktorodoc.betterboats.boattest.common.Pattern;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Bottom left, as the mod's overlay is on the right. */
public final class TestOverlay {
	private static final int MARGIN = 4;
	private static final int PADDING = 3;
	private static final int BOTTOM = 50;
	private static final int COLUMN_GAP = 8;

	private TestOverlay() {
	}

	public static void extract(GuiGraphicsExtractor graphics) {
		Minecraft client = Minecraft.getInstance();
		SyncMeter meter = BoatTestClient.meter();
		// Not over the chat, where the commands are typed
		if (meter == null || client.gui.hud.isHidden() || client.gui.screen() != null) {
			return;
		}
		List<Row> rows = new ArrayList<>();
		DrivePayload drive = BoatTestClient.drive();
		if (BoatTest.isRider()) {
			String name = "RIDER " + BoatTest.riderNumber();
			rows.add(new Row(drive != null && drive.followPlayer() ? name + ", camera on you" : name));
		} else {
			rows.add(new Row(drive == null ? "Boat test, waiting" : "Boat test: " + drive.pattern() + " (/boattest)"));
		}
		Map<String, SyncMeter.Summary> summaries = meter.summaries();
		if (!summaries.isEmpty()) {
			rows.add(new Row("Off on this screen", "vanilla", "predicted"));
			summaries.forEach((name, summary) -> rows.add(new Row(name, String.format(Locale.ROOT, "%.1f", summary.vanilla()),
					String.format(Locale.ROOT, "%.1f (%+.1f)", summary.predicted(), summary.ahead()))));
		}
		if (drive != null && drive.pattern().equals(Pattern.SPEEDWAY.id) && !BoatTestClient.laps().isEmpty()) {
			rows.add(new Row("Speedway", "lap", "best", "top m/s", "best"));
			for (LapsPayload.Laps laps : BoatTestClient.laps()) {
				rows.add(new Row(laps.driver(), time(laps.lastMs()), time(laps.bestMs()),
						speed(laps.lastTopSpeed()), speed(laps.bestTopSpeed())));
			}
		}

		// Titles have no columns, and don't make the first one wider
		int[] widths = new int[rows.stream().mapToInt(row -> row.cells().length).max().orElse(0)];
		int titleWidth = 0;
		for (Row row : rows) {
			if (row.cells().length == 1) {
				titleWidth = Math.max(titleWidth, client.font.width(row.cells()[0]));
				continue;
			}
			for (int i = 0; i < row.cells().length; i++) {
				widths[i] = Math.max(widths[i], client.font.width(row.cells()[i]));
			}
		}
		int width = Math.max(titleWidth, Arrays.stream(widths).sum() + (widths.length - 1) * COLUMN_GAP);
		int lineHeight = client.font.lineHeight + 1;
		int top = graphics.guiHeight() - BOTTOM - rows.size() * lineHeight - 2 * PADDING;
		graphics.fill(MARGIN, top, MARGIN + width + 2 * PADDING, graphics.guiHeight() - BOTTOM, 0x90000000);
		int y = top + PADDING;
		for (Row row : rows) {
			int x = MARGIN + PADDING;
			for (int i = 0; i < row.cells().length; i++) {
				// Numbers to the right, so they are below each other
				int indent = i == 0 ? 0 : widths[i] - client.font.width(row.cells()[i]);
				graphics.text(client.font, row.cells()[i], x + indent, y, 0xFFFFFFFF);
				x += widths[i] + COLUMN_GAP;
			}
			y += lineHeight;
		}
	}

	private static String time(int ms) {
		return ms == 0 ? "-" : String.format(Locale.ROOT, "%.2f", ms / 1000.0);
	}

	private static String speed(float blocksPerSecond) {
		return blocksPerSecond == 0.0F ? "-" : String.format(Locale.ROOT, "%.1f", blocksPerSecond);
	}

	private record Row(String... cells) {
	}
}
