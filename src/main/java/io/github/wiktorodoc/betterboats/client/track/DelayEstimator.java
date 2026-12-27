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
 */
final class DelayEstimator {
	// Tick alignment on both sides, measured with no network delay
	private static final double PROCESSING_MS = 60.0;

	private DelayEstimator() {
	}

	static double estimate(BoatTrack track, PacketDelay echoDelay) {
		double offset = BetterBoatsConfig.get().delayOffsetMs;
		Minecraft client = Minecraft.getInstance();
		int ownPing = ping(client.getConnection(), client.player);
		OptionalDouble echo = echoDelay.get();

		if (track.own() != null) {
			return echo.orElse(PROCESSING_MS + ownPing) + offset;
		}
		int driverPing = ping(client.getConnection(), track.boat().getControllingPassenger());
		if (echo.isEmpty()) {
			return PROCESSING_MS + (ownPing + driverPing) / 2.0 + offset;
		}
		// Your echo goes your way up and your way down. For another driver only the way up differs.
		// A ping of 0 means the server hasn't measured it yet, unless you are the host
		boolean pingsKnown = driverPing > 0 && (ownPing > 0 || client.hasSingleplayerServer());
		return echo.getAsDouble() + (pingsKnown ? (driverPing - ownPing) / 2.0 : 0.0) + offset;
	}

	private static int ping(@Nullable ClientPacketListener connection, @Nullable LivingEntity player) {
		if (connection == null || player == null) {
			return 0;
		}
		PlayerInfo info = connection.getPlayerInfo(player.getUUID());
		return info == null ? 0 : Math.max(0, info.getLatency());
	}
}
