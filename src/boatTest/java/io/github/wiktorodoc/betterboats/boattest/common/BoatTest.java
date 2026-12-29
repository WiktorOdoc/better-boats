package io.github.wiktorodoc.betterboats.boattest.common;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What the launcher told this process. */
public final class BoatTest {
	public static final String PLAYER_NAME = "You";
	public static final String RIDER_NAME = "Rider1";
	/** Only ride on the speedway. */
	public static final String RIDER2_NAME = "Rider2";
	public static final String RIDER3_NAME = "Rider3";
	public static final List<String> RIDERS = List.of(RIDER_NAME, RIDER2_NAME, RIDER3_NAME);
	public static final List<String> NAMES = List.of(PLAYER_NAME, RIDER_NAME, RIDER2_NAME, RIDER3_NAME);
	/** What the launcher starts the other riders' games for, if they don't run yet. */
	public static final String RIDERS_NEEDED = "The other riders are needed";
	/** By role, like in the launcher. */
	private static final Map<String, String> NAMES_BY_ROLE = Map.of("rider", RIDER_NAME, "rider2", RIDER2_NAME, "rider3", RIDER3_NAME);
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

	/** Any of them. */
	public static boolean isRider() {
		return riderNumber() > 0;
	}

	/** Only rides on the speedway. */
	public static boolean isExtraRider() {
		return riderNumber() > 1;
	}

	/** From 1, and 0 in your game. */
	public static int riderNumber() {
		return RIDERS.indexOf(name()) + 1;
	}

	/** The player of this game. */
	public static String name() {
		return NAMES_BY_ROLE.getOrDefault(System.getProperty("boattest.role", ""), PLAYER_NAME);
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
