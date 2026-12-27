package io.github.wiktorodoc.betterboats.boattest.server;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.ReferenceCountUtil;
import java.nio.channels.ClosedChannelException;
import java.util.ArrayDeque;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Delays one player's connection on the byte level, in both directions and without reordering, like TCP over a slow
 * connection. So it also shows in the tab list ping.
 */
final class SimulatedLag {
	/**
	 * @param delayMs one way
	 * @param jitterMs random extra delay, one way
	 * @param stallMs how long uploads freeze
	 * @param stallEveryMs how often they do
	 */
	record Settings(int delayMs, int jitterMs, int stallMs, int stallEveryMs) {
		static final Settings NONE = new Settings(0, 0, 0, 1000);

		Settings withDelay(int newDelayMs, int newJitterMs) {
			return new Settings(newDelayMs, newJitterMs, stallMs, stallEveryMs);
		}

		Settings withStall(int newStallMs, int newStallEveryMs) {
			return new Settings(delayMs, jitterMs, newStallMs, newStallEveryMs);
		}

		String describe() {
			return delayMs + "+0.." + jitterMs + " ms each way"
					+ (stallMs > 0 ? ", uploads stall " + stallMs + " ms every " + stallEveryMs + " ms" : "");
		}
	}

	private volatile Settings settings;

	SimulatedLag(Settings settings) {
		this.settings = settings;
	}

	Settings settings() {
		return settings;
	}

	void set(Settings newSettings) {
		settings = newSettings;
	}

	ChannelDuplexHandler createHandler() {
		return new Handler();
	}

	private final class Handler extends ChannelDuplexHandler {
		private final Line upload = new Line(true);
		private final Line download = new Line(false);

		@Override
		public void channelRead(ChannelHandlerContext ctx, Object message) {
			upload.send(ctx, () -> {
				ctx.fireChannelRead(message);
				ctx.fireChannelReadComplete();
			}, () -> ReferenceCountUtil.release(message));
		}

		@Override
		public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) {
			download.send(ctx, () -> ctx.write(message, promise), () -> {
				ReferenceCountUtil.release(message);
				promise.tryFailure(new ClosedChannelException());
			});
		}

		@Override
		public void flush(ChannelHandlerContext ctx) {
			download.send(ctx, ctx::flush, () -> { });
		}

		@Override
		public void handlerRemoved(ChannelHandlerContext ctx) {
			upload.discard();
			download.discard();
		}
	}

	/** One direction. Only used on the connection's event loop. */
	private final class Line {
		private final boolean isUpload;
		private final ArrayDeque<Delayed> queue = new ArrayDeque<>();
		private long lastDue;

		private Line(boolean isUpload) {
			this.isUpload = isUpload;
		}

		void send(ChannelHandlerContext ctx, Runnable deliver, Runnable discard) {
			Settings current = settings;
			long now = System.nanoTime();
			long delayMs = current.delayMs();
			if (current.jitterMs() > 0) {
				delayMs += ThreadLocalRandom.current().nextInt(current.jitterMs() + 1);
			}
			long due = Math.max(lastDue, now + TimeUnit.MILLISECONDS.toNanos(delayMs));
			if (isUpload && current.stallMs() > 0) {
				long every = TimeUnit.MILLISECONDS.toNanos(current.stallEveryMs());
				long stall = TimeUnit.MILLISECONDS.toNanos(current.stallMs());
				long intoPeriod = Math.floorMod(due, every);
				if (intoPeriod < stall) {
					due += stall - intoPeriod;
				}
			}
			lastDue = due;
			if (queue.isEmpty() && due <= now) {
				deliver.run();
				return;
			}
			queue.add(new Delayed(deliver, discard));
			ctx.executor().schedule(this::deliverNext, due - now, TimeUnit.NANOSECONDS);
		}

		private void deliverNext() {
			Delayed next = queue.poll();
			if (next != null) {
				next.deliver().run();
			}
		}

		void discard() {
			queue.forEach(delayed -> delayed.discard().run());
			queue.clear();
		}
	}

	private record Delayed(Runnable deliver, Runnable discard) {
	}
}
