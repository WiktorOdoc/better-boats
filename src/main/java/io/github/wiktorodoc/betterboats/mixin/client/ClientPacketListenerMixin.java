package io.github.wiktorodoc.betterboats.mixin.client;

import io.github.wiktorodoc.betterboats.client.track.BoatTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// RETURN and not TAIL: for the boat you drive these handlers return early
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Shadow
	private ClientLevel level;

	@Inject(method = "handleMoveEntity", at = @At("RETURN"))
	private void betterboats$onMove(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
		BoatTracker.INSTANCE.onMovementPacket(packet.getEntity(level), packet.hasPosition(),
				packet.hasRotation() ? packet.getYRot() : null);
	}

	@Inject(method = "handleEntityPositionSync", at = @At("RETURN"))
	private void betterboats$onPositionSync(ClientboundEntityPositionSyncPacket packet, CallbackInfo ci) {
		BoatTracker.INSTANCE.onMovementPacket(level.getEntity(packet.id()), true, packet.yRot());
	}

	@Inject(method = "handleSetEntityData", at = @At("RETURN"))
	private void betterboats$onEntityData(ClientboundSetEntityDataPacket packet, CallbackInfo ci) {
		if (!(level.getEntity(packet.id()) instanceof AbstractBoat boat)) {
			return;
		}
		Boolean left = null;
		Boolean right = null;
		for (SynchedEntityData.DataValue<?> value : packet.packedItems()) {
			if (value.id() == AbstractBoatAccessor.betterboats$leftPaddle().id()) {
				left = (Boolean) value.value();
			} else if (value.id() == AbstractBoatAccessor.betterboats$rightPaddle().id()) {
				right = (Boolean) value.value();
			}
		}
		if (left != null || right != null) {
			BoatTracker.INSTANCE.onPaddlePacket(boat, left, right);
		}
	}

	// On the network thread, like vanilla handles it, so the time isn't rounded to frames
	@Inject(method = "handlePongResponse", at = @At("HEAD"))
	private void betterboats$onPong(ClientboundPongResponsePacket packet, CallbackInfo ci) {
		BoatTracker.INSTANCE.pings().onPong(packet.time());
	}

	@Inject(method = "handleTeleportEntity", at = @At("RETURN"))
	private void betterboats$onTeleport(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
		BoatTracker.INSTANCE.onTeleport(level.getEntity(packet.id()));
	}
}
