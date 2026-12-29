package io.github.wiktorodoc.betterboats.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.wiktorodoc.betterboats.BetterBoats;
import io.github.wiktorodoc.betterboats.client.BetterBoatsConfig;
import io.github.wiktorodoc.betterboats.client.track.BoatTrack;
import io.github.wiktorodoc.betterboats.client.track.BoatTracker;
import io.github.wiktorodoc.betterboats.client.track.OwnBoatTrack;
import io.github.wiktorodoc.betterboats.client.track.Pose;
import io.github.wiktorodoc.betterboats.mixin.client.AbstractBoatRendererAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.BoatRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;

public final class GhostRenderer {
	// Plain white, as tinting the wood texture makes the ghosts nearly black
	private static final Identifier TEXTURE = BetterBoats.id("textures/entity/ghost.png");
	private static final int VANILLA_COLOR = 0xFF4040;
	private static final int PREDICTED_COLOR = 0x3C96FF;
	// Keeps a ghost that is exactly on the real boat from flickering
	private static final float SCALE = 1.02F;
	private static final double MODEL_HEIGHT = 0.375;

	private static final List<Ghost> GHOSTS = new ArrayList<>();

	private GhostRenderer() {
	}

	public static void register() {
		// Lambdas, as the context types have different names in 26.3 and 26.4
		LevelExtractionEvents.END_EXTRACTION.register(context -> extract(context.level(), context.deltaTracker()));
		LevelRenderEvents.COLLECT_SUBMITS.register(context ->
				submit(context.levelState().cameraRenderState.pos, context.poseStack(), context.submitNodeCollector()));
	}

	private static void extract(ClientLevel level, DeltaTracker deltaTracker) {
		GHOSTS.clear();
		BetterBoatsConfig config = BetterBoatsConfig.get();
		double now = BoatTracker.nowMs();

		for (BoatTrack track : BoatTracker.INSTANCE.tracks()) {
			AbstractBoat boat = track.boat();
			if (boat.level() != level || boat.isRemoved()) {
				continue;
			}
			OwnBoatTrack own = track.own();
			// In predicted mode, other players' boats are where their blue ghosts would be
			boolean showPredicted = config.showGhosts
					&& (own != null ? config.ownPredictedGhost : config.mode == BetterBoatsConfig.Mode.DEBUG && config.otherPredictedGhosts);
			boolean showVanilla = config.showGhosts && (own != null ? config.ownVanillaGhost : config.otherVanillaGhosts);
			if (own == null && !showPredicted && !showVanilla) {
				continue; // Nothing to draw. Your own boat is predicted anyway, for the overlay's numbers
			}
			float partialTicks = deltaTracker.getGameTimeDeltaPartialTick(!level.tickRateManager().isEntityFrozen(boat));
			Pose vanilla = track.vanilla().get(partialTicks);
			Optional<Pose> predicted = own != null || showPredicted ? track.predicted(now) : Optional.empty();
			if (own != null) {
				Vec3 onScreen = new Vec3(boat.xOld, boat.yOld, boat.zOld).lerp(boat.position(), partialTicks);
				own.onFrame(now, partialTicks);
				own.measureVanilla(now, onScreen, vanilla);
				predicted.ifPresent(pose -> own.measurePredicted(now, onScreen, pose));
			}
			if (showVanilla) {
				addGhost(level, boat, vanilla, VANILLA_COLOR, config);
			}
			if (showPredicted) {
				predicted.ifPresent(pose -> addGhost(level, boat, pose, PREDICTED_COLOR, config));
			}
		}
	}

	private static void addGhost(ClientLevel level, AbstractBoat boat, Pose pose, int rgb, BetterBoatsConfig config) {
		if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(boat) instanceof AbstractBoatRendererAccessor renderer)) {
			return; // Another mod replaced the boat renderer
		}
		Vec3 position = pose.position().add(0.0, config.ghostHeightOffset, 0.0);
		int light = LightCoordsUtil.getLightCoords(level, BlockPos.containing(position.x, position.y + 0.5, position.z));
		int color = (int) Math.round(config.ghostOpacity * 255.0) << 24 | rgb;
		GHOSTS.add(new Ghost(renderer.betterboats$model(), new BoatRenderState(), position, pose.yaw(), color, light));
	}

	private static void submit(Vec3 camera, PoseStack poseStack, SubmitNodeCollector collector) {
		for (Ghost ghost : GHOSTS) {
			Vec3 offset = ghost.position().subtract(camera);
			poseStack.pushPose();
			poseStack.translate(offset.x, offset.y + MODEL_HEIGHT, offset.z);
			poseStack.rotateDegrees(Axis.YP, 180.0F - ghost.yaw());
			// Boat models are upside down and sideways
			poseStack.scale(-SCALE, -SCALE, SCALE);
			poseStack.rotateDegrees(Axis.YP, 90.0F);
			collector.submitModel(ghost.model(), ghost.state(), poseStack, RenderTypes.entityTranslucentCull(TEXTURE),
					ghost.light(), OverlayTexture.NO_OVERLAY, ghost.color(), null, 0);
			poseStack.popPose();
		}
	}

	private record Ghost(EntityModel<BoatRenderState> model, BoatRenderState state, Vec3 position, float yaw, int color, int light) {
	}
}
