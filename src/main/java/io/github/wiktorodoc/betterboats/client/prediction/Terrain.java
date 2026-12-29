package io.github.wiktorodoc.betterboats.client.prediction;

import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What prediction needs to know about the world. */
public interface Terrain {
	/** Bits of {@link #contacts}. */
	int POSITIVE_X = 1;
	int NEGATIVE_X = 2;
	int POSITIVE_Z = 4;
	int NEGATIVE_Z = 8;

	Surface surfaceAt(Vec3 position);

	/**
	 * @param obstacles from {@link #obstacles}, which are moved to where they are {@code ticksFromNow} ticks from now
	 * @return how far a boat at {@code position} gets when moving by {@code movement}
	 */
	Vec3 collide(Vec3 position, Vec3 movement, List<Obstacle> obstacles, double ticksFromNow);

	/** Entities a boat would bump into near {@code center} at {@code nowMs}, as its driver sees them. */
	List<Obstacle> obstacles(Vec3 center, double radius, double nowMs);

	/** Which sides of a boat at {@code position} touch blocks, as bits like {@link #POSITIVE_X}. */
	int contacts(Vec3 position);

	/**
	 * @param friction what the boat's velocity is multiplied by every tick
	 * @param supported false if the boat falls
	 */
	record Surface(double friction, boolean supported) {
	}

	/**
	 * @param box where it is now
	 * @param velocity in blocks per tick
	 * @param soft a boat that is hit with soft collisions
	 */
	record Obstacle(AABB box, Vec3 velocity, boolean soft) {
		public AABB at(double ticksFromNow) {
			return box.move(velocity.scale(ticksFromNow));
		}
	}
}
