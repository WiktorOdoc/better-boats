package io.github.wiktorodoc.betterboats.client.prediction;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * Velocity and turn rate of a boat at its newest sample.
 *
 * <p>One packet covers 2 to 4 of the driver's ticks depending on timing, so differences between packets are far too
 * noisy to use as derivatives. Instead, thrust and friction are taken as known, and only the velocity that best
 * explains all positions of the last {@value #WINDOW_MS} ms is fitted, with least squares.
 */
record MotionEstimate(Vec3 velocity, double yawRate) {
	static final double WINDOW_MS = 600.0;

	private static final double MS_PER_TICK = 50.0;
	// Slightly above blue ice top speed (3.64), as bunched packets can make the fit much faster
	private static final double MAX_SPEED = 4.0;
	private static final double MAX_FALL_SPEED = 3.9;
	private static final double MAX_YAW_RATE = 20.0;
	private static final int YAW_SAMPLES = 3;
	private static final double MIN_FIT_TICKS = 0.4;
	private static final double MIN_FRICTION = 0.5;
	private static final double STOPPED_TICKS = 2.5;

	/** @param samples oldest first, at least one */
	static MotionEstimate of(List<Sample> samples) {
		int count = samples.size();
		Sample newest = samples.getLast();
		double[] ticks = new double[count]; // Relative to the newest sample, so 0 or negative
		for (int i = 0; i < count; i++) {
			ticks[i] = (samples.get(i).timeMs() - newest.timeMs()) / MS_PER_TICK;
		}
		double yawRate = yawRate(samples, ticks);
		if (-ticks[0] < MIN_FIT_TICKS || hasStopped(samples, ticks)) {
			return new MotionEstimate(Vec3.ZERO, yawRate);
		}
		Vec3 horizontal = horizontalVelocity(samples, ticks);
		return new MotionEstimate(new Vec3(horizontal.x, verticalVelocity(samples, ticks), horizontal.z), yawRate);
	}

	private static boolean hasStopped(List<Sample> samples, double[] ticks) {
		Vec3 end = samples.getLast().position();
		for (int i = samples.size() - 2; i >= 0; i--) {
			if (samples.get(i).position().distanceToSqr(end) > 1.0e-6) {
				return false;
			}
			if (-ticks[i] >= STOPPED_TICKS) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Going back in time from the newest sample, {@code position(k) = end + velocity * a(k) + b(k)}, where {@code a}
	 * comes from friction and {@code b} from thrust. That is linear in the end position and velocity.
	 */
	private static Vec3 horizontalVelocity(List<Sample> samples, double[] ticks) {
		int count = samples.size();
		int steps = (int) Math.ceil(-ticks[0]) + 1;
		double[] a = new double[steps + 1];
		Vec3[] b = new Vec3[steps + 1];
		b[0] = Vec3.ZERO;

		double velocityFactor = 1.0;
		Vec3 velocityFromThrust = Vec3.ZERO;
		int index = count - 1;
		for (int k = 0; k < steps; k++) {
			a[k + 1] = a[k] - velocityFactor;
			b[k + 1] = b[k].subtract(velocityFromThrust);
			while (index > 0 && ticks[index] > -k) {
				index--;
			}
			Sample sample = samples.get(index);
			double friction = Math.max(sample.friction(), MIN_FRICTION);
			Vec3 thrust = BoatPhysics.acceleration(sample.thrust(), yawAt(samples, ticks, index, -k));
			velocityFromThrust = velocityFromThrust.subtract(thrust).scale(1.0 / friction);
			velocityFactor /= friction;
		}

		double sumA = 0.0;
		double sumAA = 0.0;
		double sumX = 0.0;
		double sumZ = 0.0;
		double sumAX = 0.0;
		double sumAZ = 0.0;
		Vec3 origin = samples.getLast().position();
		for (int i = 0; i < count; i++) {
			int before = Math.min((int) -ticks[i], steps - 1);
			double part = -ticks[i] - before;
			double coefficient = a[before] + (a[before + 1] - a[before]) * part;
			Vec3 moved = samples.get(i).position().subtract(origin).subtract(b[before].lerp(b[before + 1], part));
			sumA += coefficient;
			sumAA += coefficient * coefficient;
			sumX += moved.x;
			sumZ += moved.z;
			sumAX += coefficient * moved.x;
			sumAZ += coefficient * moved.z;
		}
		double determinant = count * sumAA - sumA * sumA;
		if (determinant < 1.0e-6) {
			return Vec3.ZERO;
		}
		Vec3 velocity = new Vec3((count * sumAX - sumA * sumX) / determinant, 0.0, (count * sumAZ - sumA * sumZ) / determinant);
		double speed = velocity.length();
		return speed > MAX_SPEED ? velocity.scale(MAX_SPEED / speed) : velocity;
	}

	private static double yawAt(List<Sample> samples, double[] ticks, int index, double tick) {
		if (index + 1 >= samples.size() || ticks[index + 1] <= ticks[index]) {
			return samples.get(index).yaw();
		}
		double part = Math.clamp((tick - ticks[index]) / (ticks[index + 1] - ticks[index]), 0.0, 1.0);
		return samples.get(index).yaw() + part * (samples.get(index + 1).yaw() - samples.get(index).yaw());
	}

	private static double verticalVelocity(List<Sample> samples, double[] ticks) {
		Sample newest = samples.getLast();
		if (newest.supported()) {
			return 0.0;
		}
		for (int i = samples.size() - 2; i >= 0; i--) {
			double elapsed = -ticks[i];
			if (elapsed >= 1.0) {
				double average = (newest.position().y - samples.get(i).position().y) / elapsed;
				// Falling speeds up linearly, so the speed at the end is half the gained speed above the average
				return Math.max(average - BoatPhysics.GRAVITY * elapsed / 2.0, -MAX_FALL_SPEED);
			}
		}
		return 0.0;
	}

	private static double yawRate(List<Sample> samples, double[] ticks) {
		int first = Math.max(0, samples.size() - YAW_SAMPLES);
		int count = samples.size() - first;
		if (-ticks[first] < MIN_FIT_TICKS) {
			return 0.0;
		}
		double meanTick = 0.0;
		double meanYaw = 0.0;
		for (int i = first; i < samples.size(); i++) {
			meanTick += ticks[i] / count;
			meanYaw += samples.get(i).yaw() / count;
		}
		double covariance = 0.0;
		double variance = 0.0;
		for (int i = first; i < samples.size(); i++) {
			covariance += (ticks[i] - meanTick) * (samples.get(i).yaw() - meanYaw);
			variance += (ticks[i] - meanTick) * (ticks[i] - meanTick);
		}
		return variance < 1.0e-3 ? 0.0 : Math.clamp(covariance / variance, -MAX_YAW_RATE, MAX_YAW_RATE);
	}
}
