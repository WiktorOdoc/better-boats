package io.github.wiktorodoc.betterboats.client.prediction;

import net.minecraft.world.phys.Vec3;

/** What prediction needs to know about the world. */
public interface Terrain {
	Surface surfaceAt(Vec3 position);

	/** @return how far a boat at {@code position} gets when moving by {@code movement} */
	Vec3 collide(Vec3 position, Vec3 movement);

	/**
	 * @param friction what the boat's velocity is multiplied by every tick
	 * @param supported false if the boat falls
	 */
	record Surface(double friction, boolean supported) {
	}
}
