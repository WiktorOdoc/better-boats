package io.github.wiktorodoc.betterboats.boattest.server;

import io.github.wiktorodoc.betterboats.boattest.mixin.ItemFrameAccessor;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/**
 * Makes the speedway look like dirt: a map in an invisible item frame on every block of ice, lighter on packed ice and
 * darker on blue ice, instead of the pressure plates. Boats go through item frames, so it drives the same.
 *
 * <p>These are about 10000 entities, which take the server around 6 ms per tick.
 */
final class DirtTrack {
	/** Maps show markers for item frames on the part of the world they are of, so that is far away. */
	private static final double NOWHERE = 9.0e6;
	private static final int MAP_SIZE = 128;
	private static final int CLUMPS = 260;
	/** From dark to light, in the color numbers of maps. */
	private static final byte[] LIGHT = {
			MapColor.PODZOL.getPackedId(MapColor.Brightness.NORMAL), MapColor.DIRT.getPackedId(MapColor.Brightness.LOW),
			MapColor.DIRT.getPackedId(MapColor.Brightness.NORMAL), MapColor.DIRT.getPackedId(MapColor.Brightness.NORMAL),
			MapColor.DIRT.getPackedId(MapColor.Brightness.HIGH)};
	private static final byte[] DARK = {
			MapColor.TERRACOTTA_BROWN.getPackedId(MapColor.Brightness.LOW), MapColor.TERRACOTTA_BROWN.getPackedId(MapColor.Brightness.HIGH),
			MapColor.COLOR_BROWN.getPackedId(MapColor.Brightness.LOW), MapColor.COLOR_BROWN.getPackedId(MapColor.Brightness.NORMAL),
			MapColor.COLOR_BROWN.getPackedId(MapColor.Brightness.HIGH)};

	private final List<ItemFrame> frames = new ArrayList<>();
	private final Map<BlockPos, BlockState> plates = new LinkedHashMap<>();

	/** @param plates on ice, which are replaced */
	void lay(ServerLevel level, List<BlockPos> plates) {
		if (!frames.isEmpty()) {
			return;
		}
		ItemStack light = map(level, LIGHT);
		ItemStack dark = map(level, DARK);
		for (BlockPos pos : plates) {
			this.plates.put(pos, level.getBlockState(pos));
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), SpeedwayMap.FLAGS);
			ItemFrame frame = new ItemFrame(level, pos, Direction.UP);
			frame.setItem((level.getBlockState(pos.below()).is(Blocks.BLUE_ICE) ? dark : light).copy(), false);
			frame.setInvisible(true);
			((ItemFrameAccessor) frame).boattest$setFixed(true); // So they can't be turned or broken
			level.addFreshEntity(frame);
			frames.add(frame);
		}
	}

	void remove(ServerLevel level) {
		frames.forEach(ItemFrame::discard);
		frames.clear();
		plates.forEach((pos, plate) -> level.setBlock(pos, plate, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
		plates.clear();
	}

	private static ItemStack map(ServerLevel level, byte[] colors) {
		MapItemSavedData data = MapItemSavedData.createFresh(NOWHERE, NOWHERE, (byte) 0, false, false, level.dimension());
		double[][] heights = dirt(colors.length);
		Random random = new Random(colors[0]);
		for (int x = 0; x < MAP_SIZE; x++) {
			for (int z = 0; z < MAP_SIZE; z++) {
				double shade = heights[x][z] * 0.8 + random.nextGaussian() * 0.5 + colors.length / 2.0;
				data.setColor(x, z, colors[Math.clamp((int) Math.floor(shade), 0, colors.length - 1)]);
			}
		}
		MapId id = level.getFreeMapId();
		level.setMapData(id, data.locked());
		ItemStack stack = new ItemStack(Items.FILLED_MAP);
		stack.set(DataComponents.MAP_ID, id);
		return stack;
	}

	/** Long flat clumps, like dirt that was driven over. Those at an edge go on at the other one, so there are no seams. */
	private static double[][] dirt(long seed) {
		Random random = new Random(seed);
		double[][] heights = new double[MAP_SIZE][MAP_SIZE];
		for (int clump = 0; clump < CLUMPS; clump++) {
			double centerX = random.nextInt(MAP_SIZE);
			double centerZ = random.nextInt(MAP_SIZE);
			double length = 6.0 + random.nextInt(30);
			double width = 1.0 + random.nextInt(4);
			double height = random.nextGaussian();
			for (int x = 0; x < MAP_SIZE; x++) {
				for (int z = 0; z < MAP_SIZE; z++) {
					double along = wrapped(x - centerX) / length;
					double across = wrapped(z - centerZ) / width;
					heights[x][z] += height * Math.exp(-along * along - across * across);
				}
			}
		}
		return heights;
	}

	private static double wrapped(double distance) {
		double positive = Math.abs(distance);
		return Math.min(positive, MAP_SIZE - positive);
	}
}
