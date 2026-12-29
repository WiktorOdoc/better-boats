package io.github.wiktorodoc.betterboats.client.track;

import io.github.wiktorodoc.betterboats.client.BetterBoatsConfig;
import io.github.wiktorodoc.betterboats.client.prediction.Terrain;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LilyPadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The client's world for predicting one boat: blocks, and the entities the boat bumps into like in vanilla, such as
 * other boats and players.
 */
final class LevelTerrain implements Terrain {
	/** How thick the layer under the boat is that vanilla takes the friction from. */
	private static final double GROUND_LAYER = 0.001;
	/** How far a boat is moved to find out whether a side touches a block. */
	private static final double CONTACT_PROBE = 0.02;
	/** How much further than a boat's position vanilla can show it, in blocks. */
	private static final double VANILLA_DISTANCE = 24.0;
	private static final Surface AIR = new Surface(0.9, false);
	private static final Surface WATER = new Surface(0.9, true);
	// Without knowing the blocks, keep the boat from falling through the unloaded world
	private static final Surface UNLOADED = new Surface(0.9, true);

	private final AbstractBoat boat;
	private final boolean drivenByYou;
	private final Level level;
	private final double halfWidth;
	private final double height;

	LevelTerrain(AbstractBoat boat, boolean drivenByYou) {
		this.boat = boat;
		this.drivenByYou = drivenByYou;
		this.level = boat.level();
		this.halfWidth = boat.getBbWidth() / 2.0;
		this.height = boat.getBbHeight();
	}

	/**
	 * Like vanilla's ground friction: the blocks whose collision overlaps a thin layer under the boat. Blocks that only
	 * touch its edge don't count, like the bottom of a wall that starts at the height of the ice.
	 */
	@Override
	public Surface surfaceAt(Vec3 position) {
		BlockPos center = BlockPos.containing(position);
		// Not hasChunkAt, which is always true on the client
		if (!level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(center.getX()), SectionPos.blockToSectionCoord(center.getZ()))) {
			return UNLOADED;
		}
		AABB layer = new AABB(position.x - halfWidth, position.y - GROUND_LAYER, position.z - halfWidth,
				position.x + halfWidth, position.y, position.z + halfWidth);
		VoxelShape layerShape = Shapes.create(layer);
		int minX = Mth.floor(layer.minX) - 1;
		int maxX = Mth.ceil(layer.maxX) + 1;
		int minY = Mth.floor(layer.minY) - 1;
		int maxY = Mth.ceil(layer.maxY) + 1;
		int minZ = Mth.floor(layer.minZ) - 1;
		int maxZ = Mth.ceil(layer.maxZ) + 1;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		double friction = 0.0;
		int count = 0;
		for (int x = minX; x < maxX; x++) {
			for (int z = minZ; z < maxZ; z++) {
				// Vanilla skips the corners, and only looks at the middle height at the edges
				int edges = (x == minX || x == maxX - 1 ? 1 : 0) + (z == minZ || z == maxZ - 1 ? 1 : 0);
				if (edges == 2) {
					continue;
				}
				for (int y = minY; y < maxY; y++) {
					if (edges > 0 && (y == minY || y == maxY - 1)) {
						continue;
					}
					BlockState state = level.getBlockState(pos.set(x, y, z));
					if (!(state.getBlock() instanceof LilyPadBlock)
							&& Shapes.joinIsNotEmpty(state.getCollisionShape(level, pos).move(pos), layerShape, BooleanOp.AND)) {
						friction += state.getBlock().getFriction();
						count++;
					}
				}
			}
		}
		if (count > 0) {
			return new Surface(friction / count, true);
		}
		return level.getFluidState(center).is(FluidTags.WATER) ? WATER : AIR;
	}

	@Override
	public Vec3 collide(Vec3 position, Vec3 movement, List<Obstacle> obstacles, double ticksFromNow) {
		AABB box = boxAt(position);
		List<VoxelShape> shapes = List.of();
		if (!obstacles.isEmpty()) {
			AABB area = box.expandTowards(movement).inflate(1.0e-7);
			shapes = new ArrayList<>();
			for (Obstacle obstacle : obstacles) {
				AABB moved = obstacle.at(ticksFromNow);
				if (moved.intersects(area)) {
					shapes.add(Shapes.create(moved));
				}
			}
		}
		return Entity.collideBoundingBox(CollisionContext.empty(), movement, box, level, shapes);
	}

	/**
	 * Like vanilla's entity collisions. The driver most likely sees other player-driven boats, and your own, where
	 * vanilla shows them, where the red ghosts are, not where they are. That goes for their passengers too. But you see
	 * them where they are predicted in predicted mode, and with soft collisions on, other drivers are taken to have the
	 * mod too.
	 */
	@Override
	public List<Obstacle> obstacles(Vec3 center, double radius, double nowMs) {
		List<Obstacle> obstacles = new ArrayList<>();
		AABB area = new AABB(center, center).inflate(radius);
		// Vanilla can show boats this far from where they are
		AABB searched = area.inflate(VANILLA_DISTANCE);
		BetterBoatsConfig config = BetterBoatsConfig.get();
		boolean soft = config.softCollisions && config.mode == BetterBoatsConfig.Mode.PREDICTED;
		boolean seesPredicted = soft || drivenByYou && config.mode == BetterBoatsConfig.Mode.PREDICTED;
		for (Entity entity : level.getEntities(boat, searched, entity -> !entity.isSpectator() && boat.canCollideWith(entity))) {
			BoatTrack track = entity.getRootVehicle() instanceof AbstractBoat root ? BoatTracker.INSTANCE.track(root) : null;
			AABB box = entity.getBoundingBox();
			Vec3 velocity = entity.position().subtract(entity.xOld, entity.yOld, entity.zOld);
			if (track != null && seesPredicted) {
				if (soft && entity != track.boat()) {
					continue; // Players in a boat don't stick out of it
				}
				box = box.move(track.movedSinceTick(nowMs));
				velocity = track.velocityAtTick();
			} else if (track != null) {
				VanillaInterpolation seen = track.vanilla();
				box = box.move(seen.position().subtract(track.boat().position()));
				velocity = seen.velocity();
			}
			if (box.intersects(area)) {
				obstacles.add(new Obstacle(box, velocity, soft && track != null));
			}
		}
		return obstacles;
	}

	@Override
	public int contacts(Vec3 position) {
		// Only blocks: walls that are ridden along. Entities are only bumped into, which stops the boat anyway
		int contacts = 0;
		if (isBlocked(position, CONTACT_PROBE, 0.0)) {
			contacts |= POSITIVE_X;
		}
		if (isBlocked(position, -CONTACT_PROBE, 0.0)) {
			contacts |= NEGATIVE_X;
		}
		if (isBlocked(position, 0.0, CONTACT_PROBE)) {
			contacts |= POSITIVE_Z;
		}
		if (isBlocked(position, 0.0, -CONTACT_PROBE)) {
			contacts |= NEGATIVE_Z;
		}
		return contacts;
	}

	private boolean isBlocked(Vec3 position, double x, double z) {
		Vec3 movement = new Vec3(x, 0.0, z);
		Vec3 moved = Entity.collideBoundingBox(CollisionContext.empty(), movement, boxAt(position), level, List.of());
		return moved.lengthSqr() < movement.lengthSqr() * 0.25;
	}

	private AABB boxAt(Vec3 position) {
		return new AABB(position.x - halfWidth, position.y, position.z - halfWidth,
				position.x + halfWidth, position.y + height, position.z + halfWidth);
	}
}
