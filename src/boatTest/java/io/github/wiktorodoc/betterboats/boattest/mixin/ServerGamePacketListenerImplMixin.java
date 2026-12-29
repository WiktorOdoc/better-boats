package io.github.wiktorodoc.betterboats.boattest.mixin;

import io.github.wiktorodoc.betterboats.boattest.server.LapTimer;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {
	@Shadow
	public ServerPlayer player;

	// RETURN, as it also returns early, and after the boat was moved. Only on the server thread
	@Inject(method = "handleMoveVehicle", at = @At("RETURN"))
	private void boattest$countTick(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
		LapTimer.onMove(player.getGameProfile().name(), player.getRootVehicle().position());
	}
}
