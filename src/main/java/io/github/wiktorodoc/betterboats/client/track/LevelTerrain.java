package io.github.wiktorodoc.betterboats.client.track;

import io.github.wiktorodoc.betterboats.client.prediction.Terrain;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The client's world for predicting one boat: blocks, and the entities the boat bumps into like in vanilla, such as
 * other boats and players.
 */
final class LevelTerrain implements Terrain {
	private static final double TOUCHING = 0.01;
	/** How far a boat is moved to find out whether a side touches a block. */
	private static final double CONTACT_PROBE = 0.02;
	private static final Surface AIR = new Surface(0.9, false);
	private static final Surface WATER = new Surface(0.9, true);
	// Without knowing the blocks, keep the boat from falling through the unloaded world
	private static final Surface UNLOADED = new Surface(0.9, true);

	private final AbstractBoat boat;
	private final Level level;
	private final double halfWidth;
	private final double height;

	LevelTerrain(AbstractBoat boat) {
		this.boat = boat;
		this.level = boat.level();
		this.halfWidth = boat.getBbWidth() / 2.0;
		this.height = boat.getBbHeight();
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
	 * Like vanilla's entity collisions. The driver sees your boat where vanilla shows it to others, so it is where
	 * the red ghost is, not where you are.
	 */
	@Override
	public List<Obstacle> obstacles(Vec3 center, double radius) {
		List<Obstacle> obstacles = new ArrayList<>();
		AABB area = new AABB(center, center).inflate(radius);
		BoatTrack ownTrack = BoatTracker.INSTANCE.ownTrack();
		AbstractBoat ownBoat = ownTrack != null && ownTrack.boat() != boat ? ownTrack.boat() : null;
		for (Entity entity : level.getEntities(boat, area, entity -> !entity.isSpectator() && boat.canCollideWith(entity))) {
			if (ownBoat != null && (entity == ownBoat || entity.getRootVehicle() == ownBoat)) {
				continue; // Below
			}
			obstacles.add(new Obstacle(entity.getBoundingBox(), entity.position().subtract(entity.xOld, entity.yOld, entity.zOld)));
		}
		if (ownBoat != null && ownTrack.own() != null) {
			VanillaInterpolation seenByOthers = ownTrack.own().vanilla();
			Vec3 shift = seenByOthers.position().subtract(ownBoat.position());
			for (Entity entity : ownBoat.getSelfAndPassengers().toList()) {
				if (boat.canCollideWith(entity) && area.intersects(entity.getBoundingBox().move(shift))) {
					obstacles.add(new Obstacle(entity.getBoundingBox().move(shift), seenByOthers.velocity()));
				}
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
