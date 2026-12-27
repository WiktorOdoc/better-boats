package io.github.wiktorodoc.betterboats.client.track;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import net.minecraft.world.phys.Vec3;

/**
 * Where your boat really was on each tick, which are also the positions sent to the server.
 * Only used for measuring. Ghosts are built from the server's packets alone.
 */
final class OwnBoatHistory {
	private static final int CAPACITY = 80;
	// Relative move packets round to 1/4096 of a block
	private static final double MATCH_DISTANCE_SQR = 0.001 * 0.001;
	private static final double MIN_MOVEMENT_SQR = 0.01 * 0.01;
	// Below this speed in blocks per tick, "ms behind" would mostly count how long you have been standing still
	private static final double MIN_SPEED_SQR = 0.15 * 0.15;

	private final List<Entry> entries = new ArrayList<>();
	private int ticksSinceFrame;

	void add(double timeMs, Vec3 position) {
		entries.add(new Entry(timeMs, position));
		if (entries.size() > CAPACITY) {
			entries.removeFirst();
		}
		ticksSinceFrame = Math.min(ticksSinceFrame + 1, entries.size());
	}

	/**
	 * Ticks run at the start of a frame, so up to a frame later than the moment they stand for. Only the partial tick
	 * tells that moment, and without this correction the delay is measured half a frame too short.
	 */
	void onFrame(double nowMs, float partialTicks) {
		double newestTick = nowMs - partialTicks * BoatTracker.MS_PER_TICK;
		for (int age = 0; age < ticksSinceFrame; age++) {
			int index = entries.size() - 1 - age;
			entries.set(index, new Entry(newestTick - age * BoatTracker.MS_PER_TICK, entries.get(index).position()));
		}
		ticksSinceFrame = 0;
	}

	/** When a position echoed by the server was sent. Empty if it's ambiguous, like while standing still. */
	OptionalDouble timeSent(Vec3 echoed) {
		int found = -1;
		for (int i = 1; i < entries.size(); i++) {
			if (entries.get(i).position().distanceToSqr(echoed) < MATCH_DISTANCE_SQR) {
				if (found >= 0) {
					return OptionalDouble.empty();
				}
				found = i;
			}
		}
		if (found < 0 || entries.get(found).position().distanceToSqr(entries.get(found - 1).position()) < MIN_MOVEMENT_SQR) {
			return OptionalDouble.empty();
		}
		return OptionalDouble.of(entries.get(found).timeMs());
	}

	/** How long ago your screen showed your boat closest to {@code position}. */
	OptionalDouble msBehind(double nowMs, Vec3 position) {
		if (entries.size() < 2 || entries.getLast().position().distanceToSqr(entries.get(entries.size() - 2).position()) < MIN_SPEED_SQR) {
			return OptionalDouble.empty();
		}
		double closest = Double.MAX_VALUE;
		double closestTime = Double.NaN;
		for (int i = entries.size() - 1; i > 0; i--) {
			Entry from = entries.get(i - 1);
			Entry to = entries.get(i);
			Vec3 step = to.position().subtract(from.position());
			if (step.lengthSqr() < MIN_MOVEMENT_SQR) {
				continue;
			}
			double along = Math.clamp(position.subtract(from.position()).dot(step) / step.lengthSqr(), 0.0, 1.0);
			double distance = from.position().add(step.scale(along)).distanceToSqr(position);
			if (distance < closest) {
				closest = distance;
				closestTime = from.timeMs() + along * (to.timeMs() - from.timeMs());
			}
		}
		if (Double.isNaN(closestTime)) {
			return OptionalDouble.empty();
		}
		// A tick's position is fully on screen one tick later, because of partial tick rendering
		return OptionalDouble.of(Math.max(0.0, nowMs - closestTime - BoatTracker.MS_PER_TICK));
	}

	private record Entry(double timeMs, Vec3 position) {
	}
}
