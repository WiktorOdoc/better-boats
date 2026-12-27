package io.github.wiktorodoc.betterboats.client.track;

import io.github.wiktorodoc.betterboats.client.prediction.BoatPredictor;
import java.util.Optional;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.jspecify.annotations.Nullable;

/** What is known from packets about one player-driven boat. */
public final class BoatTrack {
	private final AbstractBoat boat;
	private final @Nullable OwnBoatTrack own;
	private final BoatPredictor predictor;
	private float packetYaw;
	private boolean leftPaddle;
	private boolean rightPaddle;

	BoatTrack(AbstractBoat boat, boolean drivenByYou) {
		this.boat = boat;
		this.own = drivenByYou ? new OwnBoatTrack(boat) : null;
		this.packetYaw = boat.getYRot();
		this.predictor = new BoatPredictor(new LevelTerrain(boat.level(), boat.getBbWidth(), boat.getBbHeight()));
		this.leftPaddle = boat.getPaddleState(0);
		this.rightPaddle = boat.getPaddleState(1);
		predictor.setPaddles(BoatTracker.nowMs(), leftPaddle, rightPaddle);
	}

	void tick(double nowMs) {
		if (own != null) {
			own.tick(nowMs, boat);
		}
	}

	/** @param yaw null if the packet had no rotation */
	void onMovement(double nowMs, boolean hasPosition, @Nullable Float yaw, PacketDelay echoDelay) {
		if (yaw != null) {
			packetYaw = yaw;
		}
		// The codec holds the last position the server sent, also for your own boat, which vanilla doesn't move
		Pose pose = new Pose(boat.getPositionCodec().getBase(), packetYaw);
		if (own != null) {
			own.onPacket(nowMs, pose, hasPosition, echoDelay);
		}
		// Also without a position, as that means the position is still the same
		predictor.addPosition(nowMs, pose.position(), pose.yaw(), DelayEstimator.estimate(this, echoDelay));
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

	public AbstractBoat boat() {
		return boat;
	}

	public @Nullable OwnBoatTrack own() {
		return own;
	}
}
