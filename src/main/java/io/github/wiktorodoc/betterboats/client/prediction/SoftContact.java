package io.github.wiktorodoc.betterboats.client.prediction;

import net.minecraft.world.phys.Vec3;

/**
 * How hitting another boat changes a boat's speed with soft collisions. The same for the boat you drive and for
 * predicting others, whose drivers most likely have them too.
 */
public final class SoftContact {
	/** Of the other boat's speed, so that you get away from it again. */
	private static final double KEPT = 0.9;
	/** Space left between the boats, in blocks, as the server has them in slightly different places. */
	private static final double CUSHION = 0.25;
	/** How long before reaching the cushion it starts. */
	private static final double SOFTENING_TICKS = 2.0;

	private SoftContact() {
	}

	/**
	 * @param x from the boat to the other one, like {@code z}
	 * @param width of the boats
	 * @param other the other boat's velocity
	 * @return the boat's velocity, with less of it towards the other one if they are about to touch
	 */
	public static Vec3 soften(Vec3 velocity, double x, double z, double width, Vec3 other) {
		double size = width + CUSHION;
		if (Math.max(Math.abs(x), Math.abs(z)) < size - 2.0 * CUSHION) {
			return velocity; // One ran into the other, and vanilla lets boats that are inside each other go
		}
		double closingX = velocity.x - other.x;
		double closingZ = velocity.z - other.z;
		double ticks = ticksUntilTouching(x, z, closingX, closingZ, size);
		if (ticks > SOFTENING_TICKS) {
			return velocity;
		}
		// Hitboxes are squares that don't turn with the boat. With rounded corners, clipping one doesn't stop you
		double touchX = (x - closingX * ticks) / size;
		double touchZ = (z - closingZ * ticks) / size;
		Vec3 towards = new Vec3(touchX * touchX * touchX, 0.0, touchZ * touchZ * touchZ).normalize();
		double speed = velocity.x * towards.x + velocity.z * towards.z;
		double otherSpeed = other.x * towards.x + other.z * towards.z;
		double allowed = Math.max(0.0, otherSpeed * KEPT) + Math.max(0.0, speed - otherSpeed) * ticks / SOFTENING_TICKS;
		return speed <= 0.0 || speed <= allowed ? velocity : velocity.subtract(towards.scale(speed - allowed));
	}

	/** What is left of a boat's speed along X or Z after touching another one, where vanilla leaves nothing. */
	public static double kept(double speed, double other) {
		return speed * other <= 0.0 ? 0.0 : Math.signum(speed) * Math.min(Math.abs(speed), Math.abs(other) * KEPT);
	}

	/** @return 0 if they do already, infinite if they won't */
	private static double ticksUntilTouching(double x, double z, double closingX, double closingZ, double size) {
		double[] time = {0.0, Double.POSITIVE_INFINITY};
		overlap(x, closingX, size, time);
		overlap(z, closingZ, size, time);
		return time[0] < time[1] ? time[0] : Double.POSITIVE_INFINITY;
	}

	/** Narrows the time in which they overlap to when they do along one axis. */
	private static void overlap(double distance, double closing, double size, double[] time) {
		if (Math.abs(closing) < 1.0e-9) {
			if (Math.abs(distance) >= size) {
				time[0] = Double.POSITIVE_INFINITY;
			}
			return;
		}
		double a = (distance - size) / closing;
		double b = (distance + size) / closing;
		time[0] = Math.max(time[0], Math.min(a, b));
		time[1] = Math.min(time[1], Math.max(a, b));
	}
}
