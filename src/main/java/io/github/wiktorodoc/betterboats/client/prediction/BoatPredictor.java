package io.github.wiktorodoc.betterboats.client.prediction;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Predicts where a boat is on its driver's screen right now, from nothing but the packets received about it.
 *
 * <p>After packets the motion is estimated again and simulated forward by their age. The jump between the old and new
 * prediction is faded out instead of shown. Which of the driver's ticks a position is from is told by how far the boat
 * got, as that says more than when it arrived, see {@link DriverClock}.
 *
 * <p>While nothing asks for predictions, for example with its ghost hidden, packets are only recorded. The motion is
 * estimated once a prediction is needed again.
 */
public final class BoatPredictor {
	private static final double MS_PER_TICK = 50.0;
	/**
	 * Delayed packets are bridged by going on along the simulated path for this long after the last one. Then the
	 * boat stops there, until packets come again.
	 */
	private static final double MAX_EXTRAPOLATION_MS = 1000.0;
	/** After a pause this long, the boat stood still, as moving boats send packets. */
	private static final double STALE_TICKS = 20.0;
	private static final double PACKET_INTERVAL_TICKS = 3.0;
	/** In blocks per tick. Slower boats move too little to tell ticks apart. */
	private static final double MIN_MATCHED_SPEED = 0.3;
	private static final int MAX_MATCHED_TICKS = 30;
	/** Ticks that are counted wrong again within so many packets are counted with a wrong speed. */
	private static final int MISCOUNT_PACKETS = 6;
	/** How much has to be known about the motion before ticks are counted by it. */
	private static final int MIN_MATCH_SAMPLES = 4;
	private static final double MIN_MATCH_TICKS = 8.0;
	/** How far a position may be from where the boat was expected at a tick, as part of the way it moves in one. */
	private static final double MATCH_TOLERANCE = 0.25;
	/** Older predictions aren't on screen anymore. A bit more than a tick, as boats are only placed once per tick. */
	private static final double SHOWN_MS = 120.0;
	private static final double MAX_LEAD_MS = 600.0;
	private static final double CORRECTION_MS = 200.0;
	private static final double YAW_CORRECTION_MS = 120.0;
	private static final double MAX_SMOOTHED_CORRECTION = 16.0;
	private static final double TELEPORT_DISTANCE = 32.0;
	private static final double TELEPORT_SPEED = 5.0;
	/**
	 * Slowing down by more than this part of the speed between two packets is far more than friction and braking can
	 * do, so the boat hit something.
	 */
	private static final double IMPACT_SLOWDOWN = 0.5;
	/** In blocks per tick, so that slow boats and jittery packets aren't taken for impacts. */
	private static final double MIN_IMPACT_SPEED_LOSS = 0.4;

	private final Terrain terrain;
	private final List<Sample> samples = new ArrayList<>();
	private final DriverClock clock = new DriverClock();

	private int packetsSinceMiscount;
	private double thrust;
	private double turn;
	private double leadMs;
	private double lastPacketMs;
	/** When the newest sample would have arrived if it took as long as usual. */
	private double newestMs;
	private @Nullable Trajectory trajectory;
	/** Whether the samples changed since {@link #trajectory} was simulated. */
	private boolean outdated;
	private double lastShownMs = Double.NEGATIVE_INFINITY;
	/** What was on screen before the changes that made the trajectory outdated, null if nothing was. */
	private @Nullable Prediction shown;
	private double shownMs;
	private Vec3 correction = Vec3.ZERO;
	private double yawCorrection;
	private double correctionStartMs;

	public BoatPredictor(Terrain terrain) {
		this.terrain = terrain;
	}

	public boolean hasPrediction() {
		return !samples.isEmpty();
	}

	/**
	 * @param delayMs how old positions usually are when they arrive
	 */
	public void addPosition(double nowMs, Vec3 position, float yaw, double delayMs) {
		rememberShown(nowMs);
		double tick = clock.isRunning() ? Math.rint(clock.tickArrivingAt(nowMs)) : 0.0;
		double unwrappedYaw = yaw;
		if (!samples.isEmpty()) {
			Sample previous = samples.getLast();
			double elapsedTicks = (nowMs - lastPacketMs) / MS_PER_TICK;
			tick = Math.max(tick, previous.tick());
			unwrappedYaw = previous.yaw() + wrapDegrees(yaw - previous.yaw());
			MotionEstimate motion = MotionEstimate.of(samples);
			double travelled = canMatch() ? ticksTravelled(previous, motion, position, elapsedTicks) : Double.NaN;
			if (!Double.isNaN(travelled)) {
				tick = previous.tick() + travelled;
			} else if (previous.position().distanceTo(position) > Math.max(TELEPORT_DISTANCE, TELEPORT_SPEED * elapsedTicks)) {
				samples.clear();
				shown = null;
			} else if (elapsedTicks > STALE_TICKS) {
				// No packets means it didn't move, so it was still there until shortly before this one
				samples.clear();
				samples.add(previous.at(tick - PACKET_INTERVAL_TICKS));
			} else if (isImpact(previous, motion, position, elapsedTicks)) {
				// What happened before the boat hit something doesn't tell how it moves now
				samples.clear();
				samples.add(previous);
			}
		}
		clock.add(nowMs, tick);

		Terrain.Surface surface = terrain.surfaceAt(position);
		samples.add(new Sample(nowMs, tick, position, unwrappedYaw, thrust, turn, surface.friction(), surface.supported(),
				terrain.contacts(position)));
		packetsSinceMiscount++;
		double missed = clock.missedTicks();
		if (missed != 0.0) {
			if (packetsSinceMiscount > MISCOUNT_PACKETS) {
				// The path is still right, it's only later on it
				samples.replaceAll(sample -> sample.at(sample.tick() + missed));
				clock.skip(missed);
			} else {
				countByArrival(); // It keeps happening, so the speed is wrong
			}
			packetsSinceMiscount = 0;
			tick = samples.getLast().tick();
		}
		double oldest = tick - MotionEstimate.WINDOW_TICKS - 0.2;
		samples.removeIf(sample -> sample.tick() < oldest);

		lastPacketMs = nowMs;
		// The driver's screen is a tick behind their simulation, because of partial tick rendering
		leadMs = Math.clamp(delayMs - MS_PER_TICK, 0.0, MAX_LEAD_MS);
		outdated = true;
	}

	/** A speed from too few positions would count ticks wrong, and the next speed then come from those. */
	private boolean canMatch() {
		return samples.size() >= MIN_MATCH_SAMPLES && samples.getLast().tick() - samples.getFirst().tick() >= MIN_MATCH_TICKS;
	}

	/** Starts over with nothing but the arrival times. */
	private void countByArrival() {
		double firstMs = samples.getFirst().arrivalMs();
		double firstTick = samples.getFirst().tick();
		clock.restart();
		for (int i = 0; i < samples.size(); i++) {
			Sample sample = samples.get(i);
			samples.set(i, sample.at(firstTick + Math.rint((sample.arrivalMs() - firstMs) / MS_PER_TICK)));
			clock.add(sample.arrivalMs(), samples.get(i).tick());
		}
	}

	/**
	 * How many of the driver's ticks the boat took from {@code previous} to {@code position}, along the path it was on.
	 * Packets say nothing about that: depending on when they reach the server, 2 and 4 ticks take turns, and after lag
	 * many arrive at once.
	 *
	 * @return NaN if it can't be told: the boat is too slow, or it isn't on that path
	 */
	private static double ticksTravelled(Sample previous, MotionEstimate motion, Vec3 position, double elapsedTicks) {
		double speed = motion.velocity().horizontalDistance();
		if (speed < MIN_MATCHED_SPEED) {
			return Double.NaN;
		}
		if (horizontalDistance(previous.position(), position) < 0.01) {
			// The server had nothing new yet, unless the boat stopped
			return elapsedTicks < PACKET_INTERVAL_TICKS - 0.5 ? 0.0 : Double.NaN;
		}
		Vec3 from = previous.position();
		Vec3 velocity = motion.velocity();
		double yaw = previous.yaw();
		double yawRate = motion.yawRate();
		double friction = previous.friction();
		for (int ticks = 1; ticks <= MAX_MATCHED_TICKS; ticks++) {
			yawRate *= friction;
			yaw += yawRate;
			Vec3 thrust = MotionEstimate.withoutContacts(BoatPhysics.acceleration(previous.thrust(), yaw), previous.contacts());
			velocity = new Vec3(velocity.x * friction + thrust.x, 0.0, velocity.z * friction + thrust.z);
			double along = ((position.x - from.x) * velocity.x + (position.z - from.z) * velocity.z) / velocity.horizontalDistanceSqr();
			if (along <= 0.5) {
				// Past this position already, so the tick before is the closest
				double off = horizontalDistance(from, position);
				return ticks > 1 && off < velocity.horizontalDistance() * MATCH_TOLERANCE ? ticks - 1 : Double.NaN;
			}
			from = from.add(velocity);
		}
		return Double.NaN;
	}

	/** @param elapsedTicks since the packet before */
	private static boolean isImpact(Sample previous, MotionEstimate motion, Vec3 position, double elapsedTicks) {
		if (elapsedTicks < 1.0) {
			return false; // Packets that arrived together don't tell speeds
		}
		double earlierSpeed = motion.velocity().horizontalDistance();
		// At most the usual 3 ticks between packets: after a lag spike, packets cover more ticks, not fewer
		double laterSpeed = horizontalDistance(previous.position(), position) / Math.min(elapsedTicks, PACKET_INTERVAL_TICKS);
		return earlierSpeed - laterSpeed > Math.max(MIN_IMPACT_SPEED_LOSS, earlierSpeed * IMPACT_SLOWDOWN);
	}

	private static double horizontalDistance(Vec3 from, Vec3 to) {
		return Math.sqrt((to.x - from.x) * (to.x - from.x) + (to.z - from.z) * (to.z - from.z));
	}

	public void setPaddles(double nowMs, boolean left, boolean right) {
		double newThrust = BoatPhysics.thrust(left, right);
		double newTurn = BoatPhysics.turn(left, right);
		if (newThrust == thrust && Double.compare(newTurn, turn) == 0) {
			return;
		}
		rememberShown(nowMs);
		thrust = newThrust;
		turn = newTurn;
		if (!samples.isEmpty()) {
			// The server sends paddle changes right after the position of the same tick
			samples.set(samples.size() - 1, samples.getLast().withInput(thrust, turn));
			outdated = true;
		}
	}

	/** Requires {@link #hasPrediction()}. */
	public Prediction predict(double nowMs) {
		if (outdated) {
			simulate(nowMs);
			continueFrom(nowMs);
		}
		lastShownMs = nowMs;
		return corrected(nowMs);
	}

	/**
	 * In blocks per tick, without corrections that are fading out: those move the boat on screen, but aren't how it
	 * drives. Requires {@link #hasPrediction()}.
	 */
	public Vec3 velocity(double nowMs) {
		predict(nowMs);
		return uncorrected(nowMs).position().subtract(uncorrected(nowMs - MS_PER_TICK).position());
	}

	/**
	 * Before anything changes: what is on screen, to fade from. Packets often arrive together, such as a position with
	 * a paddle change, and then only what was there before the first of them was on screen.
	 */
	private void rememberShown(double nowMs) {
		if (!outdated) {
			shown = trajectory != null && nowMs - lastShownMs < SHOWN_MS ? corrected(nowMs) : null;
			shownMs = nowMs;
		}
	}

	private void simulate(double nowMs) {
		int ticks = (int) Math.ceil((MAX_EXTRAPOLATION_MS + leadMs) / MS_PER_TICK) + 1;
		newestMs = clock.arrivalOf(samples.getLast().tick());
		// The newest sample is shown on its driver's screen right now minus its age and the lead
		double startTicksFromNow = -(nowMs - newestMs + leadMs) / MS_PER_TICK;
		trajectory = Trajectory.simulate(samples.getLast(), MotionEstimate.of(samples), terrain, ticks, startTicksFromNow, nowMs);
		outdated = false;
	}

	private Prediction uncorrected(double nowMs) {
		double ticks = (Math.min(nowMs - newestMs, MAX_EXTRAPOLATION_MS) + leadMs) / MS_PER_TICK;
		return new Prediction(trajectory.position(ticks), trajectory.yaw(ticks));
	}

	private Prediction corrected(double nowMs) {
		Prediction base = uncorrected(nowMs);
		double remaining = Math.exp(-(nowMs - correctionStartMs) / CORRECTION_MS);
		Vec3 offset = correction.scale(remaining);
		if (offset.lengthSqr() > 1.0e-6) {
			offset = terrain.collide(base.position(), offset, List.of(), 0.0); // Fading out a correction mustn't put it inside a wall
		}
		return new Prediction(base.position().add(offset), base.yaw() + yawCorrection * Math.exp(-(nowMs - correctionStartMs) / YAW_CORRECTION_MS));
	}

	private void continueFrom(double nowMs) {
		correctionStartMs = shownMs;
		correction = Vec3.ZERO;
		yawCorrection = 0.0;
		if (shown != null && nowMs - shownMs < SHOWN_MS) {
			Prediction base = uncorrected(shownMs);
			Vec3 jump = shown.position().subtract(base.position());
			if (jump.length() <= MAX_SMOOTHED_CORRECTION) {
				correction = jump;
				yawCorrection = wrapDegrees(shown.yaw() - base.yaw());
			}
		}
		shown = null;
	}

	private static double wrapDegrees(double degrees) {
		return degrees - 360.0 * Math.floor((degrees + 180.0) / 360.0);
	}

	public record Prediction(Vec3 position, double yaw) {
	}
}
