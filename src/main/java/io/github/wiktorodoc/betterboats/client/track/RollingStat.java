package io.github.wiktorodoc.betterboats.client.track;

import java.util.ArrayDeque;

/** Average and maximum over the last few seconds. */
public final class RollingStat {
	private final double windowMs;
	private final ArrayDeque<Value> values = new ArrayDeque<>();
	private double sum;

	RollingStat(double windowMs) {
		this.windowMs = windowMs;
	}

	void add(double timeMs, double value) {
		values.addLast(new Value(timeMs, value));
		sum += value;
		while (values.getFirst().timeMs() < timeMs - windowMs) {
			sum -= values.removeFirst().value();
		}
	}

	void clear() {
		values.clear();
		sum = 0.0;
	}

	public boolean isEmpty() {
		return values.isEmpty();
	}

	public double average() {
		return values.isEmpty() ? 0.0 : sum / values.size();
	}

	public double max() {
		return values.stream().mapToDouble(Value::value).max().orElse(0.0);
	}

	private record Value(double timeMs, double value) {
	}
}
