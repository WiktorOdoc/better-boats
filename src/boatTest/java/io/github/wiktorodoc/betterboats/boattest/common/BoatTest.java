package io.github.wiktorodoc.betterboats.boattest.common;

import java.nio.file.Path;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What the launcher told this process. */
public final class BoatTest {
	public static final String PLAYER_NAME = "You";
	public static final String RIDER_NAME = "Rider";
	private static final Logger LOGGER = LoggerFactory.getLogger("boattest");

	private BoatTest() {
	}

	/** False in other dev runs, where the boat test mod must do nothing. */
	public static boolean isActive() {
		return System.getProperty("boattest.role") != null;
	}

	public static boolean isServer() {
		return "server".equals(System.getProperty("boattest.role"));
	}

	public static boolean isRider() {
		return "rider".equals(System.getProperty("boattest.role"));
	}

	public static Path dir() {
		return Path.of(System.getProperty("boattest.dir"));
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("betterboats_boat_test", path);
	}

	/** Also shown in the terminal of runBoatTest. */
	public static void report(String message) {
		LOGGER.info("[boat test] {}", message);
	}
}
