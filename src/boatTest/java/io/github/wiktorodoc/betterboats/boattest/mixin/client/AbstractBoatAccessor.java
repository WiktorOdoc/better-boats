package io.github.wiktorodoc.betterboats.boattest.mixin.client;

import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractBoat.class)
public interface AbstractBoatAccessor {
	@Accessor("deltaRotation")
	float boattest$turnSpeed();
}
