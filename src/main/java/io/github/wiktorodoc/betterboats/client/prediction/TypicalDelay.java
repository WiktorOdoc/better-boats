package io.github.wiktorodoc.betterboats.client.prediction;

import java.util.Collection;

/**
 * The average of the middle half. Like for a median, single lag spikes don't move it. But waiting for the server's next
 * tick often makes two delays equally common, 50 ms apart, and a median would jump between them.
 */
public final class TypicalDelay {
	private TypicalDelay() {
	}

	/** @param delays at least one */
	public static double of(Collection<Double> delays) {
		int skipped = delays.size() / 4;
		return delays.stream().sorted().skip(skipped).limit(delays.size() - 2L * skipped)
				.mapToDouble(Double::doubleValue).average().orElseThrow();
	}
}
