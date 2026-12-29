package io.github.wiktorodoc.betterboats.boattest.server;

import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The speedway's own start sequence, made of redstone: a changed note block starts it, the lamps above the start line
 * come on after 3.7 seconds, and go off after 6.9, which is the start. While they are on, a boat on the start line's
 * pressure plates raises a barrier of ice in front of it.
 */
final class StartLights {
	/** An observer below it starts the sequence. */
	private static final BlockPos NOTE_BLOCK = new BlockPos(-141, 14, -103);
	/** All of them are switched together. */
	private static final BlockPos LAMP = new BlockPos(-130, 22, -94);
	/** Until everything is back to how it was, so that the next sequence doesn't mix with this one. */
	private static final int SEQUENCE_TICKS = 160;
	private static final int GIVE_UP_TICKS = 240;

	private boolean wanted;
	private boolean running;
	private boolean lit;
	private int ticksSinceStart = SEQUENCE_TICKS;

	/** Starts the sequence, as soon as the one before is over. */
	void start() {
		wanted = true;
		running = false;
	}

	void cancel() {
		wanted = false;
		running = false;
	}

	/** @return true once, when the lamps went off */
	boolean tick(ServerLevel level) {
		ticksSinceStart++;
		if (wanted && ticksSinceStart >= SEQUENCE_TICKS) {
			wanted = false;
			running = true;
			lit = false;
			ticksSinceStart = 0;
			BlockState state = level.getBlockState(NOTE_BLOCK);
			if (state.getBlock() instanceof NoteBlock) {
				level.setBlock(NOTE_BLOCK, state.cycle(NoteBlock.NOTE), Block.UPDATE_ALL);
			}
			return false;
		}
		if (!running) {
			return false;
		}
		BlockState lamp = level.getBlockState(LAMP);
		boolean on = lamp.hasProperty(RedstoneLampBlock.LIT) && lamp.getValue(RedstoneLampBlock.LIT);
		if (on) {
			lit = true;
		} else if (lit) {
			running = false;
			return true;
		}
		if (ticksSinceStart > GIVE_UP_TICKS) {
			running = false;
			BoatTest.report("The start lights didn't work, starting without them");
			return true;
		}
		return false;
	}
}
