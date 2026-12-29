package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink;
import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import io.github.wiktorodoc.betterboats.boattest.common.DrivePayload;
import io.github.wiktorodoc.betterboats.boattest.common.Pattern;
import io.github.wiktorodoc.betterboats.boattest.mixin.client.AbstractBoatAccessor;
import io.github.wiktorodoc.betterboats.client.track.BoatTracker;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Drives the rider's boat, instead of the keyboard. In your game it only drives with the autopilot on, and then the
 * same pattern in your own lane, so that the rider's side can be measured too.
 */
public final class RiderPilot {
	private static final double TICKS_PER_SECOND = 20.0;
	/** From the start lights to the first key, different each time. */
	private static final double MIN_REACTION_MS = 120.0;
	private static final double MAX_REACTION_MS = 200.0;
	private static final double MAX_ASSISTED_SPEED = 3.8;
	// Older means you left your boat
	private static final double TRUTH_VALID_MS = 1000.0;
	/** Your autopilot's line on the speedway, this far inside the line in the file. */
	private static final double YOUR_SPEEDWAY_LINE = 3.0;

	private final TruthLink truth;
	private final boolean isRider;
	private final Steering steering = new Steering();
	private @Nullable Route route;
	/** Whether this pilot has the keys. Your own keys work while it doesn't. */
	private boolean driving;
	private int run = -1;
	private boolean started;
	/** When this pilot has reacted to the start lights. */
	private double goMs;

	public RiderPilot(TruthLink truth, boolean isRider) {
		this.truth = truth;
		this.isRider = isRider;
	}

	public void follow(DrivePayload payload) {
		if (payload.run() != run || payload.started() && !started) {
			// Without lights there's nothing to react to
			boolean lights = payload.run() == run;
			goMs = BoatTracker.nowMs() + (lights ? ThreadLocalRandom.current().nextDouble(MIN_REACTION_MS, MAX_REACTION_MS) : 0.0);
		}
		started = payload.started();
		boolean shouldDrive = isRider || payload.autopilot();
		if (payload.run() == run && shouldDrive == driving) {
			return; // Only the view changed
		}
		run = payload.run();
		driving = shouldDrive;
		Pattern pattern = Pattern.byId(payload.pattern());
		if (!driving || (!isRider && !pattern.fromStart)) {
			route = null; // Your autopilot only drives patterns with their own start, the others are relative to you
			return;
		}
		if (BoatTest.isExtraRider() && pattern != Pattern.SPEEDWAY) {
			route = null; // Parked, only races
			return;
		}
		Vec3 start = payload.start();
		double speed = payload.speed() / TICKS_PER_SECOND;
		double drag = 1.0 - payload.friction();
		route = switch (pattern) {
			case OVAL, CRASH -> LaneRoute.oval(start, speed, drag);
			case FIGURE8 -> new FigureEightRoute(start, speed, drag);
			case STRAIGHT -> LaneRoute.straight(start, speed, drag);
			// Your wall is on the other side, away from the rider
			case WALL -> new WallRoute(speed, isRider ? 1 : -1);
			case SPEEDWAY -> switch (BoatTest.riderNumber()) {
				case 1 -> RaceRoute.inside(speed);
				case 2 -> RaceRoute.between(speed);
				case 3 -> RaceRoute.outside(speed);
				default -> new SpeedwayRoute(speed, YOUR_SPEEDWAY_LINE);
			};
			case TUNNEL -> isRider ? new TunnelRoute() : null;
			case PACE -> new CompanionRoute(false, drag);
			case RAM -> new CompanionRoute(true, drag);
			case IDLE -> null;
		};
	}

	public void drive(AbstractBoat boat) {
		if (!driving) {
			return;
		}
		Steering.Keys keys = Steering.Keys.NONE;
		if (started && BoatTracker.nowMs() >= goMs && route != null) {
			Vec3 velocity = boat.getDeltaMovement();
			TruthLink.Truth player = truth.latest(BoatTest.PLAYER_NAME);
			if (player != null && BoatTracker.nowMs() - player.timeMs() > TRUTH_VALID_MS) {
				player = null;
			}
			Vec3 acceleration = route.acceleration(boat.position(), new Vec3(velocity.x, 0.0, velocity.z), player);
			float turnSpeed = ((AbstractBoatAccessor) boat).boattest$turnSpeed();
			keys = route.isCalm() ? steering.calmKeys(acceleration, boat.getYRot(), turnSpeed) : steering.keys(acceleration, boat.getYRot(), turnSpeed);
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
