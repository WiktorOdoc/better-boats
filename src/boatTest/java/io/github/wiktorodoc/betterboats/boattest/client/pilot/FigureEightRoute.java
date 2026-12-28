package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink.Truth;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Two touching circles, as small as the ice allows at that speed. */
final class FigureEightRoute implements Route {
	// Some in reserve for corrections
	private static final double USABLE_THRUST = 0.034;
	private static final double MIN_RADIUS = 20.0;
	private static final double RADIUS_PULL = 0.0025;
	private static final double RADIUS_DAMPING = 0.08;
	private static final double SPEED_PULL = 0.1;
	private static final double FULL_CIRCLE = 2.0 * Math.PI;

	private final Vec3 start;
	private final double speed;
	private final double radius;
	/** How much of the speed the ice takes away every tick. */
	private final double drag;
	private int side = 1;
	private double travelled;
	private double lastAngle = Double.NaN;

	FigureEightRoute(Vec3 start, double speed, double drag) {
		this.start = start;
		this.speed = speed;
		this.drag = drag;
		double forTurning = Math.sqrt(Math.max(1.0e-4, USABLE_THRUST * USABLE_THRUST - speed * drag * speed * drag));
		this.radius = Math.max(MIN_RADIUS, speed * speed / forTurning);
	}

	@Override
	public Vec3 acceleration(Vec3 position, Vec3 velocity, @Nullable Truth player) {
		Vec3 center = start.add(side * radius, 0.0, 0.0);
		Vec3 outwards = new Vec3(position.x - center.x, 0.0, position.z - center.z);
		double distance = Math.max(1.0, outwards.length());
		outwards = outwards.scale(1.0 / distance);
		Vec3 forwards = new Vec3(outwards.z * side, 0.0, -outwards.x * side); // Leaves the start towards +Z

		double angle = Math.atan2(outwards.z, outwards.x);
		if (!Double.isNaN(lastAngle)) {
			travelled += Mth.wrapDegrees(Math.toDegrees(angle - lastAngle)) * Math.PI / 180.0 * -side;
		}
		lastAngle = angle;
		if (travelled >= FULL_CIRCLE) {
			side = -side;
			travelled = 0.0;
			lastAngle = Double.NaN;
		}

		double along = velocity.dot(forwards);
		double apart = velocity.dot(outwards);
		double inwards = Math.clamp(along * along / radius + (distance - radius) * RADIUS_PULL + apart * RADIUS_DAMPING,
				-Steering.MAX_THRUST, Steering.MAX_THRUST);
		double remaining = Math.sqrt(Steering.MAX_THRUST * Steering.MAX_THRUST - inwards * inwards);
		double push = Math.clamp((speed - along) * SPEED_PULL + along * drag, -remaining, remaining);
		return outwards.scale(-inwards).add(forwards.scale(push));
	}
}
