package io.github.wiktorodoc.betterboats.client.prediction;

import net.minecraft.world.phys.Vec3;

/** Vanilla's boat movement constants, in blocks and ticks. */
final class BoatPhysics {
	static final double GRAVITY = 0.04;
	/** Returned by {@link #turn} when the paddles don't tell. */
	static final double UNKNOWN_TURN = Double.NaN;
	private static final double FORWARD_THRUST = 0.04;
	private static final double TURN_THRUST = 0.005;

	private BoatPhysics() {
	}

	/**
	 * The input can be told from the paddles, which are synced: both move only while holding forward, one while only
	 * turning. Holding only back moves neither, so braking can't be seen.
	 */
	static double thrust(boolean leftPaddle, boolean rightPaddle) {
		if (leftPaddle && rightPaddle) {
			return FORWARD_THRUST;
		}
		return leftPaddle || rightPaddle ? TURN_THRUST : 0.0;
	}

	/**
	 * How the turn speed changes every tick, in degrees per tick: holding right adds 1, holding left takes 1 away. The
	 * left paddle alone moves while turning right, the right one while turning left. Without paddles nobody turns, but
	 * while both move, forward is held and turning can't be told.
	 */
	static double turn(boolean leftPaddle, boolean rightPaddle) {
		if (leftPaddle && rightPaddle) {
			return UNKNOWN_TURN;
		}
		if (leftPaddle) {
			return 1.0;
		}
		return rightPaddle ? -1.0 : 0.0;
	}

	static Vec3 acceleration(double thrust, double yaw) {
		double radians = Math.toRadians(yaw);
		return new Vec3(-Math.sin(radians) * thrust, 0.0, Math.cos(radians) * thrust);
	}
}
