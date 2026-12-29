package io.github.wiktorodoc.betterboats.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import io.github.wiktorodoc.betterboats.BetterBoats;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import net.fabricmc.loader.api.FabricLoader;

/** Settings in {@code config/betterboats.json}. Edits to the file apply while the game is running. */
public final class BetterBoatsConfig {
	public static final double MIN_HEIGHT_OFFSET = -5.0;
	public static final double MAX_HEIGHT_OFFSET = 5.0;
	public static final double MIN_OPACITY = 0.05;
	public static final double MAX_OPACITY = 1.0;
	public static final double MIN_DELAY_OFFSET_MS = -500.0;
	public static final double MAX_DELAY_OFFSET_MS = 500.0;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(BetterBoats.MOD_ID + ".json");
	private static final int TICKS_BETWEEN_CHECKS = 10;

	private static BetterBoatsConfig instance = new BetterBoatsConfig();
	private static FileTime lastModified;
	private static int ticksUntilCheck;

	/** Whether other players' boats are put where they are predicted to be, or only shown as ghosts. */
	public Mode mode = Mode.PREDICTED;
	/** Whether hitting other players' boats takes less of your speed than in vanilla. Only in predicted mode. */
	public boolean softCollisions = false;
	/** Master switch for all ghosts. Measuring continues without them. */
	public boolean showGhosts = true;
	/** Red ghost: your own boat as a player with your ping sees it in vanilla. */
	public boolean ownVanillaGhost = true;
	/** Blue ghost on your own boat: where a player with your ping and this mod would see you. */
	public boolean ownPredictedGhost = true;
	/** Blue ghosts for other players' boats: where they probably are right now. Only in debug mode, as in the other the boats are there. */
	public boolean otherPredictedGhosts = true;
	/** Red ghosts for other players' boats: where vanilla shows them. */
	public boolean otherVanillaGhosts = false;
	public boolean overlay = true;
	/** For the speed in the overlay. A block is a meter. */
	public SpeedUnit speedUnit = SpeedUnit.METERS_PER_SECOND;
	/** Added to the estimated packet delay. Higher moves blue ghosts further ahead. */
	public double delayOffsetMs = 0.0;
	/** Blocks to raise the ghosts by. Purely visual, doesn't count towards the measured error. */
	public double ghostHeightOffset = 0.0;
	public double ghostOpacity = 0.5;

	public static BetterBoatsConfig get() {
		return instance;
	}

	static void init() {
		if (!Files.exists(FILE) || load()) {
			save(); // Creates the file, or adds options from newer versions to it
		}
	}

	static void reloadIfChanged() {
		if (--ticksUntilCheck > 0) {
			return;
		}
		ticksUntilCheck = TICKS_BETWEEN_CHECKS;
		try {
			if (Files.exists(FILE) && !Files.getLastModifiedTime(FILE).equals(lastModified)) {
				load();
			}
		} catch (IOException e) {
			BetterBoats.LOGGER.warn("Could not check {} for changes", FILE, e);
		}
	}

	/** @return false if the file is unusable, in which case the current settings are kept */
	private static boolean load() {
		try {
			lastModified = Files.getLastModifiedTime(FILE);
			BetterBoatsConfig loaded = GSON.fromJson(Files.readString(FILE), BetterBoatsConfig.class);
			if (loaded == null) {
				return false; // Empty, probably still being written by an editor
			}
			loaded.validate();
			instance = loaded;
			return true;
		} catch (IOException | JsonParseException e) {
			BetterBoats.LOGGER.warn("Could not read {}, keeping the current settings: {}", FILE, e.toString());
			return false;
		}
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(instance) + "\n");
			lastModified = Files.getLastModifiedTime(FILE);
		} catch (IOException e) {
			BetterBoats.LOGGER.warn("Could not save {}", FILE, e);
		}
	}

	private void validate() {
		ghostHeightOffset = clamp(ghostHeightOffset, MIN_HEIGHT_OFFSET, MAX_HEIGHT_OFFSET, 0.0);
		ghostOpacity = clamp(ghostOpacity, MIN_OPACITY, MAX_OPACITY, 0.5);
		delayOffsetMs = clamp(delayOffsetMs, MIN_DELAY_OFFSET_MS, MAX_DELAY_OFFSET_MS, 0.0);
		if (mode == null) {
			mode = Mode.PREDICTED; // Unknown in the file
		}
		if (speedUnit == null) {
			speedUnit = SpeedUnit.METERS_PER_SECOND; // Unknown in the file
		}
	}

	public enum Mode {
		/** Other players' boats are where they are predicted to be, seen and bumped into there. */
		@SerializedName("predicted")
		PREDICTED,
		/** Other players' boats are where vanilla shows them, with ghosts to compare. Without ghosts, like vanilla. */
		@SerializedName("debug")
		DEBUG
	}

	public enum SpeedUnit {
		@SerializedName("m/s")
		METERS_PER_SECOND("m/s", 20.0),
		@SerializedName("km/h")
		KILOMETERS_PER_HOUR("km/h", 72.0);

		public final String label;
		/** From blocks per tick. */
		public final double perBlockPerTick;

		SpeedUnit(String label, double perBlockPerTick) {
			this.label = label;
			this.perBlockPerTick = perBlockPerTick;
		}
	}

	private static double clamp(double value, double min, double max, double fallback) {
		return Double.isFinite(value) ? Math.clamp(value, min, max) : fallback;
	}
}
