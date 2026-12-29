package io.github.wiktorodoc.betterboats.client.track;

import io.github.wiktorodoc.betterboats.client.BetterBoatsConfig;
import io.github.wiktorodoc.betterboats.client.prediction.SoftContact;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Softer collisions of the boat you drive with other players' boats, in predicted mode.
 *
 * <p>In vanilla, other boats are like walls: all of the speed along X or Z is lost, also when hitting a boat that is
 * almost as fast. Instead, shortly before the boats touch, the part of your speed that goes towards the other boat is
 * lowered to most of that boat's own speed in that direction. The rest of your speed stays. This only ever takes speed
 * away, so other boats never push you.
 */
public final class SoftCollisions {
	/** For a touch along an axis. */
	private static final double TOUCH = 0.01;
	private static final double MAX_DISTANCE = 16.0;

	private SoftCollisions() {
	}

	/** @param move vanilla's movement, which also loses speed when hitting something */
	public static void move(AbstractBoat boat, Vec3 movement, Consumer<Vec3> move) {
		List<Other> others = others(boat);
		if (others.isEmpty()) {
			move.accept(movement);
			return;
		}
		Vec3 softened = movement;
		for (Other other : others) {
			softened = other.soften(boat, softened);
		}
		boat.setDeltaMovement(softened);
		// Boats that tick after yours are still where they were a tick ago, which is closer if they drive ahead of you
		others.forEach(other -> other.shift(other.ahead));
		try {
			move.accept(softened);
			Vec3 after = boat.getDeltaMovement();
			double x = after.x;
			double z = after.z;
			for (Other other : others) {
				if (after.x == 0.0 && other.touches(boat, Math.signum(softened.x) * TOUCH, 0.0)) {
					x = SoftContact.kept(softened.x, other.velocity.x);
				}
				if (after.z == 0.0 && other.touches(boat, 0.0, Math.signum(softened.z) * TOUCH)) {
					z = SoftContact.kept(softened.z, other.velocity.z);
				}
			}
			boat.setDeltaMovement(x, after.y, z);
		} finally {
			others.forEach(other -> other.shift(other.ahead.reverse()));
		}
	}

	private static List<Other> others(AbstractBoat boat) {
		BetterBoatsConfig config = BetterBoatsConfig.get();
		if (!config.softCollisions || config.mode != BetterBoatsConfig.Mode.PREDICTED || !boat.isLocalInstanceAuthoritative()) {
			return List.of();
		}
		double tickMs = BoatTracker.tickMs();
		List<Other> others = new ArrayList<>();
		for (BoatTrack track : BoatTracker.INSTANCE.tracks()) {
			if (track.own() != null || track.boat() == boat || track.boat().level() != boat.level() || track.boat().isRemoved()
					|| track.boat().distanceToSqr(boat) > MAX_DISTANCE * MAX_DISTANCE) {
				continue;
			}
			double endMs = tickMs + BoatTracker.MS_PER_TICK; // When boats get to where this tick moves them
			Optional<Pose> end = track.predicted(endMs);
			if (end.isPresent()) {
				Vec3 velocity = track.velocity(endMs);
				others.add(new Other(track.boat(), end.get().position().subtract(velocity), velocity,
						end.get().position().subtract(track.boat().position())));
			}
		}
		return others;
	}

	/**
	 * @param start where it is at the start of this tick
	 * @param velocity in blocks per tick
	 * @param ahead from where the entity is now to where it is at the end of this tick
	 */
	private record Other(AbstractBoat boat, Vec3 start, Vec3 velocity, Vec3 ahead) {
		private Vec3 soften(AbstractBoat yours, Vec3 movement) {
			return Math.abs(start.y - yours.getY()) >= yours.getBbHeight() ? movement
					: SoftContact.soften(movement, start.x - yours.getX(), start.z - yours.getZ(), (yours.getBbWidth() + boat.getBbWidth()) / 2.0, velocity);
		}

		private boolean touches(AbstractBoat yours, double x, double z) {
			return (x != 0.0 || z != 0.0) && yours.getBoundingBox().move(x, 0.0, z).intersects(boat.getBoundingBox());
		}

		/** Only the hitboxes, also of the players in it, as boats collide with those too. */
		private void shift(Vec3 by) {
			boat.setBoundingBox(boat.getBoundingBox().move(by));
			for (Entity passenger : boat.getIndirectPassengers()) {
				AABB box = passenger.getBoundingBox();
				passenger.setBoundingBox(box.move(by));
			}
		}
	}
}
