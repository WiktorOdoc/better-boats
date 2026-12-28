package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink.Truth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Along a wall on one side, at full throttle and turned into it, so the boat scrapes along it: every few seconds
 * turned steeply into it, then only slightly. At the speed it turns back, still against the wall.
 */
final class WallRoute implements Route {
	/** Sideways part of where the boat points: about 11 degrees into the wall, and 56 degrees while steep. */
	private static final double SLIGHTLY_INTO_WALL = 0.2;
	private static final double STEEPLY_INTO_WALL = 1.5;
	private static final int STEEP_EVERY_TICKS = 60;
	private static final int STEEP_TICKS = 25;

	private final double targetSpeed;
	/** +1 for a wall towards +X. */
	private final int side;
	private int direction = 1;
	private int ticks;

	WallRoute(double targetSpeed, int side) {
		this.targetSpeed = targetSpeed;
		this.side = side;
	}

	@Override
	public Vec3 acceleration(Vec3 position, Vec3 velocity, @Nullable Truth player) {
		if (velocity.z * direction >= targetSpeed) {
			direction = -direction;
		}
		double intoWall = ticks++ % STEEP_EVERY_TICKS < STEEP_TICKS ? STEEPLY_INTO_WALL : SLIGHTLY_INTO_WALL;
		return new Vec3(intoWall * side, 0.0, direction).normalize().scale(Steering.MAX_THRUST);
	}
}
