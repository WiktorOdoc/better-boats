package io.github.wiktorodoc.betterboats.boattest.client;

import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import io.github.wiktorodoc.betterboats.boattest.common.DrivePayload;
import io.github.wiktorodoc.betterboats.boattest.common.LapsPayload;
import io.github.wiktorodoc.betterboats.boattest.common.Pattern;
import java.util.ArrayList;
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
			String name = BoatTest.isSecondRider() ? "RIDER 2" : "RIDER 1";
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
			rows.add(new Row("Lap times", "last", "best"));
			for (LapsPayload.Laps laps : BoatTestClient.laps()) {
				rows.add(new Row(laps.driver(), time(laps.lastMs()), time(laps.bestMs())));
			}
		}

		int[] widths = new int[3];
		int titleWidth = 0;
		for (Row row : rows) {
			if (row.second().isEmpty()) {
				titleWidth = Math.max(titleWidth, client.font.width(row.first()));
				continue;
			}
			widths[0] = Math.max(widths[0], client.font.width(row.first()));
			widths[1] = Math.max(widths[1], client.font.width(row.second()));
			widths[2] = Math.max(widths[2], client.font.width(row.third()));
		}
		int secondRight = widths[0] + COLUMN_GAP + widths[1];
		int thirdRight = secondRight + COLUMN_GAP + widths[2];
		int width = Math.max(titleWidth, thirdRight);
		int lineHeight = client.font.lineHeight + 1;
		int top = graphics.guiHeight() - BOTTOM - rows.size() * lineHeight - 2 * PADDING;
		graphics.fill(MARGIN, top, MARGIN + width + 2 * PADDING, graphics.guiHeight() - BOTTOM, 0x90000000);
		int left = MARGIN + PADDING;
		int y = top + PADDING;
		for (Row row : rows) {
			graphics.text(client.font, row.first(), left, y, 0xFFFFFFFF);
			// Numbers to the right, so they are below each other
			graphics.text(client.font, row.second(), left + secondRight - client.font.width(row.second()), y, 0xFFFFFFFF);
			graphics.text(client.font, row.third(), left + thirdRight - client.font.width(row.third()), y, 0xFFFFFFFF);
			y += lineHeight;
		}
	}

	private static String time(int ms) {
		return ms == 0 ? "-" : String.format(Locale.ROOT, "%.2f", ms / 1000.0);
	}

	private record Row(String first, String second, String third) {
		private Row(String title) {
			this(title, "", "");
		}
	}
}
