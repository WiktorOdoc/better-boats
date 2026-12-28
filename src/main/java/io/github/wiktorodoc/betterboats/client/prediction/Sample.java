package io.github.wiktorodoc.betterboats.client.prediction;

import net.minecraft.world.phys.Vec3;

/**
 * A boat's state as received from the server.
 *
 * @param timeMs when it arrived
 * @param yaw unwrapped, so it can go beyond 360
 * @param thrust from the paddles, starting at this sample
 * @param turn from the paddles, starting at this sample, see {@link BoatPhysics#turn}
 * @param contacts sides touching blocks, see {@link Terrain#contacts}
 */
record Sample(double timeMs, Vec3 position, double yaw, double thrust, double turn, double friction, boolean supported, int contacts) {
	Sample withInput(double newThrust, double newTurn) {
		return new Sample(timeMs, position, yaw, newThrust, newTurn, friction, supported, contacts);
	}

	Sample at(double newTimeMs) {
		return new Sample(newTimeMs, position, yaw, thrust, turn, friction, supported, contacts);
	}
}
