package io.github.wiktorodoc.betterboats.boattest.client.pilot;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink.Truth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Relative to where you really are: beside you, or from beside into you and back out for ramming.
 *
 * <p>The only routes that are assisted: with the same boat, nobody can catch up with someone at full throttle.
 */
final class CompanionRoute implements Route {
	private static final double BESIDE = 3.0;
	private static final double RAM_FROM = 8.0;
	private static final int ATTACK_TICKS = 80;
	private static final int RETREAT_TICKS = 80;
	private static final double POSITION_PULL = 0.006;
	private static final double VELOCITY_PULL = 0.15;
	private static final double ASSIST = 0.03;
	private static final double MOVING_SPEED_SQR = 0.2 * 0.2;

	private final boolean ram;
	/** How much of the speed the ice takes away every tick. */
	private final double drag;
	private int ticks;

	CompanionRoute(boolean ram, double drag) {
		this.ram = ram;
		this.drag = drag;
	}

	@Override
	public Vec3 acceleration(Vec3 position, Vec3 velocity, @Nullable Truth player) {
		if (player == null) {
			return Vec3.ZERO;
		}
		Vec3 motion = new Vec3(player.velocity().x, 0.0, player.velocity().z);
		Vec3 ahead;
		if (motion.lengthSqr() > MOVING_SPEED_SQR) {
			ahead = motion.normalize();
		} else {
			double radians = Math.toRadians(player.yaw());
			ahead = new Vec3(-Math.sin(radians), 0.0, Math.cos(radians));
		}
		Vec3 side = new Vec3(ahead.z, 0.0, -ahead.x);

		double offset = BESIDE;
		if (ram) {
			int period = RETREAT_TICKS + ATTACK_TICKS;
			int direction = ticks / period % 2 == 0 ? 1 : -1;
			boolean attacking = ticks % period >= RETREAT_TICKS;
			// Aims slightly past you, to still push on contact
			offset = attacking ? -direction * 1.5 : direction * RAM_FROM;
			ticks++;
		}
		Vec3 error = player.position().add(side.scale(offset)).subtract(position);
		Vec3 acceleration = new Vec3(error.x, 0.0, error.z).scale(POSITION_PULL)
				.add(new Vec3(motion.x - velocity.x, 0.0, motion.z - velocity.z).scale(VELOCITY_PULL))
				.add(motion.scale(drag));
		return acceleration;
	}

	@Override
	public double assist() {
		return ASSIST;
	}
}
