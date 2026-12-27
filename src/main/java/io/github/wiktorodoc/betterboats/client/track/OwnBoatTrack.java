package io.github.wiktorodoc.betterboats.client.track;

import java.util.OptionalDouble;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;

/** The boat you drive, with what's needed to show and measure how others see it. */
public final class OwnBoatTrack {
	private static final double STATS_WINDOW_MS = 3000.0;

	private final VanillaInterpolation vanilla;
	private final OwnBoatHistory history = new OwnBoatHistory();
	private final RollingStat vanillaError = new RollingStat(STATS_WINDOW_MS);
	private final RollingStat vanillaMsBehind = new RollingStat(STATS_WINDOW_MS);
	private final RollingStat predictedError = new RollingStat(STATS_WINDOW_MS);

	OwnBoatTrack(AbstractBoat boat) {
		vanilla = new VanillaInterpolation(new Pose(boat.position(), boat.getYRot()));
	}

	void tick(double nowMs, AbstractBoat boat) {
		history.add(nowMs, boat.position());
		vanilla.tick();
	}

	void onPacket(double nowMs, Pose pose, boolean hasPosition, PacketDelay delay) {
		vanilla.moveTo(pose);
		if (hasPosition) {
			history.timeSent(pose.position()).ifPresent(sent -> delay.add(nowMs - sent));
		}
	}

	public void onFrame(double nowMs, float partialTicks) {
		history.onFrame(nowMs, partialTicks);
	}

	/** @param onScreen where your boat is rendered this frame */
	public void measureVanilla(double nowMs, Vec3 onScreen, Pose ghost) {
		vanillaError.add(nowMs, ghost.position().distanceTo(onScreen));
		OptionalDouble msBehind = history.msBehind(nowMs, ghost.position());
		if (msBehind.isPresent()) {
			vanillaMsBehind.add(nowMs, msBehind.getAsDouble());
		} else {
			vanillaMsBehind.clear();
		}
	}

	/** @param onScreen where your boat is rendered this frame */
	public void measurePredicted(double nowMs, Vec3 onScreen, Pose ghost) {
		predictedError.add(nowMs, ghost.position().distanceTo(onScreen));
	}

	public RollingStat predictedError() {
		return predictedError;
	}

	public VanillaInterpolation vanilla() {
		return vanilla;
	}

	public RollingStat vanillaError() {
		return vanillaError;
	}

	public RollingStat vanillaMsBehind() {
		return vanillaMsBehind;
	}
}
