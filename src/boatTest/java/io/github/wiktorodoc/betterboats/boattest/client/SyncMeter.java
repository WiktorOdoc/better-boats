package io.github.wiktorodoc.betterboats.boattest.client;

import io.github.wiktorodoc.betterboats.boattest.client.TruthLink.Truth;
import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import io.github.wiktorodoc.betterboats.client.BetterBoatsConfig;
import io.github.wiktorodoc.betterboats.client.track.BoatTrack;
import io.github.wiktorodoc.betterboats.client.track.BoatTracker;
import io.github.wiktorodoc.betterboats.client.track.Pose;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How far the other player's boat is from where it really is, in vanilla and predicted by Better Boats. Unlike the
 * mod's overlay, which only knows about your own boat, this measures what you really see of the other one: in predicted
 * mode the boat itself, in debug mode its blue ghost, and vanilla from the red ghost's emulation of it.
 */
public final class SyncMeter {
	private static final double REPORT_MS = 5000.0;
	private static final double GIVE_UP_MS = 1000.0;
	// Over which time a change of the error counts as a jump
	private static final double JUMP_MS = 200.0;
	private static final double MIN_SPEED = 0.2;
	/** Blocks per second. Slower, the other boat mostly stands, which only shows 0 everywhere */
	private static final double REPORT_MIN_SPEED = 1.0;

	/**
	 * @param ahead negative if the prediction was behind
	 * @param jumps how much the prediction's error changes within 0.2 seconds
	 */
	public record Summary(double vanilla, double predicted, double ahead, double jumps, double speed, double fps,
			double vanillaYaw, double predictedYaw) {
	}

	private final TruthLink truth;
	private final ArrayDeque<Seen> waitingForTruth = new ArrayDeque<>();
	private final ArrayDeque<Measured> measured = new ArrayDeque<>();
	private @Nullable Summary summary;
	private double nextReport;
	private int frames;

	SyncMeter(TruthLink truth) {
		this.truth = truth;
	}

	public @Nullable Summary summary() {
		return summary;
	}

	void onFrame(ClientLevel level, DeltaTracker deltaTracker) {
		double now = BoatTracker.nowMs();
		frames++;
		float partialTicks = deltaTracker.getGameTimeDeltaPartialTick(!level.tickRateManager().runsNormally());
		truth.receive();

		for (BoatTrack track : BoatTracker.INSTANCE.tracks()) {
			AbstractBoat boat = track.boat();
			if (boat.level() != level) {
				continue;
			}
			Vec3 onScreen = new Vec3(boat.xOld, boat.yOld, boat.zOld).lerp(boat.position(), partialTicks);
			if (track.own() != null) {
				truth.send(new Truth(now, onScreen, boat.getDeltaMovement(), boat.getYRot(partialTicks)));
			} else {
				Pose vanilla = track.vanilla().get(partialTicks);
				if (BetterBoatsConfig.get().mode == BetterBoatsConfig.Mode.PREDICTED) {
					// The boat itself is where it's predicted, so that is measured, as it's seen
					waitingForTruth.add(new Seen(now, vanilla.position(), onScreen, vanilla.yaw(), boat.getYRot(partialTicks)));
				} else {
					Optional<Pose> predicted = track.predicted(now);
					if (predicted.isPresent()) {
						waitingForTruth.add(new Seen(now, vanilla.position(), predicted.get().position(), vanilla.yaw(), predicted.get().yaw()));
					}
				}
			}
		}

		while (!waitingForTruth.isEmpty()) {
			Seen seen = waitingForTruth.getFirst();
			Truth real = truth.at(seen.timeMs());
			if (real != null) {
				measured.add(measure(seen, real));
			} else if (now - seen.timeMs() < GIVE_UP_MS) {
				break; // The other client's newest frame is still older
			}
			waitingForTruth.removeFirst();
		}

		while (!measured.isEmpty() && measured.getFirst().timeMs() < now - REPORT_MS) {
			measured.removeFirst();
		}
		if (now >= nextReport) {
			nextReport = now + REPORT_MS;
			summary = summarize(frames * 1000.0 / REPORT_MS);
			frames = 0;
			if (summary != null && summary.speed() >= REPORT_MIN_SPEED) {
				BoatTest.report(String.format(Locale.ROOT,
						"%-5s sees %-5s at %2.0f b/s | vanilla %5.2f blocks | predicted %5.2f (%+5.2f ahead, jumps %4.2f) | yaw off %4.1f / %4.1f | %3.0f fps",
						BoatTest.isRider() ? BoatTest.RIDER_NAME : BoatTest.PLAYER_NAME,
						BoatTest.isRider() ? BoatTest.PLAYER_NAME : BoatTest.RIDER_NAME,
						summary.speed(), summary.vanilla(), summary.predicted(), summary.ahead(), summary.jumps(),
						summary.vanillaYaw(), summary.predictedYaw(), summary.fps()));
			}
		}
	}

	private static Measured measure(Seen seen, Truth real) {
		Vec3 error = seen.predicted().subtract(real.position());
		Vec3 motion = new Vec3(real.velocity().x, 0.0, real.velocity().z);
		double speed = motion.length();
		double ahead = speed < MIN_SPEED ? 0.0 : error.dot(motion.scale(1.0 / speed));
		return new Measured(seen.timeMs(), seen.vanilla().distanceTo(real.position()), error, ahead, speed * 20.0,
				Math.abs(Mth.wrapDegrees(seen.vanillaYaw() - real.yaw())), Math.abs(Mth.wrapDegrees(seen.predictedYaw() - real.yaw())));
	}

	private @Nullable Summary summarize(double fps) {
		if (measured.isEmpty()) {
			return null;
		}
		double vanilla = 0.0;
		double predicted = 0.0;
		double ahead = 0.0;
		double speed = 0.0;
		double vanillaYaw = 0.0;
		double predictedYaw = 0.0;
		double jumpsSquared = 0.0;
		int jumps = 0;
		ArrayDeque<Measured> recent = new ArrayDeque<>();
		for (Measured each : measured) {
			vanilla += each.vanilla();
			predicted += each.error().length();
			ahead += each.ahead();
			speed += each.speed();
			vanillaYaw += each.vanillaYaw();
			predictedYaw += each.predictedYaw();
			Measured before = null;
			while (!recent.isEmpty() && recent.getFirst().timeMs() <= each.timeMs() - JUMP_MS) {
				before = recent.removeFirst();
			}
			if (before != null) {
				jumpsSquared += each.error().subtract(before.error()).lengthSqr();
				jumps++;
			}
			recent.add(each);
		}
		int count = measured.size();
		return new Summary(vanilla / count, predicted / count, ahead / count,
				jumps == 0 ? 0.0 : Math.sqrt(jumpsSquared / jumps), speed / count, fps,
				vanillaYaw / count, predictedYaw / count);
	}

	private record Seen(double timeMs, Vec3 vanilla, Vec3 predicted, float vanillaYaw, float predictedYaw) {
	}

	/** @param vanillaYaw how many degrees the boat is turned wrong */
	private record Measured(double timeMs, double vanilla, Vec3 error, double ahead, double speed, double vanillaYaw, double predictedYaw) {
	}
}
