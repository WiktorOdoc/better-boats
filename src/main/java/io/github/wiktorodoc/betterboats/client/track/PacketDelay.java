package io.github.wiktorodoc.betterboats.client.track;

import io.github.wiktorodoc.betterboats.client.prediction.TypicalDelay;
import java.util.ArrayDeque;
import java.util.OptionalDouble;

/**
 * How old a position is when it arrives back from the server, measured with your own boat's echoed packets.
 * Single lag spikes don't move it, see {@link TypicalDelay}.
 */
public final class PacketDelay {
	private static final int SAMPLES = 40;

	private final ArrayDeque<Double> samples = new ArrayDeque<>();
	private double typical = Double.NaN;

	void add(double delayMs) {
		samples.addLast(delayMs);
		if (samples.size() > SAMPLES) {
			samples.removeFirst();
		}
		typical = TypicalDelay.of(samples);
	}

	void clear() {
		samples.clear();
		typical = Double.NaN;
	}

	public OptionalDouble get() {
		return Double.isNaN(typical) ? OptionalDouble.empty() : OptionalDouble.of(typical);
	}
}
