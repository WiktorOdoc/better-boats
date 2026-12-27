package io.github.wiktorodoc.betterboats.boattest.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.wiktorodoc.betterboats.boattest.client.TestOverlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class HudMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void boattest$overlay(CallbackInfo ci, @Local(argsOnly = true) GuiGraphicsExtractor graphics) {
		TestOverlay.extract(graphics);
	}
}
