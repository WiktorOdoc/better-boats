package io.github.wiktorodoc.betterboats.client.prediction;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Predicts where a boat is on its driver's screen right now, from nothing but the packets received about it.
 *
 * <p>On every packet the motion is estimated again and simulated forward by the packet's age. The jump between the
 * old and new prediction is faded out instead of shown.
 *
 * <p>While nothing asks for predictions, for example with its ghost hidden, packets are only recorded. The motion is
 * estimated once a prediction is needed again.
 */
public final class BoatPredictor {
	private static final double MS_PER_TICK = 50.0;
	/** Stop going further this long after the last packet. */
	private static final double MAX_EXTRAPOLATION_MS = 300.0;
	/** Without packets for this long, the boat stopped or its driver lags. Either way, show the server's position. */
	private static final double STALE_MS = 400.0;
	private static final double PACKET_INTERVAL_MS = 150.0;
	private static final double MAX_LEAD_MS = 600.0;
	private static final double CORRECTION_MS = 200.0;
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

	private double thrust;
	private double turn;
	private double leadMs;
	private double lastPacketMs;
	private @Nullable Trajectory trajectory;
	/** Whether the samples changed since {@link #trajectory} was simulated. */
	private boolean outdated;
	/** Whether a prediction was asked for since the last change, so it is on screen and changes should be smooth. */
	private boolean watched;
	private boolean stale;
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
	 * @param delayMs how old positions are when they arrive
	 */
	public void addPosition(double nowMs, Vec3 position, float yaw, double delayMs) {
		Prediction shown = shown(nowMs);

		double unwrappedYaw = yaw;
		if (!samples.isEmpty()) {
			Sample previous = samples.getLast();
			double elapsedTicks = (nowMs - previous.timeMs()) / MS_PER_TICK;
			if (previous.position().distanceTo(position) > Math.max(TELEPORT_DISTANCE, TELEPORT_SPEED * elapsedTicks)) {
				samples.clear();
				shown = null;
			} else {
				unwrappedYaw = previous.yaw() + wrapDegrees(yaw - previous.yaw());
				if (nowMs - previous.timeMs() > STALE_MS) {
					// No packets means it didn't move, so it was still there until shortly before this one
					samples.clear();
					samples.add(previous.at(nowMs - PACKET_INTERVAL_MS));
				} else if (isImpact(previous, position, nowMs)) {
					// What happened before the boat hit something doesn't tell how it moves now
					samples.clear();
					samples.add(previous);
				}
			}
		}

		Terrain.Surface surface = terrain.surfaceAt(position);
		samples.add(new Sample(nowMs, position, unwrappedYaw, thrust, turn, surface.friction(), surface.supported(),
				terrain.contacts(position)));
		samples.removeIf(sample -> sample.timeMs() < nowMs - MotionEstimate.WINDOW_MS - 10.0);

		lastPacketMs = nowMs;
		stale = false;
		// The driver's screen is a tick behind their simulation, because of partial tick rendering
		leadMs = Math.clamp(delayMs - MS_PER_TICK, 0.0, MAX_LEAD_MS);
		update(nowMs, shown);
	}

	private boolean isImpact(Sample previous, Vec3 position, double nowMs) {
		if (samples.size() < 2) {
			return false;
		}
		Sample before = samples.get(samples.size() - 2);
		double earlierTicks = (previous.timeMs() - before.timeMs()) / MS_PER_TICK;
		double laterTicks = (nowMs - previous.timeMs()) / MS_PER_TICK;
		if (earlierTicks < 1.0 || laterTicks < 1.0) {
			return false; // Packets that arrived together don't tell speeds
		}
		double earlierSpeed = horizontalDistance(before.position(), previous.position()) / earlierTicks;
		// At most the usual 3 ticks between packets: after a lag spike, packets cover more ticks, not fewer
		double laterSpeed = horizontalDistance(previous.position(), position) / Math.min(laterTicks, 3.0);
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
		thrust = newThrust;
		turn = newTurn;
		if (samples.isEmpty()) {
			return;
		}
		Prediction shown = shown(nowMs);
		// The server sends paddle changes right after the position of the same tick
		samples.set(samples.size() - 1, samples.getLast().withInput(thrust, turn));
		update(nowMs, shown);
	}

	/** Requires {@link #hasPrediction()}. */
	public Prediction predict(double nowMs) {
		watched = true;
		if (outdated) {
			// It wasn't on screen, so there is nothing to fade from
			simulate(nowMs);
			stale = nowMs - lastPacketMs > STALE_MS;
			continueFrom(nowMs, null);
		}
		if (!stale && nowMs - lastPacketMs > STALE_MS) {
			Prediction shown = corrected(nowMs);
			stale = true;
			continueFrom(nowMs, shown);
		}
		return corrected(nowMs);
	}

	/** What is on screen right before a change, null if nothing is. */
	private @Nullable Prediction shown(double nowMs) {
		return watched && !outdated && trajectory != null ? predict(nowMs) : null;
	}

	private void update(double nowMs, @Nullable Prediction shown) {
		if (watched) {
			simulate(nowMs);
			continueFrom(nowMs, shown);
		} else {
			outdated = true;
		}
		watched = false;
	}

	private void simulate(double nowMs) {
		int ticks = (int) Math.ceil((MAX_EXTRAPOLATION_MS + leadMs) / MS_PER_TICK) + 1;
		// The newest sample is shown on its driver's screen right now minus its age and the lead
		double startTicksFromNow = -(nowMs - lastPacketMs + leadMs) / MS_PER_TICK;
		trajectory = Trajectory.simulate(samples.getLast(), MotionEstimate.of(samples), terrain, ticks, startTicksFromNow);
		outdated = false;
	}

	private Prediction uncorrected(double nowMs) {
		if (stale || trajectory == null) {
			Sample last = samples.getLast();
			return new Prediction(last.position(), last.yaw());
		}
		double ticks = (Math.min(nowMs - lastPacketMs, MAX_EXTRAPOLATION_MS) + leadMs) / MS_PER_TICK;
		return new Prediction(trajectory.position(ticks), trajectory.yaw(ticks));
	}

	private Prediction corrected(double nowMs) {
		Prediction base = uncorrected(nowMs);
		double remaining = Math.exp(-(nowMs - correctionStartMs) / CORRECTION_MS);
		Vec3 offset = correction.scale(remaining);
		if (offset.lengthSqr() > 1.0e-6) {
			offset = terrain.collide(base.position(), offset, List.of(), 0.0); // Fading out a correction mustn't put it inside a wall
		}
		return new Prediction(base.position().add(offset), base.yaw() + yawCorrection * remaining);
	}

	private void continueFrom(double nowMs, @Nullable Prediction shown) {
		correctionStartMs = nowMs;
		correction = Vec3.ZERO;
		yawCorrection = 0.0;
		if (shown != null) {
			Prediction base = uncorrected(nowMs);
			Vec3 jump = shown.position().subtract(base.position());
			if (jump.length() <= MAX_SMOOTHED_CORRECTION) {
				correction = jump;
				yawCorrection = wrapDegrees(shown.yaw() - base.yaw());
			}
		}
	}

	private static double wrapDegrees(double degrees) {
		return degrees - 360.0 * Math.floor((degrees + 180.0) / 360.0);
	}

	public record Prediction(Vec3 position, double yaw) {
	}
}
