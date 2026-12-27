package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Turns a wanted acceleration into key presses. Only keys, so the rider has exactly the physics and packets of a
 * player.
 */
final class Steering {
	static final double MAX_THRUST = 0.04;
	private static final double NOTHING = 0.002;
	// Apart, so W isn't tapped every tick, which no player does and which would flood the paddle packets
	private static final double PRESS_FORWARD = 0.022;
	private static final double RELEASE_FORWARD = 0.008;

	record Keys(boolean left, boolean right, boolean forward, boolean back) {
		static final Keys NONE = new Keys(false, false, false, false);
	}

	private boolean forward;

	Keys keys(Vec3 acceleration, float yaw, float turnSpeed) {
		double strength = acceleration.horizontalDistance();
		double wantedTurnSpeed = 0.0;
		if (strength > NOTHING) {
			double wantedYaw = Math.toDegrees(Math.atan2(-acceleration.x, acceleration.z));
			double error = Mth.wrapDegrees(wantedYaw - yaw);
			// The fastest turn that can still stop there, as A and D change the turn speed by 1 per tick
			wantedTurnSpeed = Math.signum(error) * Math.min(Math.abs(error), Math.max(0.0, Math.sqrt(2.0 * Math.abs(error)) - 0.5));
		}
		boolean left = turnSpeed > wantedTurnSpeed + 0.6;
		boolean right = turnSpeed < wantedTurnSpeed - 0.6;

		double radians = Math.toRadians(yaw);
		double useful = acceleration.x * -Math.sin(radians) + acceleration.z * Math.cos(radians);
		forward = useful > (forward ? RELEASE_FORWARD : PRESS_FORWARD);
		return new Keys(left, right, forward, false);
	}
}
