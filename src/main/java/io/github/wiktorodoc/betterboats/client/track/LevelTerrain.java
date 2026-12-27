package io.github.wiktorodoc.betterboats.client.track;

import io.github.wiktorodoc.betterboats.client.prediction.Terrain;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The client's world for prediction. Only blocks count, entities are ignored. */
final class LevelTerrain implements Terrain {
	private static final double TOUCHING = 0.01;
	private static final Surface AIR = new Surface(0.9, false);
	private static final Surface WATER = new Surface(0.9, true);
	// Without knowing the blocks, keep the boat from falling through the unloaded world
	private static final Surface UNLOADED = new Surface(0.9, true);

	private final Level level;
	private final double halfWidth;
	private final double height;

	LevelTerrain(Level level, double width, double height) {
		this.level = level;
		this.halfWidth = width / 2.0;
		this.height = height;
	}

	@Override
	public Surface surfaceAt(Vec3 position) {
		BlockPos center = BlockPos.containing(position);
		// Not hasChunkAt, which is always true on the client
		if (!level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(center.getX()), SectionPos.blockToSectionCoord(center.getZ()))) {
			return UNLOADED;
		}
		int y = Mth.floor(position.y - TOUCHING);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		double friction = 0.0;
		int count = 0;
		for (int x = Mth.floor(position.x - halfWidth); x <= Mth.floor(position.x + halfWidth); x++) {
			for (int z = Mth.floor(position.z - halfWidth); z <= Mth.floor(position.z + halfWidth); z++) {
				BlockState state = level.getBlockState(pos.set(x, y, z));
				VoxelShape shape = state.getCollisionShape(level, pos);
				if (!shape.isEmpty() && Math.abs(y + shape.max(Direction.Axis.Y) - position.y) < TOUCHING) {
					friction += state.getBlock().getFriction();
					count++;
				}
			}
		}
		if (count > 0) {
			return new Surface(friction / count, true);
		}
		return level.getFluidState(center).is(FluidTags.WATER) ? WATER : AIR;
	}

	@Override
	public Vec3 collide(Vec3 position, Vec3 movement) {
		AABB box = new AABB(position.x - halfWidth, position.y, position.z - halfWidth,
				position.x + halfWidth, position.y + height, position.z + halfWidth);
		return Entity.collideBoundingBox(CollisionContext.empty(), movement, box, level, List.of());
	}
}
