package io.github.wiktorodoc.betterboats.client.track;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Shows a boat the way vanilla shows other players' boats: move towards the latest packet over 3 ticks, and render
 * between the last two ticks. Needed because vanilla doesn't interpolate the boat you are driving.
 */
public final class VanillaInterpolation {
	private static final int STEPS = 3;
	private static final double SNAP_DISTANCE = 64.0;

	private Pose previous;
	private Pose current;
	private Pose target;
	private int remainingSteps;

	VanillaInterpolation(Pose start) {
		previous = start;
		current = start;
		target = start;
	}

	void moveTo(Pose pose) {
		if (current.position().distanceTo(pose.position()) > SNAP_DISTANCE) {
			previous = pose;
			current = pose;
			target = pose;
			remainingSteps = 0;
		} else if (remainingSteps == 0 || !target.equals(pose)) {
			target = pose;
			remainingSteps = STEPS;
		}
	}

	void tick() {
		previous = current;
		if (remainingSteps > 0) {
			current = between(current, target, 1.0 / remainingSteps);
			remainingSteps--;
		}
	}

	/** Where it is at the end of this tick. */
	Vec3 position() {
		return current.position();
	}

	/** In blocks per tick. */
	Vec3 velocity() {
		return current.position().subtract(previous.position());
	}

	public Pose get(float partialTicks) {
		return between(previous, current, partialTicks);
	}

	private static Pose between(Pose from, Pose to, double amount) {
		Vec3 position = from.position().lerp(to.position(), amount);
		return new Pose(position, from.yaw() + (float) amount * Mth.wrapDegrees(to.yaw() - from.yaw()));
	}
}
