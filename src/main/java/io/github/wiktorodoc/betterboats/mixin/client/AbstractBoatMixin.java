package io.github.wiktorodoc.betterboats.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.wiktorodoc.betterboats.client.track.BoatTracker;
import io.github.wiktorodoc.betterboats.client.track.SoftCollisions;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractBoat.class)
public abstract class AbstractBoatMixin {
	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/boat/AbstractBoat;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"))
	private void betterboats$softenCollisions(AbstractBoat boat, MoverType type, Vec3 movement, Operation<Void> original) {
		if (boat.level().isClientSide()) {
			SoftCollisions.move(boat, movement, softened -> original.call(boat, type, softened));
		} else {
			original.call(boat, type, movement);
		}
	}

	// After vanilla moved it towards the last packet, and before its passengers are put on it
	@Inject(method = "tick", at = @At("TAIL"))
	private void betterboats$place(CallbackInfo ci) {
		AbstractBoat boat = (AbstractBoat) (Object) this;
		if (boat.level().isClientSide()) {
			BoatTracker.INSTANCE.onBoatTicked(boat);
		}
	}
}
