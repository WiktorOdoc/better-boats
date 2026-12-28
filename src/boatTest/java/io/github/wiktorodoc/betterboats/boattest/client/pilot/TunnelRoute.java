package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink.Truth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Back and forth along the 1 block wide ice line in boat-test/speedway, which has a gap and a wall on both sides, like
 * nether tunnels: first straight along the middle, then turned slightly into a wall to scrape along it, the +Z one
 * going towards +X and the other one on the way back. Turns around before the open ends.
 */
final class TunnelRoute implements Route {
	// The ice goes from -190 to -93
	private static final double WEST_END = -186.0;
	private static final double EAST_END = -97.0;
	private static final double MIDDLE_Z = -65.5;
	private static final double STRAIGHT_BLOCKS = 30.0;
	/** Sideways part of where the boat points while scraping, about 17 degrees. */
	private static final double INTO_WALL = 0.3;
	private static final double CENTER_PULL = 0.1;
	private static final double CENTER_DAMPING = 0.5;
	/** Slowing down after turning around, in blocks per tick squared, to know when to. */
	private static final double BRAKING = 0.03;

	private int direction = 1;
	private double runStartX = Double.NaN;

	@Override
	public Vec3 acceleration(Vec3 position, Vec3 velocity, @Nullable Truth player) {
		if (Double.isNaN(runStartX)) {
			runStartX = position.x;
		}
		double remaining = direction > 0 ? EAST_END - position.x : position.x - WEST_END;
		double along = Math.max(0.0, velocity.x * direction);
		if (remaining < along * along / (2.0 * BRAKING) + 2.0) {
			direction = -direction;
			runStartX = position.x;
		}
		double sideways;
		if (Math.abs(position.x - runStartX) < STRAIGHT_BLOCKS) {
			sideways = (MIDDLE_Z - position.z) * CENTER_PULL - velocity.z * CENTER_DAMPING;
		} else {
			sideways = INTO_WALL * direction;
		}
		return new Vec3(direction, 0.0, Math.clamp(sideways, -1.0, 1.0)).normalize().scale(Steering.MAX_THRUST);
	}
}
