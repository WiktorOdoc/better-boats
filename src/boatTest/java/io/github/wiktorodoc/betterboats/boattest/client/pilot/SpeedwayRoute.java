package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink.Truth;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Laps of the race track in boat-test/speedway, anticlockwise along a racing line. Slows down before corners, as far
 * as the ice lets it, and steers towards a point ahead on the line, so it finds back after being pushed off.
 */
final class SpeedwayRoute implements Route {
	private static final String LINE_FILE = "/boattest/speedway_line.txt";
	/** Sideways acceleration that turns the boat in corners, in blocks per tick squared, below the full thrust. */
	private static final double CORNER_GRIP = 0.03;
	/** Slowing down while turned across, in blocks per tick squared. */
	private static final double BRAKING = 0.012;
	/** Neighbours on each side for the corner radius: 4 points are 8 blocks. */
	private static final int RADIUS_SPAN = 4;
	private static final double LOOKAHEAD_BLOCKS = 5.0;
	private static final double LOOKAHEAD_TICKS = 6.0;
	private static final double VELOCITY_PULL = 0.25;
	private static final int SEARCH_BEHIND = 10;
	private static final int SEARCH_AHEAD = 40;
	/** Further from the line than this, the whole line is searched. */
	private static final double LOST_DISTANCE = 12.0;

	private static @Nullable List<Vec3> center;

	private final Vec3[] line;
	/** In blocks per tick, for each point of the line. */
	private final double[] speeds;
	private final double spacing;
	private final double drag;
	private int index;

	/**
	 * @param maxSpeed in blocks per tick
	 * @param inwards blocks to the inside of the racing line, for a second boat
	 */
	SpeedwayRoute(double maxSpeed, double drag, double inwards) {
		this.line = offset(center(), inwards);
		this.spacing = line[0].distanceTo(line[1]);
		this.speeds = speeds(line, maxSpeed);
		this.drag = drag;
	}

	@Override
	public Vec3 acceleration(Vec3 position, Vec3 velocity, @Nullable Truth player) {
		index = nearest(position);
		double ahead = LOOKAHEAD_BLOCKS + velocity.horizontalDistance() * LOOKAHEAD_TICKS;
		Vec3 target = line[(index + (int) Math.ceil(ahead / spacing)) % line.length];
		Vec3 toTarget = new Vec3(target.x - position.x, 0.0, target.z - position.z);
		if (toTarget.lengthSqr() < 1.0e-6) {
			return Vec3.ZERO;
		}
		Vec3 wanted = toTarget.normalize().scale(speeds[index]);
		return wanted.subtract(velocity).scale(VELOCITY_PULL).add(velocity.scale(drag));
	}

	/** Only a bit back and ahead of the last point, so crossings and the other side of the track never count. */
	private int nearest(Vec3 position) {
		int best = -1;
		double bestDistance = Double.MAX_VALUE;
		for (int i = -SEARCH_BEHIND; i <= SEARCH_AHEAD; i++) {
			int candidate = Math.floorMod(index + i, line.length);
			double distance = horizontalDistanceSqr(line[candidate], position);
			if (distance < bestDistance) {
				bestDistance = distance;
				best = candidate;
			}
		}
		if (bestDistance > LOST_DISTANCE * LOST_DISTANCE) {
			for (int candidate = 0; candidate < line.length; candidate++) {
				double distance = horizontalDistanceSqr(line[candidate], position);
				if (distance < bestDistance) {
					bestDistance = distance;
					best = candidate;
				}
			}
		}
		return best;
	}

	private static double horizontalDistanceSqr(Vec3 a, Vec3 b) {
		return (a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z);
	}

	/** As fast as the corners allow, and slowing down early enough for them. */
	private static double[] speeds(Vec3[] line, double maxSpeed) {
		int n = line.length;
		double[] speeds = new double[n];
		for (int i = 0; i < n; i++) {
			double radius = radius(line[Math.floorMod(i - RADIUS_SPAN, n)], line[i], line[(i + RADIUS_SPAN) % n]);
			speeds[i] = Math.min(maxSpeed, Math.sqrt(CORNER_GRIP * radius));
		}
		// Twice around, as it's a loop
		for (int pass = 0; pass < 2 * n; pass++) {
			int i = Math.floorMod(-pass, n);
			int next = (i + 1) % n;
			double distance = line[i].distanceTo(line[next]);
			speeds[i] = Math.min(speeds[i], Math.sqrt(speeds[next] * speeds[next] + 2.0 * BRAKING * distance));
		}
		return speeds;
	}

	private static double radius(Vec3 a, Vec3 b, Vec3 c) {
		double area = Math.abs((b.x - a.x) * (c.z - a.z) - (c.x - a.x) * (b.z - a.z)) / 2.0;
		if (area < 1.0e-6) {
			return Double.MAX_VALUE;
		}
		return a.distanceTo(b) * b.distanceTo(c) * c.distanceTo(a) / (4.0 * area);
	}

	/** Anticlockwise, so the inside is to the left. */
	private static Vec3[] offset(List<Vec3> center, double inwards) {
		int n = center.size();
		Vec3[] line = new Vec3[n];
		for (int i = 0; i < n; i++) {
			Vec3 tangent = center.get((i + 1) % n).subtract(center.get(Math.floorMod(i - 1, n))).normalize();
			Vec3 left = new Vec3(tangent.z, 0.0, -tangent.x);
			line[i] = center.get(i).add(left.scale(inwards));
		}
		return line;
	}

	private static synchronized List<Vec3> center() {
		if (center == null) {
			List<Vec3> points = new ArrayList<>();
			try (InputStream stream = SpeedwayRoute.class.getResourceAsStream(LINE_FILE)) {
				if (stream == null) {
					throw new IllegalStateException("Missing " + LINE_FILE);
				}
				BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
				String text;
				while ((text = reader.readLine()) != null) {
					if (text.isBlank() || text.startsWith("#")) {
						continue;
					}
					String[] parts = text.trim().split("\\s+");
					points.add(new Vec3(Double.parseDouble(parts[0]), 0.0, Double.parseDouble(parts[1])));
				}
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			center = List.copyOf(points);
		}
		return center;
	}
}
