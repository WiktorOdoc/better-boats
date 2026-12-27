package io.github.wiktorodoc.betterboats.client.prediction;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * Predicts where a boat is on its driver's screen right now, from nothing but the packets received about it.
 *
 * <p>On every packet the motion is estimated again and simulated forward by the packet's age. The jump between the
 * old and new prediction is faded out instead of shown.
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

	private final Terrain terrain;
	private final List<Sample> samples = new ArrayList<>();

	private double thrust;
	private double leadMs;
	private double lastPacketMs;
	private Trajectory trajectory;
	private boolean stale;
	private Vec3 correction = Vec3.ZERO;
	private double yawCorrection;
	private double correctionStartMs;

	public BoatPredictor(Terrain terrain) {
		this.terrain = terrain;
	}

	public boolean hasPrediction() {
		return trajectory != null;
	}

	/**
	 * @param delayMs how old positions are when they arrive
	 */
	public void addPosition(double nowMs, Vec3 position, float yaw, double delayMs) {
		Prediction shown = hasPrediction() ? predict(nowMs) : null;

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
					samples.add(new Sample(nowMs - PACKET_INTERVAL_MS, previous.position(), previous.yaw(),
							previous.thrust(), previous.friction(), previous.supported()));
				}
			}
		}

		Terrain.Surface surface = terrain.surfaceAt(position);
		samples.add(new Sample(nowMs, position, unwrappedYaw, thrust, surface.friction(), surface.supported()));
		samples.removeIf(sample -> sample.timeMs() < nowMs - MotionEstimate.WINDOW_MS - 10.0);

		lastPacketMs = nowMs;
		stale = false;
		// The driver's screen is a tick behind their simulation, because of partial tick rendering
		leadMs = Math.clamp(delayMs - MS_PER_TICK, 0.0, MAX_LEAD_MS);
		simulate();
		continueFrom(nowMs, shown);
	}

	public void setPaddles(double nowMs, boolean left, boolean right) {
		double newThrust = BoatPhysics.thrust(left, right);
		if (newThrust == thrust) {
			return;
		}
		thrust = newThrust;
		if (samples.isEmpty()) {
			return;
		}
		Prediction shown = predict(nowMs);
		// The server sends paddle changes right after the position of the same tick
		samples.set(samples.size() - 1, samples.getLast().withThrust(thrust));
		simulate();
		continueFrom(nowMs, shown);
	}

	/** Requires {@link #hasPrediction()}. */
	public Prediction predict(double nowMs) {
		if (!stale && nowMs - lastPacketMs > STALE_MS) {
			Prediction shown = corrected(nowMs);
			stale = true;
			continueFrom(nowMs, shown);
		}
		return corrected(nowMs);
	}

	private void simulate() {
		int ticks = (int) Math.ceil((MAX_EXTRAPOLATION_MS + leadMs) / MS_PER_TICK) + 1;
		trajectory = Trajectory.simulate(samples.getLast(), MotionEstimate.of(samples), terrain, ticks);
	}

	private Prediction uncorrected(double nowMs) {
		if (stale) {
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
			offset = terrain.collide(base.position(), offset); // Fading out a correction mustn't put it inside a wall
		}
		return new Prediction(base.position().add(offset), base.yaw() + yawCorrection * remaining);
	}

	private void continueFrom(double nowMs, Prediction shown) {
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
