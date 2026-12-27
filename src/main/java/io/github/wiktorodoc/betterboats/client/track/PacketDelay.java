package io.github.wiktorodoc.betterboats.client.track;

import java.util.ArrayDeque;
import java.util.OptionalDouble;

/**
 * How old a position is when it arrives back from the server, measured with your own boat's echoed packets.
 * A median, so that single lag spikes don't move it.
 */
public final class PacketDelay {
	private static final int SAMPLES = 40;

	private final ArrayDeque<Double> samples = new ArrayDeque<>();
	private double median = Double.NaN;

	void add(double delayMs) {
		samples.addLast(delayMs);
		if (samples.size() > SAMPLES) {
			samples.removeFirst();
		}
		median = samples.stream().sorted().skip(samples.size() / 2).findFirst().orElseThrow();
	}

	void clear() {
		samples.clear();
		median = Double.NaN;
	}

	public OptionalDouble get() {
		return Double.isNaN(median) ? OptionalDouble.empty() : OptionalDouble.of(median);
	}
}
