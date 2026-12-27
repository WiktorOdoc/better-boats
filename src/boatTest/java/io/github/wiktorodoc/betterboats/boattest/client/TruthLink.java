package io.github.wiktorodoc.betterboats.boattest.client;

import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Tells the other test client where your boat really is on your screen, around the simulated lag. Only possible as
 * both run on one PC, where {@link System#nanoTime()} is the same clock in every process.
 *
 * <p>Only for measuring and for steering the rider. Better Boats never sees it.
 */
public final class TruthLink {
	private static final int MESSAGE_SIZE = 8 * Double.BYTES;
	private static final int KEEP_MS = 3000;

	/** @param velocity in blocks per tick */
	public record Truth(double timeMs, Vec3 position, Vec3 velocity, float yaw) {
	}

	private final @Nullable DatagramChannel channel;
	private final InetSocketAddress other;
	private final ByteBuffer buffer = ByteBuffer.allocate(MESSAGE_SIZE);
	private final List<Truth> received = new ArrayList<>();

	private TruthLink(@Nullable DatagramChannel channel, InetSocketAddress other) {
		this.channel = channel;
		this.other = other;
	}

	static TruthLink open() {
		InetSocketAddress other = new InetSocketAddress("127.0.0.1", Integer.getInteger("boattest.truth.send", 0));
		try {
			DatagramChannel channel = DatagramChannel.open();
			channel.setOption(StandardSocketOptions.SO_RCVBUF, 1 << 16);
			channel.bind(new InetSocketAddress("127.0.0.1", Integer.getInteger("boattest.truth.listen", 0)));
			channel.configureBlocking(false);
			return new TruthLink(channel, other);
		} catch (IOException e) {
			BoatTest.report("Can't measure, the link between the clients failed: " + e);
			return new TruthLink(null, other);
		}
	}

	void send(Truth truth) {
		if (channel == null) {
			return;
		}
		buffer.clear();
		buffer.putDouble(truth.timeMs());
		buffer.putDouble(truth.position().x).putDouble(truth.position().y).putDouble(truth.position().z);
		buffer.putDouble(truth.velocity().x).putDouble(truth.velocity().y).putDouble(truth.velocity().z);
		buffer.putDouble(truth.yaw());
		buffer.flip();
		try {
			channel.send(buffer, other);
		} catch (IOException e) {
			// The other client isn't running yet or anymore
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
					received.add(new Truth(buffer.getDouble(),
							new Vec3(buffer.getDouble(), buffer.getDouble(), buffer.getDouble()),
							new Vec3(buffer.getDouble(), buffer.getDouble(), buffer.getDouble()),
							(float) buffer.getDouble()));
				}
			}
		} catch (IOException e) {
			// Same as above
		}
		if (!received.isEmpty()) {
			double oldest = received.getLast().timeMs() - KEEP_MS;
			received.removeIf(truth -> truth.timeMs() < oldest);
		}
	}

	public @Nullable Truth latest() {
		return received.isEmpty() ? null : received.getLast();
	}

	/** Null if that moment isn't known (yet). */
	@Nullable Truth at(double timeMs) {
		for (int i = received.size() - 1; i > 0; i--) {
			Truth before = received.get(i - 1);
			Truth after = received.get(i);
			if (timeMs >= before.timeMs() && timeMs <= after.timeMs()) {
				double span = after.timeMs() - before.timeMs();
				double part = span > 0.0 ? (timeMs - before.timeMs()) / span : 1.0;
				return new Truth(timeMs, before.position().lerp(after.position(), part), after.velocity(), after.yaw());
			}
		}
		return null;
	}
}
