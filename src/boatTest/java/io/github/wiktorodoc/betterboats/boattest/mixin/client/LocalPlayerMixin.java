package io.github.wiktorodoc.betterboats.boattest.mixin.client;

import io.github.wiktorodoc.betterboats.boattest.client.BoatTestClient;
import io.github.wiktorodoc.betterboats.boattest.client.pilot.RiderPilot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	// Right where vanilla passes the keys on to the boat, replacing them
	@Inject(method = "rideTick", at = @At("TAIL"))
	private void boattest$autopilot(CallbackInfo ci) {
		RiderPilot pilot = BoatTestClient.pilot();
		if (pilot != null && ((LocalPlayer) (Object) this).getControlledVehicle() instanceof AbstractBoat boat) {
			pilot.drive(boat);
		}
	}
}
