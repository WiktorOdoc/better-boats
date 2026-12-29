package io.github.wiktorodoc.betterboats.client;

import io.github.wiktorodoc.betterboats.client.render.GhostRenderer;
import io.github.wiktorodoc.betterboats.client.track.BoatTracker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public final class BetterBoatsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		BetterBoatsConfig.init();
		BetterBoatsKeys.register();
		ClientTickEvents.START_CLIENT_TICK.register(BoatTracker.INSTANCE::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			BetterBoatsConfig.reloadIfChanged();
			BetterBoatsKeys.handlePresses(client);
			BoatTracker.INSTANCE.tick(client);
		});
		GhostRenderer.register();
	}
}
