package io.github.wiktorodoc.betterboats.client.prediction;

import net.minecraft.world.phys.Vec3;

/**
 * A boat's state as received from the server.
 *
 * @param timeMs when it arrived
 * @param yaw unwrapped, so it can go beyond 360
 * @param thrust from the paddles, starting at this sample
 */
record Sample(double timeMs, Vec3 position, double yaw, double thrust, double friction, boolean supported) {
	Sample withThrust(double newThrust) {
		return new Sample(timeMs, position, yaw, newThrust, friction, supported);
	}
}
