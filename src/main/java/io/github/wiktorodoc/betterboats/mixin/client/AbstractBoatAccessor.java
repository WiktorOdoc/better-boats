package io.github.wiktorodoc.betterboats.mixin.client;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractBoat.class)
public interface AbstractBoatAccessor {
	@Accessor("DATA_ID_PADDLE_LEFT")
	static EntityDataAccessor<Boolean> betterboats$leftPaddle() {
		throw new AssertionError();
	}

	@Accessor("DATA_ID_PADDLE_RIGHT")
	static EntityDataAccessor<Boolean> betterboats$rightPaddle() {
		throw new AssertionError();
	}
}
