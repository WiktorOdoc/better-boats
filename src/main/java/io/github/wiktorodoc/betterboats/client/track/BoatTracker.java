package io.github.wiktorodoc.betterboats.client.track;

import io.github.wiktorodoc.betterboats.BetterBoats;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.jspecify.annotations.Nullable;

/**
 * Follows player-driven boats on the client. Never changes entities. The only thing it sends is a ping request once
 * a second while there are boats to follow, like vanilla's debug ping chart does.
 *
 * <p>The server also sends you the packets of the boat you drive. Vanilla ignores them, but they show exactly what
 * other players receive about you.
 */
public final class BoatTracker {
	public static final BoatTracker INSTANCE = new BoatTracker();
	public static final double MS_PER_TICK = 50.0;

	private final Map<Integer, BoatTrack> tracks = new HashMap<>();
	private final PacketDelay echoDelay = new PacketDelay();
	private final PingMonitor pings = new PingMonitor();
	private @Nullable ClientLevel level;
	private @Nullable BoatTrack ownTrack;

	private BoatTracker() {
	}

	public static double nowMs() {
		return System.nanoTime() / 1.0e6;
	}

	/** Runs after the boat moved and its position was sent to the server. */
	public void tick(Minecraft client) {
		if (client.level != level) {
			level = client.level;
			tracks.clear();
			if (level == null) {
				echoDelay.clear(); // Disconnected, the next server has a different delay
				pings.clear();
			}
		}
		ownTrack = null;
		if (level == null) {
			return;
		}

		tracks.values().removeIf(track -> track.boat().isRemoved() || !BetterBoats.isPlayerDrivenBoat(track.boat()));
		for (Entity entity : level.entitiesForRendering()) {
			if (entity instanceof AbstractBoat boat && BetterBoats.isPlayerDrivenBoat(boat)) {
				BoatTrack track = trackOf(boat);
				if (track.own() != null) {
					ownTrack = track;
				}
			}
		}

		double now = nowMs();
		tracks.values().forEach(track -> track.tick(now));
		if (!tracks.isEmpty() && client.getConnection() != null && !client.hasSingleplayerServer()) {
			pings.tick(client.getConnection());
		}
	}

	/** @param yaw null if the packet had no rotation */
	public void onMovementPacket(@Nullable Entity entity, boolean hasPosition, @Nullable Float yaw) {
		if (entity instanceof AbstractBoat boat && boat.level() == level && BetterBoats.isPlayerDrivenBoat(boat)) {
			trackOf(boat).onMovement(nowMs(), hasPosition, yaw, echoDelay, pings);
		}
	}

	/**
	 * @param left null if unchanged
	 * @param right null if unchanged
	 */
	public void onPaddlePacket(AbstractBoat boat, @Nullable Boolean left, @Nullable Boolean right) {
		if (boat.level() == level && BetterBoats.isPlayerDrivenBoat(boat)) {
			trackOf(boat).onPaddles(nowMs(), left, right);
		}
	}

	/** After teleports, old samples no longer describe the boat's movement. */
	public void onTeleport(@Nullable Entity entity) {
		if (entity != null) {
			tracks.remove(entity.getId());
		}
	}

	private BoatTrack trackOf(AbstractBoat boat) {
		boolean drivenByYou = boat.isLocalInstanceAuthoritative();
		BoatTrack track = tracks.get(boat.getId());
		if (track == null || track.boat() != boat || (track.own() != null) != drivenByYou) {
			track = new BoatTrack(boat, drivenByYou);
			tracks.put(boat.getId(), track);
		}
		return track;
	}

	public Collection<BoatTrack> tracks() {
		return tracks.values();
	}

	public @Nullable BoatTrack ownTrack() {
		return ownTrack;
	}

	public PingMonitor pings() {
		return pings;
	}

	public PacketDelay echoDelay() {
		return echoDelay;
	}
}
