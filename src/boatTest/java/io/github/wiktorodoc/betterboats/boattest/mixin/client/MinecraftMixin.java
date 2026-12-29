package io.github.wiktorodoc.betterboats.boattest.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@ModifyReturnValue(method = "createTitle", at = @At("RETURN"))
	private String boattest$windowTitle(String title) {
		if (!BoatTest.isActive()) {
			return title;
		}
		return (BoatTest.isSecondRider() ? "RIDER 2 - " : BoatTest.isRider() ? "RIDER 1 - " : "YOU - ") + title;
	}
}
