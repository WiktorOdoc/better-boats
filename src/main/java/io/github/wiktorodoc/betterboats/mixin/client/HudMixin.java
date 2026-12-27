package io.github.wiktorodoc.betterboats.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.wiktorodoc.betterboats.client.render.SyncOverlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Not Fabric's HudElementRegistry, as its interface differs between 26.3 and 26.4
@Mixin(Hud.class)
public abstract class HudMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void betterboats$overlay(CallbackInfo ci, @Local(argsOnly = true) GuiGraphicsExtractor graphics) {
		SyncOverlay.extract(graphics);
	}

	@Inject(method = "extractDebugOverlay", at = @At("TAIL"))
	private void betterboats$overlayAboveDebug(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		SyncOverlay.extractAboveDebug(graphics);
	}
}
