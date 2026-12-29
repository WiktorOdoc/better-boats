package io.github.wiktorodoc.betterboats.client.prediction;

import java.util.ArrayDeque;

/**
 * Tells when positions usually arrive, from the driver's tick they belong to.
 *
 * <p>A driver's game moves the boat exactly once every 50 ms. When a position arrives says much less: it waits for the
 * server's next tick, and lag holds packets back and then delivers several at once. So positions are kept by tick, and
 * this clock only follows how long they usually take.
 */
final class DriverClock {
	private static final double MS_PER_TICK = 50.0;
	/** About 3 seconds, so it follows a changed ping, but a lag spike doesn't move it. */
	private static final int ARRIVALS = 20;
	/** More than jitter and waiting for the server's next tick explain twice in a row, and three times in a row. */
	private static final double MAX_OFF_TWICE = 2.5;
	private static final double MAX_OFF_THRICE = 1.6;

	private final ArrayDeque<Double> offsets = new ArrayDeque<>();
	private double offset;
	private double lastArrivalMs;
	/** How many ticks later than usual the last position arrived, and the ones before that didn't arrive together. */
	private double late;
	private double lateBefore;
	private double lateEarlier;

	boolean isRunning() {
		return !offsets.isEmpty();
	}

	void add(double arrivalMs, double tick) {
		if (isRunning()) {
			if (arrivalMs - lastArrivalMs < MS_PER_TICK / 2.0) {
				// The ones before were held back by the same lag, so only the last one tells how long it usually takes
				offsets.removeLast();
			} else {
				lateEarlier = lateBefore;
				lateBefore = late;
			}
		}
		late = isRunning() ? tickArrivingAt(arrivalMs) - tick : 0.0;
		lastArrivalMs = arrivalMs;
		offsets.addLast(arrivalMs - tick * MS_PER_TICK);
		if (offsets.size() > ARRIVALS) {
			offsets.removeFirst();
		}
		offset = TypicalDelay.of(offsets);
	}

	/**
	 * By how many ticks the driver is further than counted, 0 if it fits. After lag, the last of the positions that
	 * arrive together is on time again. If it isn't and the next ones aren't either, it wasn't lag: vanilla's server puts
	 * a driver back who moved too far at once, so the same way is driven twice.
	 */
	double missedTicks() {
		double twice = sameWay(late, lateBefore);
		if (twice > MAX_OFF_TWICE) {
			return Math.rint(late);
		}
		return Math.min(twice, sameWay(late, lateEarlier)) > MAX_OFF_THRICE ? Math.rint((late + lateBefore + lateEarlier) / 3.0) : 0.0;
	}

	/** The smaller of both amounts, 0 if one was late and the other early. */
	private static double sameWay(double a, double b) {
		return a * b > 0.0 ? Math.min(Math.abs(a), Math.abs(b)) : 0.0;
	}

	/** Counts the last position as that many ticks later. */
	void skip(double ticks) {
		double newest = offsets.removeLast();
		if (!offsets.isEmpty()) {
			offsets.removeLast(); // Was off already
		}
		offsets.addLast(newest - ticks * MS_PER_TICK);
		offset = TypicalDelay.of(offsets);
		forgetLate();
	}

	void restart() {
		offsets.clear();
		forgetLate();
	}

	private void forgetLate() {
		late = 0.0;
		lateBefore = 0.0;
		lateEarlier = 0.0;
	}

	/** When the position of that tick arrives, if it takes as long as usual. */
	double arrivalOf(double tick) {
		return tick * MS_PER_TICK + offset;
	}

	/** The tick whose position arrives at that time, if it takes as long as usual. */
	double tickArrivingAt(double timeMs) {
		return (timeMs - offset) / MS_PER_TICK;
	}
}
