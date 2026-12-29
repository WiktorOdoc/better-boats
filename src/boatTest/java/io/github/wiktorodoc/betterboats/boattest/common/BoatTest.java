package io.github.wiktorodoc.betterboats.boattest.common;

import java.nio.file.Path;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What the launcher told this process. */
public final class BoatTest {
	public static final String PLAYER_NAME = "You";
	public static final String RIDER_NAME = "Rider1";
	/** Only rides on the speedway. */
	public static final String RIDER2_NAME = "Rider2";
	public static final List<String> NAMES = List.of(PLAYER_NAME, RIDER_NAME, RIDER2_NAME);
	/** What the launcher starts the second rider's game for, if it doesn't run yet. */
	public static final String RIDER2_NEEDED = "Rider2 is needed";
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

	/** Either of them. */
	public static boolean isRider() {
		return "rider".equals(System.getProperty("boattest.role")) || isSecondRider();
	}

	public static boolean isSecondRider() {
		return "rider2".equals(System.getProperty("boattest.role"));
	}

	/** The player of this game. */
	public static String name() {
		return isSecondRider() ? RIDER2_NAME : isRider() ? RIDER_NAME : PLAYER_NAME;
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
