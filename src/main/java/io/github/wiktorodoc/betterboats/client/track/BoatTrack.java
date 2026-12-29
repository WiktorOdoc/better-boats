package io.github.wiktorodoc.betterboats.client.track;

import io.github.wiktorodoc.betterboats.client.prediction.BoatPredictor;
import java.util.Optional;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** What is known from packets about one player-driven boat. */
public final class BoatTrack {
	private final AbstractBoat boat;
	private final @Nullable OwnBoatTrack own;
	private final BoatPredictor predictor;
	/** Where vanilla shows it, from the same packets: for red ghosts, and as others see it. */
	private final VanillaInterpolation vanilla;
	/** When the boat gets to where its last tick put it, on its driver's screen, and how fast it drives then. */
	private double endMs;
	private Vec3 velocity = Vec3.ZERO;
	private float packetYaw;
	private boolean leftPaddle;
	private boolean rightPaddle;

	BoatTrack(AbstractBoat boat, boolean drivenByYou) {
		this.boat = boat;
		this.own = drivenByYou ? new OwnBoatTrack() : null;
		this.packetYaw = boat.getYRot();
		this.vanilla = new VanillaInterpolation(new Pose(boat.position(), boat.getYRot()));
		this.predictor = new BoatPredictor(new LevelTerrain(boat, drivenByYou));
		this.leftPaddle = boat.getPaddleState(0);
		this.rightPaddle = boat.getPaddleState(1);
		predictor.setPaddles(BoatTracker.nowMs(), leftPaddle, rightPaddle);
	}

	void tick(double nowMs) {
		vanilla.tick();
		if (own != null) {
			own.tick(nowMs, boat);
		}
	}

	/**
	 * Puts the boat where it is predicted to be, for the rest of this tick. One tick ahead, as rendering goes from the
	 * last tick's position to this one during the next tick. Moving the entity also moves its hitbox.
	 *
	 * @param tickMs when this tick was due
	 */
	void place(double tickMs) {
		endMs = tickMs + BoatTracker.MS_PER_TICK;
		if (own != null) {
			velocity = boat.getDeltaMovement();
			return; // You put it there yourself
		}
		if (!predictor.hasPrediction()) {
			return;
		}
		BoatPredictor.Prediction prediction = predictor.predict(tickMs + BoatTracker.MS_PER_TICK);
		boat.setPos(prediction.position());
		boat.setYRot((float) prediction.yaw());
		velocity = predictor.velocity(endMs);
		// Vanilla's own interpolation towards the last packet would otherwise keep adjusting its target to our moves
		boat.getInterpolation().cancel();
	}

	/** Gives a placed boat back to vanilla, which moves it to where the server last said it is. */
	void release() {
		if (own == null && !boat.isRemoved()) {
			boat.moveOrInterpolateTo(boat.getPositionCodec().getBase(), packetYaw, boat.getXRot());
		}
	}

	/** @param yaw null if the packet had no rotation */
	void onMovement(double nowMs, boolean hasPosition, @Nullable Float yaw, PacketDelay echoDelay, PingMonitor pings) {
		if (yaw != null) {
			packetYaw = yaw;
		}
		// The codec holds the last position the server sent, also for your own boat, which vanilla doesn't move
		Pose pose = new Pose(boat.getPositionCodec().getBase(), packetYaw);
		vanilla.moveTo(pose);
		if (own != null) {
			own.onPacket(nowMs, pose, hasPosition, echoDelay);
		}
		// Also without a position, as that means the position is still the same
		predictor.addPosition(nowMs, pose.position(), pose.yaw(), DelayEstimator.estimate(this, echoDelay, pings));
	}

	/**
	 * From packets rather than the entity, whose paddles are your current input for the boat you drive.
	 *
	 * @param left null if unchanged
	 * @param right null if unchanged
	 */
	void onPaddles(double nowMs, @Nullable Boolean left, @Nullable Boolean right) {
		if (left != null) {
			leftPaddle = left;
		}
		if (right != null) {
			rightPaddle = right;
		}
		predictor.setPaddles(nowMs, leftPaddle, rightPaddle);
	}

	/** Where the boat probably is on its driver's screen. Empty until the first packet. */
	public Optional<Pose> predicted(double nowMs) {
		if (!predictor.hasPrediction()) {
			return Optional.empty();
		}
		BoatPredictor.Prediction prediction = predictor.predict(nowMs);
		return Optional.of(new Pose(prediction.position(), (float) prediction.yaw()));
	}

	/** From where the entity is to where the boat is at that time, as entities only move once per tick. */
	Vec3 movedSinceTick(double nowMs) {
		return velocity.scale(Math.clamp((nowMs - endMs) / BoatTracker.MS_PER_TICK, -2.0, 2.0));
	}

	/** Like {@link #movedSinceTick}, from the last tick. In blocks per tick. */
	Vec3 velocityAtTick() {
		return velocity;
	}

	/** In blocks per tick. Only after {@link #predicted} wasn't empty. */
	Vec3 velocity(double nowMs) {
		return predictor.velocity(nowMs);
	}

	public VanillaInterpolation vanilla() {
		return vanilla;
	}

	public AbstractBoat boat() {
		return boat;
	}

	public @Nullable OwnBoatTrack own() {
		return own;
	}
}
