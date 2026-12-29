package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink.Truth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A pattern as the acceleration it wants each tick. Ice has almost no grip, so steering is all about where to
 * accelerate to.
 */
interface Route {
	/**
	 * @param velocity in blocks per tick
	 * @param player where you really are, null if unknown
	 */
	Vec3 acceleration(Vec3 position, Vec3 velocity, @Nullable Truth player);

	/** How much acceleration this route may add to what the keys give. */
	default double assist() {
		return 0.0;
	}

	/** Whether to hold forward and steer with few inputs, instead of following every change right away. */
	default boolean isCalm() {
		return false;
	}
}
