package io.github.wiktorodoc.betterboats.boattest.server;

import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The race track for the speedway patterns, built into the flat test world when first needed: the track from
 * speedway.litematic, and beside it a 1 block line of blue ice with a gap and a wall on each side, like in nether
 * tunnels.
 *
 * <p>The track's ice has pressure plates on it, except above and beside the start line's pistons (X -138 and -137):
 * there they would power them under every boat.
 */
final class SpeedwayMap {
	private static final String SCHEMATIC = "/boattest/speedway.litematic";
	/** Where the schematic's corner goes: where the track was in the world the racing line was made in. */
	private static final BlockPos ORIGIN = new BlockPos(-264, 9, -202);
	/** What boats on the track are in. */
	private static final int TRACK_Y = 14;
	/** Of everything that is built, with the ice line. */
	private static final int EAST_EDGE = -11;
	private static final int SOUTH_EDGE = -64;
	/** As saved: no shape updates, so fences keep their connections, and nothing reacts to being placed. */
	static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_ON_PLACE;

	// The ice line: from X -190 to -93 along Z -66 at the height of the track, walls at Z -68 and -64
	private static final int TUNNEL_WEST = -190;
	private static final int TUNNEL_EAST = -93;
	private static final int TUNNEL_Z = -66;
	private static final int TUNNEL_ICE_Y = 13;

	private SpeedwayMap() {
	}

	/**
	 * The chunks stay loaded, and nobody may be sent them before the light is done: clients that get one too early keep
	 * parts of the track dark.
	 *
	 * @return done once the light is
	 */
	static CompletableFuture<?> build(ServerLevel level) {
		List<ChunkPos> chunks = ChunkPos.rangeClosed(
				new ChunkPos(SectionPos.blockToSectionCoord(ORIGIN.getX()), SectionPos.blockToSectionCoord(ORIGIN.getZ())),
				new ChunkPos(SectionPos.blockToSectionCoord(EAST_EDGE), SectionPos.blockToSectionCoord(SOUTH_EDGE))).toList();
		chunks.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
		int placed = pasteSchematic(level);
		buildTunnel(level);
		BoatTest.report("Built the speedway (" + placed + " blocks)");
		ThreadedLevelLightEngine light = level.getChunkSource().getLightEngine();
		return CompletableFuture.allOf(chunks.stream().map(chunk -> light.waitForPendingTasks(chunk.x(), chunk.z())).toArray(CompletableFuture[]::new));
	}

	/**
	 * Litematica's format: regions with a palette, and palette indices packed into longs, where an index can span two
	 * longs. Only blocks, as the track needs nothing else.
	 */
	private static int pasteSchematic(ServerLevel level) {
		CompoundTag root;
		try (InputStream stream = SpeedwayMap.class.getResourceAsStream(SCHEMATIC)) {
			if (stream == null) {
				throw new IllegalStateException("Missing " + SCHEMATIC);
			}
			root = NbtIo.readCompressed(stream, NbtAccounter.unlimitedHeap());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		int placed = 0;
		CompoundTag regions = root.getCompoundOrEmpty("Regions");
		for (String name : regions.keySet()) {
			CompoundTag region = regions.getCompoundOrEmpty(name);
			CompoundTag position = region.getCompoundOrEmpty("Position");
			CompoundTag size = region.getCompoundOrEmpty("Size");
			int sizeX = size.getIntOr("x", 0);
			int sizeY = size.getIntOr("y", 0);
			int sizeZ = size.getIntOr("z", 0);
			// A negative size grows towards negative coordinates from the position
			BlockPos corner = ORIGIN.offset(
					position.getIntOr("x", 0) + (sizeX < 0 ? sizeX + 1 : 0),
					position.getIntOr("y", 0) + (sizeY < 0 ? sizeY + 1 : 0),
					position.getIntOr("z", 0) + (sizeZ < 0 ? sizeZ + 1 : 0));
			sizeX = Math.abs(sizeX);
			sizeY = Math.abs(sizeY);
			sizeZ = Math.abs(sizeZ);

			ListTag paletteTag = region.getListOrEmpty("BlockStatePalette");
			BlockState[] palette = new BlockState[paletteTag.size()];
			for (int i = 0; i < palette.length; i++) {
				palette[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK, blockState(paletteTag.getCompoundOrEmpty(i)));
			}
			long[] states = region.getLongArray("BlockStates").orElse(new long[0]);
			int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.length - 1));
			long mask = (1L << bits) - 1;

			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			int volume = sizeX * sizeY * sizeZ;
			for (int i = 0; i < volume; i++) {
				long bit = (long) i * bits;
				int start = (int) (bit >> 6);
				int offset = (int) (bit & 63);
				long value = states[start] >>> offset;
				if (offset + bits > 64) {
					value |= states[start + 1] << (64 - offset);
				}
				int index = (int) (value & mask);
				if (index >= palette.length || palette[index].isAir()) {
					continue;
				}
				int x = i % sizeX;
				int z = i / sizeX % sizeZ;
				int y = i / (sizeX * sizeZ);
				level.setBlock(pos.setWithOffset(corner, x, y, z), palette[index], FLAGS);
				placed++;
			}
		}
		return placed;
	}

	/** Litematica writes block states like Minecraft before 26.1: with "Name" and "Properties". */
	private static CompoundTag blockState(CompoundTag litematica) {
		CompoundTag state = new CompoundTag();
		litematica.getString("Name").ifPresent(name -> state.putString("id", name));
		litematica.getCompound("Properties").ifPresent(properties -> state.put("properties", properties));
		return state;
	}

	/** The pressure plates on ice. */
	static List<BlockPos> icePlates(ServerLevel level) {
		List<BlockPos> plates = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(ORIGIN.getX(), TRACK_Y, ORIGIN.getZ(), EAST_EDGE, TRACK_Y, SOUTH_EDGE)) {
			BlockState ground = level.getBlockState(pos.below());
			if (level.getBlockState(pos).getBlock() instanceof PressurePlateBlock && (ground.is(Blocks.BLUE_ICE) || ground.is(Blocks.PACKED_ICE))) {
				plates.add(pos.immutable());
			}
		}
		return plates;
	}

	private static void buildTunnel(ServerLevel level) {
		// By name, as the colored blocks are grouped differently in 26.3 and 26.4
		BlockState floor = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("black_stained_glass")).defaultBlockState();
		BlockState wall = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("gray_stained_glass")).defaultBlockState();
		BlockState ice = Blocks.BLUE_ICE.defaultBlockState();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = TUNNEL_WEST; x <= TUNNEL_EAST; x++) {
			for (int dz = -2; dz <= 2; dz++) {
				level.setBlock(pos.set(x, TUNNEL_ICE_Y - 1, TUNNEL_Z + dz), floor, FLAGS);
			}
			level.setBlock(pos.set(x, TUNNEL_ICE_Y, TUNNEL_Z), ice, FLAGS);
			for (int y = TUNNEL_ICE_Y; y <= TUNNEL_ICE_Y + 1; y++) {
				level.setBlock(pos.set(x, y, TUNNEL_Z - 2), wall, FLAGS);
				level.setBlock(pos.set(x, y, TUNNEL_Z + 2), wall, FLAGS);
			}
		}
		// Posts at both ends of the ice line
		level.setBlock(pos.set(TUNNEL_WEST - 1, TUNNEL_ICE_Y + 1, TUNNEL_Z), wall, FLAGS);
		level.setBlock(pos.set(TUNNEL_EAST + 1, TUNNEL_ICE_Y + 1, TUNNEL_Z), wall, FLAGS);
	}
}
