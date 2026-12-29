package io.github.wiktorodoc.betterboats.client.prediction;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * Velocity and turn rate of a boat at its newest sample, and how the turn rate changes from then on.
 *
 * <p>Differences between packets are too noisy to use as derivatives. Instead, thrust and friction are taken as known, and only the velocity that best
 * explains all positions of the last {@value #WINDOW_TICKS} ticks is fitted, with least squares.
 */
record MotionEstimate(Vec3 velocity, double yawRate, double turn) {
	static final double WINDOW_TICKS = 12.0;

		// Slightly above blue ice top speed (3.64), as bunched packets can make the fit much faster
	private static final double MAX_SPEED = 4.0;
	private static final double MAX_FALL_SPEED = 3.9;
	/** Faster turns can't be told apart from slower ones the other way, with packets 3 ticks apart. */
	static final double MAX_YAW_RATE = 45.0;
	private static final double YAW_WINDOW_TICKS = 12.0;
	/** How much of the steering is still there a tick later. */
	static final double STEERING_KEPT = 0.7;
	/** How strongly players steer, squared: half of the time fully, or always a bit. */
	private static final double STEERING_VARIANCE = 0.5;
	private static final double RATE_VARIANCE = 100.0;
	/** In squared degrees, as packets round the yaw to 1.4 degrees. */
	private static final double YAW_VARIANCE = 0.3;
	private static final double MIN_FIT_TICKS = 0.4;
	private static final double MIN_FRICTION = 0.5;
	private static final double STOPPED_TICKS = 2.5;

	/** @param samples oldest first, at least one */
	static MotionEstimate of(List<Sample> samples) {
		int count = samples.size();
		Sample newest = samples.getLast();
		double[] ticks = new double[count]; // Relative to the newest sample, so 0 or negative
		for (int i = 0; i < count; i++) {
			ticks[i] = samples.get(i).tick() - newest.tick();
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

	static Vec3 withoutContacts(Vec3 thrust, int contacts) {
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
	 * A Kalman filter over the yaws. While forward is held, the paddles don't tell about the turn keys, so how much is
	 * steered is estimated too, as a value from -1 to 1 that fades away by {@link #STEERING_KEPT} every tick: keys are
	 * tapped more than held. That is between always being behind in turns and turning too far.
	 */
	private static Turning turning(List<Sample> samples, double[] ticks) {
		int first = samples.size() - 1;
		while (first > 0 && -ticks[first - 1] <= YAW_WINDOW_TICKS) {
			first--;
		}
		// Yaw, turn speed and steering, and how uncertain they are together
		double[] x = {samples.get(first).yaw(), 0.0, 0.0};
		double[][] p = {{YAW_VARIANCE, 0.0, 0.0}, {0.0, RATE_VARIANCE, 0.0}, {0.0, 0.0, STEERING_VARIANCE}};
		for (int i = first; i < samples.size(); i++) {
			Sample sample = samples.get(i);
			if (i > first) {
				Sample before = samples.get(i - 1);
				int steps = (int) Math.round(ticks[i] - ticks[i - 1]);
				for (int step = steps; step > 0; step--) {
					// Changed keys reach the server together with the position of their first tick
					double turn = step == 1 ? sample.turn() : before.turn();
					double friction = Math.max(before.friction(), MIN_FRICTION);
					if (!Double.isNaN(turn)) {
						know(x, p, turn);
						advance(x, p, friction, 1.0, 0.0);
					} else {
						advance(x, p, friction, STEERING_KEPT, STEERING_VARIANCE * (1.0 - STEERING_KEPT * STEERING_KEPT));
					}
				}
				measure(x, p, sample.yaw());
			}
		}
		double newestTurn = samples.getLast().turn();
		double steering = Double.isNaN(newestTurn) ? Math.clamp(x[2], -1.0, 1.0) : newestTurn;
		return new Turning(Math.clamp(x[1], -MAX_YAW_RATE, MAX_YAW_RATE), steering);
	}

	private static void know(double[] x, double[][] p, double steering) {
		x[2] = steering;
		for (int i = 0; i < 3; i++) {
			p[i][2] = 0.0;
			p[2][i] = 0.0;
		}
	}

	/** One tick: the steering changes the turn speed, which changes the yaw. */
	private static void advance(double[] x, double[][] p, double friction, double kept, double noise) {
		double[][] f = {{1.0, friction, kept}, {0.0, friction, kept}, {0.0, 0.0, kept}};
		double[] moved = new double[3];
		double[][] fp = new double[3][3];
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 3; j++) {
				moved[i] += f[i][j] * x[j];
				for (int k = 0; k < 3; k++) {
					fp[i][j] += f[i][k] * p[k][j];
				}
			}
		}
		for (int i = 0; i < 3; i++) {
			x[i] = moved[i];
			for (int j = 0; j < 3; j++) {
				// New steering counts for this tick's turn speed and yaw already
				p[i][j] = noise;
				for (int k = 0; k < 3; k++) {
					p[i][j] += fp[i][k] * f[j][k];
				}
			}
		}
	}

	private static void measure(double[] x, double[][] p, double yaw) {
		double variance = p[0][0] + YAW_VARIANCE;
		double off = yaw - x[0];
		double[] gain = {p[0][0] / variance, p[1][0] / variance, p[2][0] / variance};
		double[] row = p[0].clone();
		for (int i = 0; i < 3; i++) {
			x[i] += gain[i] * off;
			for (int j = 0; j < 3; j++) {
				p[i][j] -= gain[i] * row[j];
			}
		}
	}

	/**
	 * @param rate degrees per tick at the newest sample
	 * @param turn how the rate changes every tick from then on
	 */
	private record Turning(double rate, double turn) {
	}
}
