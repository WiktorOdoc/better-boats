package io.github.wiktorodoc.betterboats.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.wiktorodoc.betterboats.BetterBoats;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Hotkeys for comparing while driving. Unbound by default, to not conflict with other mods. */
final class BetterBoatsKeys {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(BetterBoats.id("main"));
	private static final KeyMapping TOGGLE_GHOSTS = unbound("key.betterboats.toggle_ghosts");
	private static final KeyMapping TOGGLE_OVERLAY = unbound("key.betterboats.toggle_overlay");

	private BetterBoatsKeys() {
	}

	static void register() {
		KeyMappingHelper.registerKeyMapping(TOGGLE_GHOSTS);
		KeyMappingHelper.registerKeyMapping(TOGGLE_OVERLAY);
	}

	static void handlePresses(Minecraft client) {
		handle(client, TOGGLE_GHOSTS, "betterboats.options.showGhosts", config -> config.showGhosts = !config.showGhosts);
		handle(client, TOGGLE_OVERLAY, "betterboats.options.overlay", config -> config.overlay = !config.overlay);
	}

	/** @param toggle returns the new state */
	private static void handle(Minecraft client, KeyMapping key, String name, Predicate<BetterBoatsConfig> toggle) {
		while (key.consumeClick()) {
			// 26.3 sends keys it doesn't recognize to every unbound mapping
			if (!key.isUnbound()) {
				boolean on = toggle.test(BetterBoatsConfig.get());
				BetterBoatsConfig.save();
				client.gui.hud.setOverlayMessage(
						CommonComponents.optionStatus(Component.translatable(name), on), false);
			}
		}
	}

	private static KeyMapping unbound(String name) {
		return new KeyMapping(name, InputConstants.UNKNOWN.getValue(), CATEGORY);
	}
}
