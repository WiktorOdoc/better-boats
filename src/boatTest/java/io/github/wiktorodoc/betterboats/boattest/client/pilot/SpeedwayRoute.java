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
 * Your autopilot's laps of the speedway, anticlockwise along a racing line: outside on the straights, to the apex and back out in
 * each U-turn.
 *
 * <p>Each tick it asks for the sideways acceleration the line's bend needs at the current speed, corrected by how far
 * off the line the boat is. Below the speed for the bend ahead, it goes full throttle with the rest of the thrust.
 * Above, it coasts, as it never thrusts backwards: turning the boat around to brake makes it wobble. Too fast into a
 * corner it slides wide like a driver would, and comes back to the line after.
 */
final class SpeedwayRoute implements Route {
	private static final String LINE_FILE = "/boattest/speedway_line.txt";
	/** Sideways acceleration for the bends, in blocks per tick squared: all of the thrust, coasting through them. */
	private static final double CORNER_GRIP = 0.040;
	/** How fast speed is lost without thrust, for slowing down before corners, in blocks per tick squared. */
	private static final double COASTING = 0.015;
	/** Neighbours on each side for the bend: 3 points are 6 blocks. */
	private static final int BEND_SPAN = 3;
	/** The boat needs a few ticks to turn towards where it should push, so the bend is taken from ahead. */
	private static final double PREVIEW_TICKS = 5.0;
	private static final double LINE_PULL = 0.003;
	private static final double SIDEWAYS_DAMPING = 0.06;
	private static final int SEARCH_BEHIND = 10;
	private static final int SEARCH_AHEAD = 40;
	/** Further from the line than this, the whole line is searched. */
	private static final double LOST_DISTANCE = 12.0;
	/** Kept from the edge of the ice when driving a line further inside. */
	private static final double EDGE_ROOM = 0.5;

	private static @Nullable List<double[]> racingLine;

	private final Vec3[] line;
	/** Towards the inside, positive in the anticlockwise corners. */
	private final double[] bends;
	/** In blocks per tick. */
	private final double[] speeds;
	private final double spacing;
	private int index;
	/** Owed ticks of sideways thrust while coasting. */
	private double sidewaysTicks;

	/**
	 * @param maxSpeed in blocks per tick
	 * @param inwards blocks to the inside of the racing line, for a second boat, as far as the ice goes
	 */
	SpeedwayRoute(double maxSpeed, double inwards) {
		this.line = offset(racingLine(), inwards);
		this.spacing = line[0].distanceTo(line[1]);
		this.bends = bends(line);
		this.speeds = speeds(line, bends, maxSpeed);
	}

	@Override
	public Vec3 acceleration(Vec3 position, Vec3 velocity, @Nullable Truth player) {
		index = nearest(position);
		Vec3 from = line[index];
		Vec3 to = line[(index + 1) % line.length];
		Vec3 along = new Vec3(to.x - from.x, 0.0, to.z - from.z).normalize();
		Vec3 left = new Vec3(along.z, 0.0, -along.x);
		double offLine = new Vec3(position.x - from.x, 0.0, position.z - from.z).dot(left);
		double forwardSpeed = velocity.dot(along);
		double sidewaysSpeed = velocity.dot(left);

		int ahead = (index + (int) Math.round(Math.max(0.0, forwardSpeed) * PREVIEW_TICKS / spacing)) % line.length;
		double sideways = forwardSpeed * forwardSpeed * bends[ahead] - offLine * LINE_PULL - sidewaysSpeed * SIDEWAYS_DAMPING;
		sideways = Math.clamp(sideways, -Steering.MAX_THRUST, Steering.MAX_THRUST);
		if (forwardSpeed < speeds[ahead]) {
			// Full throttle, split between turning and speeding up, as the forward key only knows full thrust
			double forward = Math.sqrt(Steering.MAX_THRUST * Steering.MAX_THRUST - sideways * sideways);
			return along.scale(forward).add(left.scale(sideways));
		}
		// Coasting: the push for turning in whole ticks of full thrust, as many as it adds up to
		sidewaysTicks += Math.abs(sideways) / Steering.MAX_THRUST;
		if (sidewaysTicks < 1.0) {
			return Vec3.ZERO;
		}
		sidewaysTicks -= 1.0;
		return left.scale(Math.signum(sideways) * Steering.MAX_THRUST);
	}

	/** Only a bit back and ahead of the last point, so the other side of the track never counts. */
	private int nearest(Vec3 position) {
		int best = index;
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

	/** 1 / radius, positive when bending left, which is inwards. */
	private static double[] bends(Vec3[] line) {
		int n = line.length;
		double[] bends = new double[n];
		for (int i = 0; i < n; i++) {
			Vec3 a = line[Math.floorMod(i - BEND_SPAN, n)];
			Vec3 b = line[i];
			Vec3 c = line[(i + BEND_SPAN) % n];
			double cross = (b.x - a.x) * (c.z - b.z) - (b.z - a.z) * (c.x - b.x);
			bends[i] = -2.0 * cross / (a.distanceTo(b) * b.distanceTo(c) * c.distanceTo(a));
		}
		return bends;
	}

	/** As fast as the bends allow, and letting off early enough before them. */
	private static double[] speeds(Vec3[] line, double[] bends, double maxSpeed) {
		int n = line.length;
		double[] speeds = new double[n];
		for (int i = 0; i < n; i++) {
			speeds[i] = Math.min(maxSpeed, Math.sqrt(CORNER_GRIP / Math.max(Math.abs(bends[i]), 1.0e-6)));
		}
		// Twice around, as it's a loop
		for (int pass = 0; pass < 2 * n; pass++) {
			int i = Math.floorMod(-pass, n);
			int next = (i + 1) % n;
			speeds[i] = Math.min(speeds[i], Math.sqrt(speeds[next] * speeds[next] + 2.0 * COASTING * line[i].distanceTo(line[next])));
		}
		return speeds;
	}

	/** Anticlockwise, so the inside is to the left. */
	private static Vec3[] offset(List<double[]> points, double inwards) {
		int n = points.size();
		Vec3[] line = new Vec3[n];
		for (int i = 0; i < n; i++) {
			double[] point = points.get(i);
			double[] before = points.get(Math.floorMod(i - 1, n));
			double[] after = points.get((i + 1) % n);
			Vec3 along = new Vec3(after[0] - before[0], 0.0, after[1] - before[1]).normalize();
			double shift = inwards > 0.0 ? Math.min(inwards, point[2] - EDGE_ROOM) : Math.max(inwards, -(point[3] - EDGE_ROOM));
			line[i] = new Vec3(point[0] + along.z * shift, 0.0, point[1] - along.x * shift);
		}
		if (inwards == 0.0) {
			return line;
		}
		// Where the room ran out, the shifted line has corners
		Vec3[] smooth = new Vec3[n];
		for (int i = 0; i < n; i++) {
			smooth[i] = line[Math.floorMod(i - 1, n)].add(line[i].scale(2.0)).add(line[(i + 1) % n]).scale(0.25);
		}
		return smooth;
	}

	/** x, z, room to the left, room to the right. */
	private static synchronized List<double[]> racingLine() {
		if (racingLine == null) {
			List<double[]> points = new ArrayList<>();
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
					double[] point = new double[4];
					for (int i = 0; i < 4; i++) {
						point[i] = i < parts.length ? Double.parseDouble(parts[i]) : 0.0;
					}
					points.add(point);
				}
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			racingLine = List.copyOf(points);
		}
		return racingLine;
	}
}
