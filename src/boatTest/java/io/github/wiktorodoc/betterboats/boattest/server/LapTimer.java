package io.github.wiktorodoc.betterboats.boattest.server;

import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import io.github.wiktorodoc.betterboats.boattest.common.LapsPayload;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Lap times and top speeds on the speedway, anticlockwise from start line to start line, so the way there from the gates doesn't count.
 *
 * <p>A driver's game sends the boat's position exactly once per tick. Counting those is exact, while the time they
 * arrive at depends on lag.
 */
public final class LapTimer {
	/** The middle of the row of pressure plates. */
	private static final double LINE_X = -138.5;
	/** Between the start line's straight and the other one. */
	private static final double MIDDLE_Z = -143.5;
	/** Further in one tick is a teleport. */
	private static final double MAX_STEP = 8.0;
	private static final double MS_PER_TICK = 50.0;

	private static final Map<String, Driver> DRIVERS = new LinkedHashMap<>();
	private static boolean running;
	private static boolean changed;

	private LapTimer() {
	}

	static void setRunning(boolean speedway) {
		running = speedway;
	}

	/** Puts a driver back to the start. Their lap times stay. */
	static void restart(String driver) {
		Driver state = DRIVERS.computeIfAbsent(driver, name -> new Driver());
		state.position = null;
		state.lapStart = Double.NaN;
		state.halfway = false;
		state.topStep = 0.0;
		changed = true;
	}

	/** For every position a driver's game sent. */
	public static void onMove(String driver, Vec3 position) {
		Driver state = DRIVERS.get(driver);
		if (!running || state == null) {
			return;
		}
		Vec3 before = state.position;
		state.position = position;
		state.ticks++;
		if (before == null || before.distanceTo(position) > MAX_STEP) {
			return;
		}
		// Reached twice in a row, as the server stopping or putting back a driver makes a single longer step
		double step = position.subtract(before).horizontalDistance();
		state.topStep = Math.max(state.topStep, Math.min(step, state.lastStep));
		state.lastStep = step;
		boolean startStraight = position.z > MIDDLE_Z;
		if (!startStraight && before.x > LINE_X && position.x <= LINE_X) {
			state.halfway = true;
		} else if (startStraight && before.x < LINE_X && position.x >= LINE_X) {
			double now = state.ticks - 1 + (LINE_X - before.x) / (position.x - before.x);
			if (Double.isNaN(state.lapStart)) {
				state.lapStart = now;
				state.topStep = 0.0;
			} else if (state.halfway) {
				state.lastMs = (int) Math.round((now - state.lapStart) * MS_PER_TICK);
				state.bestMs = state.bestMs == 0 ? state.lastMs : Math.min(state.bestMs, state.lastMs);
				state.lastTopSpeed = (float) (state.topStep * 1000.0 / MS_PER_TICK);
				state.bestTopSpeed = Math.max(state.bestTopSpeed, state.lastTopSpeed);
				state.lapStart = now;
				state.topStep = 0.0;
				changed = true;
				BoatTest.report(String.format(Locale.ROOT, "%-6s lap %.2f s, best %.2f s, top speed %.1f blocks/s", driver,
						state.lastMs / 1000.0, state.bestMs / 1000.0, state.lastTopSpeed));
			}
			state.halfway = false;
		}
	}

	/** Null if nothing changed since the last time. */
	static @Nullable LapsPayload changes() {
		if (!changed) {
			return null;
		}
		changed = false;
		List<LapsPayload.Laps> laps = DRIVERS.entrySet().stream()
				.map(entry -> new LapsPayload.Laps(entry.getKey(), entry.getValue().lastMs, entry.getValue().bestMs,
						entry.getValue().lastTopSpeed, entry.getValue().bestTopSpeed)).toList();
		return new LapsPayload(laps);
	}

	private static final class Driver {
		private @Nullable Vec3 position;
		private int ticks;
		/** In ticks, NaN before the start line. */
		private double lapStart = Double.NaN;
		private boolean halfway;
		private int lastMs;
		private int bestMs;
		/** The furthest in one tick of this lap. */
		private double topStep;
		private double lastStep;
		private float lastTopSpeed;
		private float bestTopSpeed;
	}
}
