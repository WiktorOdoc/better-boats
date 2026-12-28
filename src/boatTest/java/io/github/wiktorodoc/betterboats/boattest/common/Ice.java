package io.github.wiktorodoc.betterboats.boattest.common;

import java.util.function.Supplier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** What the test track is made of. Packed ice slows boats down more, so they reach lower speeds and turn tighter. */
public enum Ice {
	BLUE("blue", () -> Blocks.BLUE_ICE),
	PACKED("packed", () -> Blocks.PACKED_ICE);

	/** Forward thrust of a boat per tick, in blocks per tick squared. */
	private static final double THRUST = 0.04;

	public final String id;
	private final Supplier<Block> block;

	Ice(String id, Supplier<Block> block) {
		this.id = id;
		this.block = block;
	}

	public Block block() {
		return block.get();
	}

	/** What the boat's velocity is multiplied by every tick. */
	public double friction() {
		return block().getFriction();
	}

	/** Holding forward on a straight line, in blocks per second. */
	public double topSpeed() {
		return THRUST / (1.0 - friction()) * 20.0;
	}

	public static Ice byId(String id) {
		for (Ice ice : values()) {
			if (ice.id.equals(id)) {
				return ice;
			}
		}
		return BLUE;
	}
}
