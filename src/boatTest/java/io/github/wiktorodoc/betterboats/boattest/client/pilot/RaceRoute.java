package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink.Truth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Laps of the speedway, anticlockwise, at full throttle along a smooth curve through a few waypoints.
 *
 * <p>The curve is a guide, not a rail: the boat is only pulled back gently, so it keeps its speed and isn't steered all
 * the time. The waypoints are where that was fastest in a simulation of the track, which includes turning in early and
 * drifting through the whole bend. The lines are more than a boat apart everywhere, so the riders don't touch each other.
 */
final class RaceRoute implements Route {
	/** Half a lap each, from the start line's straight to the other one. The track's other half is the same, turned around. */
	private static final double[][] INSIDE = {
			{-137.5, -97.1}, {-85.8, -101.8}, {-55.9, -112.0}, {-33.1, -143.5}, {-56.6, -174.4}, {-85.9, -184.9}};
	/** Into the bends close to the inside line, and out of them close to the outside line. */
	private static final double[][] BETWEEN = {
			{-137.5, -92.0}, {-92.7, -96.4}, {-69.7, -102.6}, {-44.6, -115.5}, {-25.5, -143.5}, {-38.5, -174.9}, {-66.7, -189.1}, {-92.5, -193.5}};
	/** Along the fence on the straights, and wide out of the bends. */
	private static final double[][] OUTSIDE = {
			{-137.5, -87.0}, {-92.2, -88.9}, {-65.8, -96.5}, {-38.7, -112.2}, {-19.9, -143.5}, {-34.3, -177.2}, {-64.5, -192.5}, {-92.3, -197.5}};
	private static final double CENTER_X = -137.5;
	private static final double CENTER_Z = -143.5;

	/** The boat needs a few ticks to turn towards where it should push, so the bend is taken from ahead. */
	private static final double PREVIEW_TICKS = 7.0;
	private static final double LINE_PULL = 0.003;
	private static final double SIDEWAYS_DAMPING = 0.08;
	/** The most of the thrust that is used to get back to the line. */
	private static final double MAX_CORRECTION = 0.012;
	/** How far backwards the boat points when it's too fast for the bend. */
	private static final double BRAKING = 0.5;
	private static final int SEARCH_BEHIND = 6;
	private static final int SEARCH_AHEAD = 12;
	/** Further from the line than this, the whole line is searched. */
	private static final double LOST_DISTANCE = 25.0;

	/** One point per block. */
	private final Vec3[] line;
	/** 1 / radius, positive when bending left, which is inwards. */
	private final double[] bends;
	private final double maxSpeed;
	private int index = -1;

	private RaceRoute(double[][] half, double maxSpeed) {
		int n = half.length;
		double[][] points = new double[2 * n][];
		for (int i = 0; i < n; i++) {
			points[i] = half[i];
			points[n + i] = new double[] {2.0 * CENTER_X - half[i][0], 2.0 * CENTER_Z - half[i][1]};
		}
		this.line = ClosedCurve.through(points);
		this.bends = ClosedCurve.bends(line);
		this.maxSpeed = maxSpeed;
	}

	/** @param maxSpeed in blocks per tick */
	static RaceRoute inside(double maxSpeed) {
		return new RaceRoute(INSIDE, maxSpeed);
	}

	/** @param maxSpeed in blocks per tick */
	static RaceRoute outside(double maxSpeed) {
		return new RaceRoute(OUTSIDE, maxSpeed);
	}

	/** @param maxSpeed in blocks per tick */
	static RaceRoute between(double maxSpeed) {
		return new RaceRoute(BETWEEN, maxSpeed);
	}

	@Override
	public Vec3 acceleration(Vec3 position, Vec3 velocity, @Nullable Truth player) {
		index = nearest(position);
		Vec3 along = at(index + 1).subtract(at(index - 1)).normalize();
		Vec3 left = new Vec3(along.z, 0.0, -along.x);
		double offLine = new Vec3(position.x - line[index].x, 0.0, position.z - line[index].z).dot(left);
		double forwardSpeed = velocity.dot(along);
		double sidewaysSpeed = velocity.dot(left);

		int ahead = Math.floorMod(index + (int) Math.round(Math.max(0.0, forwardSpeed) * PREVIEW_TICKS), line.length);
		double correction = Math.clamp(offLine * LINE_PULL + sidewaysSpeed * SIDEWAYS_DAMPING, -MAX_CORRECTION, MAX_CORRECTION);
		double wanted = (forwardSpeed * forwardSpeed * bends[ahead] - correction) / Steering.MAX_THRUST;
		double sideways = Math.clamp(wanted, -1.0, 1.0);
		double tooMuch = Math.abs(wanted) - 1.0;
		double forward = tooMuch > 0.0 ? -Math.min(BRAKING, tooMuch * BRAKING) : Math.sqrt(1.0 - sideways * sideways);
		Vec3 direction = along.scale(forward).add(left.scale(sideways)).normalize();
		// Too short for holding forward, but it still tells where to point
		return direction.scale(forwardSpeed > maxSpeed ? Steering.MAX_THRUST * 0.1 : Steering.MAX_THRUST);
	}

	@Override
	public boolean isCalm() {
		return true;
	}

	private Vec3 at(int i) {
		return line[Math.floorMod(i, line.length)];
	}

	/** Only a bit back and ahead of the last point, so the other side of the track never counts. */
	private int nearest(Vec3 position) {
		int best = index < 0 ? -1 : nearest(position, index - SEARCH_BEHIND, index + SEARCH_AHEAD);
		if (best < 0 || distanceSqr(best, position) > LOST_DISTANCE * LOST_DISTANCE) {
			best = nearest(position, 0, line.length - 1);
		}
		return best;
	}

	private int nearest(Vec3 position, int from, int to) {
		int best = Math.floorMod(from, line.length);
		for (int i = from + 1; i <= to; i++) {
			int candidate = Math.floorMod(i, line.length);
			if (distanceSqr(candidate, position) < distanceSqr(best, position)) {
				best = candidate;
			}
		}
		return best;
	}

	private double distanceSqr(int i, Vec3 position) {
		double x = line[i].x - position.x;
		double z = line[i].z - position.z;
		return x * x + z * z;
	}
}
