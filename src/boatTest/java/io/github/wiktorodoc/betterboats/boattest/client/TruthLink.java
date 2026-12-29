package io.github.wiktorodoc.betterboats.boattest.client;

import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Tells the other test clients where your boat really is on your screen, around the simulated lag. Only possible as
 * all run on one PC, where {@link System#nanoTime()} is the same clock in every process.
 *
 * <p>Only for measuring and for steering the rider. Better Boats never sees it.
 */
public final class TruthLink {
	private static final int MESSAGE_SIZE = Integer.BYTES + 8 * Double.BYTES;
	private static final int KEEP_MS = 3000;

	/** @param velocity in blocks per tick */
	public record Truth(double timeMs, Vec3 position, Vec3 velocity, float yaw) {
	}

	private final @Nullable DatagramChannel channel;
	private final List<InetSocketAddress> others;
	private final ByteBuffer buffer = ByteBuffer.allocate(MESSAGE_SIZE);
	/** By player, oldest first. */
	private final Map<String, List<Truth>> received = new HashMap<>();

	private TruthLink(@Nullable DatagramChannel channel, List<InetSocketAddress> others) {
		this.channel = channel;
		this.others = others;
	}

	static TruthLink open() {
		List<InetSocketAddress> others = Arrays.stream(System.getProperty("boattest.truth.send", "0").split(","))
				.map(port -> new InetSocketAddress("127.0.0.1", Integer.parseInt(port))).toList();
		try {
			DatagramChannel channel = DatagramChannel.open();
			channel.setOption(StandardSocketOptions.SO_RCVBUF, 1 << 16);
			channel.bind(new InetSocketAddress("127.0.0.1", Integer.getInteger("boattest.truth.listen", 0)));
			channel.configureBlocking(false);
			return new TruthLink(channel, others);
		} catch (IOException e) {
			BoatTest.report("Can't measure, the link between the clients failed: " + e);
			return new TruthLink(null, others);
		}
	}

	void send(Truth truth) {
		if (channel == null) {
			return;
		}
		buffer.clear();
		buffer.putInt(BoatTest.NAMES.indexOf(BoatTest.name()));
		buffer.putDouble(truth.timeMs());
		buffer.putDouble(truth.position().x).putDouble(truth.position().y).putDouble(truth.position().z);
		buffer.putDouble(truth.velocity().x).putDouble(truth.velocity().y).putDouble(truth.velocity().z);
		buffer.putDouble(truth.yaw());
		buffer.flip();
		for (InetSocketAddress other : others) {
			try {
				channel.send(buffer.rewind(), other);
			} catch (IOException e) {
				// That client isn't running yet or anymore
			}
		}
	}

	void receive() {
		if (channel == null) {
			return;
		}
		try {
			while (true) {
				buffer.clear();
				if (channel.receive(buffer) == null) {
					break;
				}
				buffer.flip();
				if (buffer.remaining() == MESSAGE_SIZE) {
					int sender = buffer.getInt();
					received.computeIfAbsent(BoatTest.NAMES.get(sender), name -> new ArrayList<>()).add(new Truth(buffer.getDouble(),
							new Vec3(buffer.getDouble(), buffer.getDouble(), buffer.getDouble()),
							new Vec3(buffer.getDouble(), buffer.getDouble(), buffer.getDouble()),
							(float) buffer.getDouble()));
				}
			}
		} catch (IOException e) {
			// Same as above
		}
		for (List<Truth> truths : received.values()) {
			double oldest = truths.getLast().timeMs() - KEEP_MS;
			truths.removeIf(truth -> truth.timeMs() < oldest);
		}
	}

	public @Nullable Truth latest(String player) {
		List<Truth> truths = received.get(player);
		return truths == null ? null : truths.getLast();
	}

	/** Null if that moment isn't known (yet). */
	@Nullable Truth at(String player, double timeMs) {
		List<Truth> truths = received.getOrDefault(player, List.of());
		for (int i = truths.size() - 1; i > 0; i--) {
			Truth before = truths.get(i - 1);
			Truth after = truths.get(i);
			if (timeMs >= before.timeMs() && timeMs <= after.timeMs()) {
				double span = after.timeMs() - before.timeMs();
				double part = span > 0.0 ? (timeMs - before.timeMs()) / span : 1.0;
				return new Truth(timeMs, before.position().lerp(after.position(), part), after.velocity(), after.yaw());
			}
		}
		return null;
	}
}
