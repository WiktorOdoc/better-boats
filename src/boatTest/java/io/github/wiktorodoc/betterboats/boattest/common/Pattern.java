package io.github.wiktorodoc.betterboats.boattest.common;

/** What the rider can drive. */
public enum Pattern {
	OVAL("oval", 50, 20, 68, 0.94, true, "straights up to the speed, then U-turns"),
	FIGURE8("figure8", 30, 15, 50, 0.68, true, "two circles, larger the faster"),
	STRAIGHT("straight", 72, 10, 72, 1.0, true, "straight on at the speed"),
	CRASH("crash", 40, 15, 68, 0.94, true, "the oval, with empty boats in the way"),
	WALL("wall", 40, 15, 60, 0.85, true, "scrapes along a wall, turned into it"),
	SPEEDWAY("speedway", 60, 20, 72, 0.94, true, "a race of three on the track, anticlockwise from the gates"),
	TUNNEL("tunnel", 0, 0, 0, 1.0, true, "the 1 block ice line with gaps, scraping its walls"),
	PACE("pace", 0, 0, 0, 1.0, false, "stays beside you"),
	RAM("ram", 0, 0, 0, 1.0, false, "drives into you from both sides"),
	IDLE("idle", 0, 0, 0, 1.0, false, "stands still");

	public final String id;
	/** Blocks per second, 0 if the pattern has no speed. */
	public final int defaultSpeed;
	public final int minSpeed;
	public final int maxSpeed;
	/**
	 * The highest part of the ice's top speed that still works: the oval only turns once it reaches its speed, and the
	 * figure 8 needs thrust left over for turning.
	 */
	private final double topSpeedFraction;
	/** Whether it begins with both boats side by side at the start. */
	public final boolean fromStart;
	public final String description;

	Pattern(String id, int defaultSpeed, int minSpeed, int maxSpeed, double topSpeedFraction, boolean fromStart, String description) {
		this.id = id;
		this.defaultSpeed = defaultSpeed;
		this.minSpeed = minSpeed;
		this.maxSpeed = maxSpeed;
		this.topSpeedFraction = topSpeedFraction;
		this.fromStart = fromStart;
		this.description = description;
	}

	/** The speed that is actually driven on that ice, in blocks per second. */
	public int speedOn(Ice ice, int requested) {
		return Math.min(requested, (int) Math.floor(trackIce(ice).topSpeed() * topSpeedFraction));
	}

	/** Whether it is driven on the speedway, which is built when first needed, instead of the flat test track. */
	public boolean onMap() {
		return this == SPEEDWAY || this == TUNNEL;
	}

	/** The map's track is made of blue ice, whatever the flat track is. */
	public Ice trackIce(Ice flatTrack) {
		return onMap() ? Ice.BLUE : flatTrack;
	}

	public static Pattern byId(String id) {
		for (Pattern pattern : values()) {
			if (pattern.id.equals(id)) {
				return pattern;
			}
		}
		return IDLE;
	}
}
