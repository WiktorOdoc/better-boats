package io.github.wiktorodoc.betterboats.boattest.common;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Ends this game when the launcher is gone or asks to stop. In every process, as a killed launcher can't clean up.
 * Starts before Minecraft, so that also works while loading.
 */
public final class ProcessWatchdog implements PreLaunchEntrypoint {
	private static final long CHECK_MS = 250;
	private static final long GRACE_MS = 8000;

	private static volatile Runnable gracefulStop;

	public static void setGracefulStop(Runnable stop) {
		gracefulStop = stop;
	}

	@Override
	public void onPreLaunch() {
		if (!BoatTest.isActive()) {
			return;
		}
		Thread thread = new Thread(ProcessWatchdog::watch, "Boat test watchdog");
		thread.setDaemon(true);
		thread.start();
	}

	private static void watch() {
		long pid = Long.getLong("boattest.launcher");
		long started = Long.getLong("boattest.launcher.started");
		Path stopFile = BoatTest.dir().resolve("stop.request");
		try {
			while (!Files.exists(stopFile) && isLauncherAlive(pid, started)) {
				Thread.sleep(CHECK_MS);
			}
			Runnable stop = gracefulStop;
			if (stop != null) {
				stop.run();
				Thread.sleep(GRACE_MS); // This is a daemon thread, so a clean exit ends it earlier
			}
		} catch (InterruptedException | RuntimeException e) {
			System.err.println("Boat test watchdog: " + e);
		}
		Runtime.getRuntime().halt(0);
	}

	private static boolean isLauncherAlive(long pid, long started) {
		return ProcessHandle.of(pid).filter(ProcessHandle::isAlive)
				// The start time, as process IDs get reused
				.filter(process -> process.info().startInstant().map(Instant::toEpochMilli).orElse(-1L) == started)
				.isPresent();
	}
}
