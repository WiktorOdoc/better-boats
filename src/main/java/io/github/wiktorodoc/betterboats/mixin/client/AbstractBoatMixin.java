package io.github.wiktorodoc.betterboats.mixin.client;

import io.github.wiktorodoc.betterboats.client.track.BoatTracker;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractBoat.class)
public abstract class AbstractBoatMixin {
	// After vanilla moved it towards the last packet, and before its passengers are put on it
	@Inject(method = "tick", at = @At("TAIL"))
	private void betterboats$place(CallbackInfo ci) {
		AbstractBoat boat = (AbstractBoat) (Object) this;
		if (boat.level().isClientSide()) {
			BoatTracker.INSTANCE.onBoatTicked(boat);
		}
	}
}
