package io.github.wiktorodoc.betterboats.client.prediction;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A boat's simulated path from its newest sample on, one point per tick. */
final class Trajectory {
	private static final double EPSILON = 1.0e-7;
	/** Obstacles are looked for this much further than the boat can get. */
	private static final double OBSTACLE_MARGIN = 4.0;
	private static final double MAX_OBSTACLE_RADIUS = 96.0;

	private final Vec3[] positions;
	private final double[] yaws;

	private Trajectory(Vec3[] positions, double[] yaws) {
		this.positions = positions;
		this.yaws = yaws;
	}

	/** @param startTicksFromNow when the start sample was on its driver's screen, so usually negative */
	static Trajectory simulate(Sample start, MotionEstimate motion, Terrain terrain, int ticks, double startTicksFromNow) {
		Vec3[] positions = new Vec3[ticks + 1];
		double[] yaws = new double[ticks + 1];
		positions[0] = start.position();
		yaws[0] = start.yaw();

		Vec3 position = start.position();
		Vec3 velocity = motion.velocity();
		double yaw = start.yaw();
		double yawRate = motion.yawRate();
		Terrain.Surface surface = new Terrain.Surface(start.friction(), start.supported());
		// As far as the boat could get at its top speed (about 4 blocks per tick), or where obstacles could come from
		double reach = Math.min((velocity.length() + 4.0) * ticks + OBSTACLE_MARGIN, MAX_OBSTACLE_RADIUS);
		List<Terrain.Obstacle> obstacles = terrain.obstacles(start.position(), reach);
		double turn = motion.turn();
		for (int tick = 1; tick <= ticks; tick++) {
			turn *= MotionEstimate.STEERING_KEPT;
			// Like vanilla: the turn speed slows down like the boat, and turn keys change it by up to 1 every tick
			yawRate = Math.clamp(yawRate * surface.friction() + turn, -MotionEstimate.MAX_YAW_RATE, MotionEstimate.MAX_YAW_RATE);
			yaw += yawRate;
			Vec3 thrust = BoatPhysics.acceleration(start.thrust(), yaw);
			double verticalSpeed = surface.supported() ? 0.0 : velocity.y - BoatPhysics.GRAVITY;
			velocity = new Vec3(velocity.x * surface.friction() + thrust.x, verticalSpeed, velocity.z * surface.friction() + thrust.z);

			Vec3 moved = terrain.collide(position, velocity, obstacles, startTicksFromNow + tick);
			position = position.add(moved);
			velocity = new Vec3(
					Math.abs(moved.x - velocity.x) > EPSILON ? 0.0 : velocity.x,
					Math.abs(moved.y - velocity.y) > EPSILON ? 0.0 : velocity.y,
					Math.abs(moved.z - velocity.z) > EPSILON ? 0.0 : velocity.z);
			surface = terrain.surfaceAt(position);

			positions[tick] = position;
			yaws[tick] = yaw;
		}
		return new Trajectory(positions, yaws);
	}

	Vec3 position(double ticks) {
		double clamped = Math.clamp(ticks, 0.0, positions.length - 1.0);
		int before = Math.min((int) clamped, positions.length - 2);
		return positions[before].lerp(positions[before + 1], clamped - before);
	}

	double yaw(double ticks) {
		double clamped = Math.clamp(ticks, 0.0, yaws.length - 1.0);
		int before = Math.min((int) clamped, yaws.length - 2);
		return yaws[before] + (yaws[before + 1] - yaws[before]) * (clamped - before);
	}
}
