package io.github.wiktorodoc.betterboats.client.track;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.util.Util;

/**
 * Round trip times, fresher than the tab list's.
 *
 * <p>Vanilla's tab list ping starts at 0, takes a new measurement every 15 seconds as {@code (3 * old + new) / 4}, and
 * is sent every 30 seconds. After joining or a change of connection it takes about 2 minutes to be right. Two of its
 * steps happen between updates, so two updates in a row tell the real value: {@code (16 * new - 9 * old) / 7}. The first
 * update after a player joined tells it too, as it started at 0 and the number of steps since then is known.
 *
 * <p>Your own round trip is measured directly, with the ping requests of vanilla's debug ping chart, which the server
 * answers right away.
 */
public final class PingMonitor {
	private static final long PING_EVERY_MS = 1000;
	/** A few seconds, so it follows changes quickly. */
	private static final int OWN_SAMPLES = 5;
	private static final double MEASURE_INTERVAL_MS = 15000.0;
	/** An update this close to a measurement may or may not have it yet. */
	private static final double MEASURE_TOLERANCE_MS = 1500.0;
	private static final double UPDATE_INTERVAL_MS = 30000.0;
	/** Tab list updates closer or further apart than this don't have exactly two steps in between. */
	private static final double UPDATE_TOLERANCE_MS = 6000.0;
	/** Only what a step of smoothing could hide: more suggests a server that smooths differently. */
	private static final double MAX_CORRECTION_MS = 400.0;

	private final ArrayDeque<Long> ownRoundTrips = new ArrayDeque<>();
	private final Map<UUID, TabPing> tabPings = new HashMap<>();
	private long nextTickMs;
	private boolean listSeen;
	private double ownRoundTrip = Double.NaN;

	void clear() {
		ownRoundTrips.clear();
		tabPings.clear();
		listSeen = false;
		ownRoundTrip = Double.NaN;
	}

	/**
	 * Once a second: looks for changes in the tab list, also without boats around, to know when players joined.
	 *
	 * @param measure whether to send a ping request too
	 */
	void tick(ClientPacketListener connection, boolean measure) {
		long now = Util.getMillis();
		if (now < nextTickMs) {
			return;
		}
		nextTickMs = now + PING_EVERY_MS;
		if (measure) {
			connection.send(new ServerboundPingRequestPacket(now));
		}
		Set<UUID> online = new HashSet<>();
		for (PlayerInfo info : connection.getOnlinePlayers()) {
			UUID player = info.getProfile().id();
			online.add(player);
			TabPing ping = tabPings.get(player);
			if (ping == null) {
				// Whoever is in the first list joined before you, at an unknown time
				tabPings.put(player, new TabPing(info.getLatency(), now, listSeen));
			} else {
				ping.update(info.getLatency(), now);
			}
		}
		listSeen |= !online.isEmpty();
		tabPings.keySet().retainAll(online); // Who joins again starts at 0 again
	}

	/** With the time of a ping request, also of vanilla's own, as both measure the same. On the network thread. */
	public synchronized void onPong(long sentMs) {
		long roundTrip = Util.getMillis() - sentMs;
		if (roundTrip < 0 || roundTrip > 10000) {
			return;
		}
		ownRoundTrips.addLast(roundTrip);
		if (ownRoundTrips.size() > OWN_SAMPLES) {
			ownRoundTrips.removeFirst();
		}
		// A median, so that single lag spikes don't move it
		ownRoundTrip = ownRoundTrips.stream().sorted().skip(ownRoundTrips.size() / 2).findFirst().orElseThrow();
	}

	/** Your round trip to the server, in ms. */
	public synchronized OptionalDouble ownRoundTrip() {
		return Double.isNaN(ownRoundTrip) ? OptionalDouble.empty() : OptionalDouble.of(ownRoundTrip);
	}

	/** A player's round trip from the tab list, without most of its delay. Empty while it can't be told. */
	OptionalDouble roundTrip(UUID player) {
		TabPing ping = tabPings.get(player);
		return ping == null || Double.isNaN(ping.estimate) ? OptionalDouble.empty() : OptionalDouble.of(Math.max(0.0, ping.estimate));
	}

	private static final class TabPing {
		/** NaN if unknown. */
		private final double joinedMs;
		private int latency;
		private double updatedMs;
		/** NaN while it can't be told. */
		private double estimate;

		private TabPing(int latency, double nowMs, boolean justJoined) {
			this.joinedMs = justJoined ? nowMs : Double.NaN;
			this.latency = latency;
			this.updatedMs = nowMs;
			this.estimate = latency > 0 ? latency : Double.NaN;
		}

		private void update(int newLatency, double nowMs) {
			double sinceUpdate = nowMs - updatedMs;
			if (newLatency != latency) {
				if (latency <= 0) {
					estimate = fromFirst(newLatency, nowMs - joinedMs);
				} else if (Math.abs(sinceUpdate - UPDATE_INTERVAL_MS) < UPDATE_TOLERANCE_MS) {
					estimate = newLatency + Math.clamp((9.0 * (newLatency - latency)) / 7.0, -MAX_CORRECTION_MS, MAX_CORRECTION_MS);
				} else {
					estimate = newLatency;
				}
				latency = newLatency;
				updatedMs = nowMs;
			} else if (latency > 0 && sinceUpdate > UPDATE_INTERVAL_MS + UPDATE_TOLERANCE_MS) {
				estimate = latency; // Unchanged for a whole update, so it settled
				updatedMs += UPDATE_INTERVAL_MS; // An update that changed nothing, keeping the updates' rhythm
			}
		}

		/** @return NaN if it isn't clear how many measurements are in it */
		private static double fromFirst(int latency, double sinceJoinMs) {
			double steps = Math.floor(sinceJoinMs / MEASURE_INTERVAL_MS);
			double sinceMeasured = sinceJoinMs - steps * MEASURE_INTERVAL_MS;
			boolean clear = steps >= 1.0 && sinceMeasured > MEASURE_TOLERANCE_MS && sinceMeasured < MEASURE_INTERVAL_MS - MEASURE_TOLERANCE_MS;
			return clear ? latency / (1.0 - Math.pow(0.75, steps)) : Double.NaN;
		}
	}
}
