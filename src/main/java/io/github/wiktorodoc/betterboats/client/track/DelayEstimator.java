package io.github.wiktorodoc.betterboats.client.track;

import io.github.wiktorodoc.betterboats.client.BetterBoatsConfig;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * How old a boat's positions are when they arrive: the driver's way to the server, waiting there and your way from
 * the server.
 *
 * <p>Best known for boats while you drive yourself: the echo of your own boat measures your way up, the wait and your
 * way down. For another driver, only the way up differs, by half the difference of the round trips.
 */
final class DelayEstimator {
	// Tick alignment on both sides, measured with no network delay
	private static final double PROCESSING_MS = 60.0;

	private DelayEstimator() {
	}

	static double estimate(BoatTrack track, PacketDelay echoDelay, PingMonitor pings) {
		double offset = BetterBoatsConfig.get().delayOffsetMs;
		Minecraft client = Minecraft.getInstance();
		double now = BoatTracker.nowMs();
		OptionalDouble echo = echoDelay.get();
		double ownRoundTrip = pings.ownRoundTrip().orElse(tabRoundTrip(client, client.player, pings, now).orElse(0.0));

		if (track.own() != null) {
			return echo.orElse(PROCESSING_MS + ownRoundTrip) + offset;
		}
		// Unknown until the server measured it, then assume it's like yours
		double driverRoundTrip = tabRoundTrip(client, track.boat().getControllingPassenger(), pings, now).orElse(ownRoundTrip);
		if (echo.isEmpty()) {
			return PROCESSING_MS + (ownRoundTrip + driverRoundTrip) / 2.0 + offset;
		}
		return echo.getAsDouble() + (driverRoundTrip - ownRoundTrip) / 2.0 + offset;
	}

	/** Empty until the server measured it: a ping of 0 means that, unless you are the host. */
	private static OptionalDouble tabRoundTrip(Minecraft client, @Nullable LivingEntity player, PingMonitor pings, double nowMs) {
		ClientPacketListener connection = client.getConnection();
		if (connection == null || player == null) {
			return OptionalDouble.empty();
		}
		PlayerInfo info = connection.getPlayerInfo(player.getUUID());
		if (info == null || (info.getLatency() <= 0 && !client.hasSingleplayerServer())) {
			return OptionalDouble.empty();
		}
		return OptionalDouble.of(pings.roundTrip(player.getUUID(), Math.max(0, info.getLatency()), nowMs));
	}
}
