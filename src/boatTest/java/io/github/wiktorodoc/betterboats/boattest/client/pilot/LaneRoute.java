package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink.Truth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Along the Z axis in a lane. For the oval there are two lanes: at the speed, the target becomes the other lane in
 * the other direction, which makes the boat drift around in a U-turn.
 */
final class LaneRoute implements Route {
	private static final double LANE_DISTANCE = 40.0;
	private static final double LANE_PULL = 0.0012;
	private static final double LANE_DAMPING = 0.06;
	// Leaves enough thrust to brake or speed up while changing lanes
	private static final double MAX_SIDEWAYS = 0.03;
	private static final double SPEED_PULL = 0.2;

	private final double firstLane;
	private final double targetSpeed;
	private final boolean turnsAround;
	/** How much of the speed the ice takes away every tick. */
	private final double drag;
	private int direction = 1;

	private LaneRoute(Vec3 start, double targetSpeed, boolean turnsAround, double drag) {
		this.firstLane = start.x;
		this.targetSpeed = targetSpeed;
		this.turnsAround = turnsAround;
		this.drag = drag;
	}

	static LaneRoute oval(Vec3 start, double turnSpeed, double drag) {
		return new LaneRoute(start, turnSpeed, true, drag);
	}

	static LaneRoute straight(Vec3 start, double speed, double drag) {
		return new LaneRoute(start, speed, false, drag);
	}

	@Override
	public Vec3 acceleration(Vec3 position, Vec3 velocity, @Nullable Truth player) {
		if (turnsAround && velocity.z * direction >= targetSpeed) {
			direction = -direction;
		}
		double lane = direction > 0 ? firstLane : firstLane + LANE_DISTANCE;
		double sideways = Math.clamp((lane - position.x) * LANE_PULL - velocity.x * LANE_DAMPING, -MAX_SIDEWAYS, MAX_SIDEWAYS);
		double remaining = Math.sqrt(Steering.MAX_THRUST * Steering.MAX_THRUST - sideways * sideways);
		double along;
		if (turnsAround) {
			along = remaining * direction; // Full throttle, always
		} else {
			along = Math.clamp((targetSpeed - velocity.z) * SPEED_PULL + velocity.z * drag, -remaining, remaining);
		}
		return new Vec3(sideways, 0.0, along);
	}
}
