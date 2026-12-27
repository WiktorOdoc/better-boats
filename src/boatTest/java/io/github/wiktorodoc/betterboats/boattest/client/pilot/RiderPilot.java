package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink;
import io.github.wiktorodoc.betterboats.boattest.common.DrivePayload;
import io.github.wiktorodoc.betterboats.boattest.common.Pattern;
import io.github.wiktorodoc.betterboats.boattest.mixin.client.AbstractBoatAccessor;
import io.github.wiktorodoc.betterboats.client.track.BoatTracker;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Drives the rider's boat, instead of the keyboard. */
public final class RiderPilot {
	private static final double TICKS_PER_SECOND = 20.0;
	private static final double MAX_ASSISTED_SPEED = 3.8;
	// Older means you left your boat
	private static final double TRUTH_VALID_MS = 1000.0;

	private final TruthLink truth;
	private final Steering steering = new Steering();
	private @Nullable Route route;
	private int run = -1;

	public RiderPilot(TruthLink truth) {
		this.truth = truth;
	}

	public void follow(DrivePayload payload) {
		if (payload.run() == run) {
			return; // Only the view changed
		}
		run = payload.run();
		double speed = payload.speed() / TICKS_PER_SECOND;
		route = switch (Pattern.byId(payload.pattern())) {
			case OVAL -> LaneRoute.oval(payload.start(), speed);
			case FIGURE8 -> new FigureEightRoute(payload.start(), speed);
			case STRAIGHT -> LaneRoute.straight(payload.start(), speed);
			case PACE -> new CompanionRoute(false);
			case RAM -> new CompanionRoute(true);
			case IDLE -> null;
		};
	}

	public void drive(AbstractBoat boat) {
		Steering.Keys keys = Steering.Keys.NONE;
		if (route != null) {
			Vec3 velocity = boat.getDeltaMovement();
			TruthLink.Truth player = truth.latest();
			if (player != null && BoatTracker.nowMs() - player.timeMs() > TRUTH_VALID_MS) {
				player = null;
			}
			Vec3 acceleration = route.acceleration(boat.position(), new Vec3(velocity.x, 0.0, velocity.z), player);
			keys = steering.keys(acceleration, boat.getYRot(), ((AbstractBoatAccessor) boat).boattest$turnSpeed());
			if (route.assist() > 0.0) {
				assist(boat, acceleration, keys.forward(), route.assist());
			}
		}
		boat.setInput(keys.left(), keys.right(), keys.forward(), keys.back());
	}

	/** Adds what the keys can't do of the wanted acceleration. */
	private static void assist(AbstractBoat boat, Vec3 wanted, boolean forward, double limit) {
		double radians = Math.toRadians(boat.getYRot());
		Vec3 fromKeys = forward ? new Vec3(-Math.sin(radians), 0.0, Math.cos(radians)).scale(Steering.MAX_THRUST) : Vec3.ZERO;
		Vec3 missing = wanted.subtract(fromKeys);
		double length = missing.length();
		if (length > limit) {
			missing = missing.scale(limit / length);
		}
		Vec3 velocity = boat.getDeltaMovement();
		Vec3 assisted = velocity.add(missing.x, 0.0, missing.z);
		// Faster would trigger the server's "moved too quickly" check, and the correction would need even more assist
		double allowed = Math.max(MAX_ASSISTED_SPEED, velocity.horizontalDistance());
		double speed = assisted.horizontalDistance();
		if (speed > allowed) {
			assisted = new Vec3(assisted.x * allowed / speed, assisted.y, assisted.z * allowed / speed);
		}
		boat.setDeltaMovement(assisted);
	}
}
