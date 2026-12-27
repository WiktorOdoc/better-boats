package io.github.wiktorodoc.betterboats.boattest.common;

/** What the rider can drive. */
public enum Pattern {
	OVAL("oval", 60, 20, 68, true, "straights up to the speed, then U-turns"),
	FIGURE8("figure8", 30, 15, 50, true, "two circles, larger the faster"),
	STRAIGHT("straight", 72, 10, 72, true, "straight on at the speed"),
	PACE("pace", 0, 0, 0, false, "stays beside you"),
	RAM("ram", 0, 0, 0, false, "drives into you from both sides"),
	IDLE("idle", 0, 0, 0, false, "stands still");

	public final String id;
	/** Blocks per second, 0 if the pattern has no speed. */
	public final int defaultSpeed;
	public final int minSpeed;
	public final int maxSpeed;
	/** Whether it begins with both boats side by side at the start. */
	public final boolean fromStart;
	public final String description;

	Pattern(String id, int defaultSpeed, int minSpeed, int maxSpeed, boolean fromStart, String description) {
		this.id = id;
		this.defaultSpeed = defaultSpeed;
		this.minSpeed = minSpeed;
		this.maxSpeed = maxSpeed;
		this.fromStart = fromStart;
		this.description = description;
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
