package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A smooth closed curve through a few points: a periodic cubic spline, so also its bend changes without jumps. */
final class ClosedCurve {
	private static final int STEPS_PER_BLOCK = 8;
	private static final int SOLVER_ROUNDS = 40;
	/** Neighbours on each side for the bend, in blocks. */
	private static final int BEND_SPAN = 2;

	private ClosedCurve() {
	}

	/**
	 * @param points x and z
	 * @return one point per block along the curve
	 */
	static Vec3[] through(double[][] points) {
		int n = points.length;
		double[] lengths = new double[n];
		for (int i = 0; i < n; i++) {
			double[] next = points[(i + 1) % n];
			lengths[i] = Math.hypot(next[0] - points[i][0], next[1] - points[i][1]);
		}
		double[] curveX = secondDerivatives(points, lengths, 0);
		double[] curveZ = secondDerivatives(points, lengths, 1);
		List<Vec3> fine = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			int steps = (int) Math.ceil(lengths[i] * STEPS_PER_BLOCK);
			for (int step = 0; step < steps; step++) {
				double part = (double) step / steps;
				fine.add(new Vec3(between(points, lengths, curveX, 0, i, part), 0.0, between(points, lengths, curveZ, 1, i, part)));
			}
		}
		double[] travelled = new double[fine.size() + 1];
		for (int i = 0; i < fine.size(); i++) {
			travelled[i + 1] = travelled[i] + fine.get(i).distanceTo(fine.get((i + 1) % fine.size()));
		}
		double length = travelled[fine.size()];
		Vec3[] curve = new Vec3[(int) Math.round(length)];
		int at = 0;
		for (int i = 0; i < curve.length; i++) {
			double distance = length * i / curve.length;
			while (travelled[at + 1] < distance) {
				at++;
			}
			double part = (distance - travelled[at]) / (travelled[at + 1] - travelled[at]);
			curve[i] = fine.get(at).lerp(fine.get((at + 1) % fine.size()), part);
		}
		return curve;
	}

	/** 1 / radius at each point of a curve in blocks, averaged over a few of them. Positive when bending left. */
	static double[] bends(Vec3[] curve) {
		int n = curve.length;
		double[] exact = new double[n];
		for (int i = 0; i < n; i++) {
			Vec3 a = curve[Math.floorMod(i - BEND_SPAN, n)];
			Vec3 b = curve[i];
			Vec3 c = curve[(i + BEND_SPAN) % n];
			double cross = (b.x - a.x) * (c.z - b.z) - (b.z - a.z) * (c.x - b.x);
			exact[i] = -2.0 * cross / (a.distanceTo(b) * b.distanceTo(c) * c.distanceTo(a));
		}
		double[] bends = new double[n];
		for (int i = 0; i < n; i++) {
			for (int j = -BEND_SPAN; j <= BEND_SPAN; j++) {
				bends[i] += exact[Math.floorMod(i + j, n)] / (2 * BEND_SPAN + 1);
			}
		}
		return bends;
	}

	private static double between(double[][] points, double[] lengths, double[] curve, int axis, int i, double part) {
		int next = (i + 1) % points.length;
		double rest = 1.0 - part;
		return rest * points[i][axis] + part * points[next][axis]
				+ ((rest * rest * rest - rest) * curve[i] + (part * part * part - part) * curve[next]) * lengths[i] * lengths[i] / 6.0;
	}

	/** What makes the pieces meet without kinks. Solved by repeating, which is exact enough after a few rounds. */
	private static double[] secondDerivatives(double[][] points, double[] lengths, int axis) {
		int n = points.length;
		double[] result = new double[n];
		for (int round = 0; round < SOLVER_ROUNDS; round++) {
			for (int i = 0; i < n; i++) {
				int before = Math.floorMod(i - 1, n);
				int next = (i + 1) % n;
				double change = (points[next][axis] - points[i][axis]) / lengths[i] - (points[i][axis] - points[before][axis]) / lengths[before];
				result[i] = (6.0 * change - lengths[before] * result[before] - lengths[i] * result[next]) / (2.0 * (lengths[before] + lengths[i]));
			}
		}
		return result;
	}
}
