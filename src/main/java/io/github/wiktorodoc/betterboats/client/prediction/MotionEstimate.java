package io.github.wiktorodoc.betterboats.client.prediction;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Velocity and turn rate of a boat at its newest sample, and how the turn rate changes from then on.
 *
 * <p>One packet covers 2 to 4 of the driver's ticks depending on timing, so differences between packets are far too
 * noisy to use as derivatives. Instead, thrust and friction are taken as known, and only the velocity that best
 * explains all positions of the last {@value #WINDOW_MS} ms is fitted, with least squares.
 */
record MotionEstimate(Vec3 velocity, double yawRate, double turn) {
	static final double WINDOW_MS = 600.0;

	private static final double MS_PER_TICK = 50.0;
	// Slightly above blue ice top speed (3.64), as bunched packets can make the fit much faster
	private static final double MAX_SPEED = 4.0;
	private static final double MAX_FALL_SPEED = 3.9;
	/** Faster turns can't be told apart from slower ones the other way, with packets 3 ticks apart. */
	static final double MAX_YAW_RATE = 45.0;
	/** Shorter than for the velocity, as turn keys change often. */
	private static final double YAW_WINDOW_MS = 450.0;
	private static final double[] TURN_CANDIDATES = {0.0, -1.0, 1.0};
	private static final double[] NO_CANDIDATES = {0.0};
	/** In squared degrees: how much better turning has to fit, as packets round the yaw to 1.4 degrees. */
	private static final double TURN_PENALTY = 2.0;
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
		Turning turning = turning(samples, ticks);
		if (-ticks[0] < MIN_FIT_TICKS || hasStopped(samples, ticks)) {
			return new MotionEstimate(Vec3.ZERO, turning.rate(), turning.turn());
		}
		Vec3 horizontal = horizontalVelocity(samples, ticks);
		return new MotionEstimate(new Vec3(horizontal.x, verticalVelocity(samples, ticks), horizontal.z), turning.rate(), turning.turn());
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
			// Against a wall, vanilla stops the boat's movement into it every tick, so that thrust never adds up
			Vec3 thrust = withoutContacts(BoatPhysics.acceleration(sample.thrust(), yawAt(samples, ticks, index, -k)), sample.contacts());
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

	private static Vec3 withoutContacts(Vec3 thrust, int contacts) {
		double x = thrust.x > 0.0 && (contacts & Terrain.POSITIVE_X) != 0 || thrust.x < 0.0 && (contacts & Terrain.NEGATIVE_X) != 0 ? 0.0 : thrust.x;
		double z = thrust.z > 0.0 && (contacts & Terrain.POSITIVE_Z) != 0 || thrust.z < 0.0 && (contacts & Terrain.NEGATIVE_Z) != 0 ? 0.0 : thrust.z;
		return new Vec3(x, thrust.y, z);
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

	/**
	 * The turn speed is fitted like the velocity: going back from the newest sample,
	 * {@code yaw(k) = end + turnSpeed * a(k) + b(k)}, with {@code a} from friction and {@code b} from the turn keys.
	 * Where the keys can't be told, each of "left", "none" and "right" is tried and the best fit wins.
	 */
	private static Turning turning(List<Sample> samples, double[] ticks) {
		int count = samples.size();
		int first = count - 1;
		while (first > 0 && -ticks[first - 1] <= YAW_WINDOW_MS / MS_PER_TICK) {
			first--;
		}
		double newestTurn = samples.getLast().turn();
		if (-ticks[first] < MIN_FIT_TICKS) {
			return new Turning(0.0, Double.isNaN(newestTurn) ? 0.0 : newestTurn);
		}
		boolean unknown = false;
		for (int i = first; i < count; i++) {
			unknown |= Double.isNaN(samples.get(i).turn());
		}
		Fit best = null;
		double bestTurn = 0.0;
		for (double candidate : unknown ? TURN_CANDIDATES : NO_CANDIDATES) {
			Fit fit = fitYaw(samples, ticks, first, candidate);
			if (fit != null && (best == null
					|| fit.error() + TURN_PENALTY * Math.abs(candidate) < best.error() + TURN_PENALTY * Math.abs(bestTurn))) {
				best = fit;
				bestTurn = candidate;
			}
		}
		double turn = Double.isNaN(newestTurn) ? bestTurn : newestTurn;
		return new Turning(best == null ? 0.0 : Math.clamp(best.rate(), -MAX_YAW_RATE, MAX_YAW_RATE), turn);
	}

	/** @param unknownTurn used where the paddles don't tell */
	private static @Nullable Fit fitYaw(List<Sample> samples, double[] ticks, int first, double unknownTurn) {
		int count = samples.size();
		int steps = (int) Math.ceil(-ticks[first]) + 1;
		double[] a = new double[steps + 1];
		double[] b = new double[steps + 1];
		double rateFactor = 1.0;
		double rateFromTurning = 0.0;
		int index = count - 1;
		for (int k = 0; k < steps; k++) {
			a[k + 1] = a[k] - rateFactor;
			b[k + 1] = b[k] - rateFromTurning;
			while (index > first && ticks[index] > -k) {
				index--;
			}
			Sample sample = samples.get(index);
			double friction = Math.max(sample.friction(), MIN_FRICTION);
			double turn = Double.isNaN(sample.turn()) ? unknownTurn : sample.turn();
			rateFromTurning = (rateFromTurning - turn) / friction;
			rateFactor /= friction;
		}

		double newestYaw = samples.getLast().yaw();
		int n = count - first;
		double[] coefficients = new double[n];
		double[] moved = new double[n];
		double sumA = 0.0;
		double sumAA = 0.0;
		double sumY = 0.0;
		double sumAY = 0.0;
		for (int i = first; i < count; i++) {
			int before = Math.min((int) -ticks[i], steps - 1);
			double part = -ticks[i] - before;
			double coefficient = a[before] + (a[before + 1] - a[before]) * part;
			double y = samples.get(i).yaw() - newestYaw - (b[before] + (b[before + 1] - b[before]) * part);
			coefficients[i - first] = coefficient;
			moved[i - first] = y;
			sumA += coefficient;
			sumAA += coefficient * coefficient;
			sumY += y;
			sumAY += coefficient * y;
		}
		double determinant = n * sumAA - sumA * sumA;
		if (determinant < 1.0e-6) {
			return null;
		}
		double rate = (n * sumAY - sumA * sumY) / determinant;
		double offset = (sumY - rate * sumA) / n;
		double error = 0.0;
		for (int i = 0; i < n; i++) {
			double residual = moved[i] - offset - rate * coefficients[i];
			error += residual * residual;
		}
		return new Fit(rate, error);
	}

	private record Fit(double rate, double error) {
	}

	/**
	 * @param rate degrees per tick at the newest sample
	 * @param turn how the rate changes every tick from then on
	 */
	private record Turning(double rate, double turn) {
	}
}
