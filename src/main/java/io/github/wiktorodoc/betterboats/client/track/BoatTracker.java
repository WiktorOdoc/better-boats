package io.github.wiktorodoc.betterboats.client.track;

import io.github.wiktorodoc.betterboats.BetterBoats;
import io.github.wiktorodoc.betterboats.client.BetterBoatsConfig;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.jspecify.annotations.Nullable;

/**
 * Follows player-driven boats on the client. In predicted mode it puts other players' boats where they are predicted
 * to be, otherwise it never changes entities. The only thing it sends is a ping request once a second while there are
 * boats to follow, like vanilla's debug ping chart does.
 *
 * <p>The server also sends you the packets of the boat you drive. Vanilla ignores them, but they show exactly what
 * other players receive about you.
 */
public final class BoatTracker {
	public static final BoatTracker INSTANCE = new BoatTracker();
	public static final double MS_PER_TICK = 50.0;
	/** Vanilla runs at most 10 ticks per frame, and skips the others. */
	private static final double MAX_CATCH_UP_MS = 10.0 * MS_PER_TICK;

	private final Map<Integer, BoatTrack> tracks = new HashMap<>();
	private final PacketDelay echoDelay = new PacketDelay();
	private final PingMonitor pings = new PingMonitor();
	private @Nullable ClientLevel level;
	private @Nullable BoatTrack ownTrack;
	/** Whether boats were put where they are predicted last tick, so they need to be given back to vanilla. */
	private boolean placing;
	private double tickMs;

	private BoatTracker() {
	}

	public static double nowMs() {
		return System.nanoTime() / 1.0e6;
	}

	/**
	 * When the current tick was due: ticks run at the start of a frame, so up to a frame late, which would make boats
	 * jitter. What's left of a tick is already counted for the frame.
	 */
	static double tickMs() {
		return INSTANCE.tickMs;
	}

	/** Before anything ticks. After a slow frame several ticks run at once, which are still due one after another. */
	public void startTick(Minecraft client) {
		double newest = nowMs() - client.getDeltaTracker().getGameTimeDeltaPartialTick(true) * MS_PER_TICK;
		double next = tickMs + MS_PER_TICK;
		double behind = newest - next;
		tickMs = behind > MS_PER_TICK / 2.0 && behind < MAX_CATCH_UP_MS ? next : newest;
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

		boolean predicted = BetterBoatsConfig.get().mode == BetterBoatsConfig.Mode.PREDICTED;
		tracks.values().removeIf(track -> {
			boolean gone = track.boat().isRemoved() || !BetterBoats.isPlayerDrivenBoat(track.boat());
			if (gone && placing) {
				track.release(); // Its driver got out, and nothing sends an empty boat's position for a while
			}
			return gone;
		});
		if (placing && !predicted) {
			tracks.values().forEach(BoatTrack::release); // Switched to debug mode
		}
		placing = predicted;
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
		if (client.getConnection() != null) {
			pings.tick(client.getConnection(), !tracks.isEmpty() && !client.hasSingleplayerServer());
		}
	}

	/** At the end of a boat's tick on the client. */
	public void onBoatTicked(AbstractBoat boat) {
		if (BetterBoatsConfig.get().mode != BetterBoatsConfig.Mode.PREDICTED || boat.level() != level) {
			return;
		}
		BoatTrack track = tracks.get(boat.getId());
		if (track != null && track.boat() == boat) {
			track.place(tickMs());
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

	/** Null if the boat isn't followed, like boats without a player driving. */
	public @Nullable BoatTrack track(AbstractBoat boat) {
		BoatTrack track = tracks.get(boat.getId());
		return track != null && track.boat() == boat ? track : null;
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
