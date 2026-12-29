package io.github.wiktorodoc.betterboats.client.prediction;

import net.minecraft.world.phys.Vec3;

/**
 * A boat's state as received from the server.
 *
 * @param arrivalMs when it arrived
 * @param tick the driver's tick it is from, see {@link DriverClock}
 * @param yaw unwrapped, so it can go beyond 360
 * @param thrust from the paddles, starting at this sample
 * @param turn from the paddles, starting at this sample, see {@link BoatPhysics#turn}
 * @param contacts sides touching blocks, see {@link Terrain#contacts}
 */
record Sample(double arrivalMs, double tick, Vec3 position, double yaw, double thrust, double turn, double friction, boolean supported, int contacts) {
	Sample withInput(double newThrust, double newTurn) {
		return new Sample(arrivalMs, tick, position, yaw, newThrust, newTurn, friction, supported, contacts);
	}

	Sample at(double newTick) {
		return new Sample(arrivalMs, newTick, position, yaw, thrust, turn, friction, supported, contacts);
	}
}
