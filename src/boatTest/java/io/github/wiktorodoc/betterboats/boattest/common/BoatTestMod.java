package io.github.wiktorodoc.betterboats.boattest.common;

import io.github.wiktorodoc.betterboats.boattest.server.TestDirector;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

public final class BoatTestMod implements ModInitializer {
	@Override
	public void onInitialize() {
		if (!BoatTest.isActive()) {
			return;
		}
		PayloadTypeRegistry.clientboundPlay().register(DrivePayload.TYPE, DrivePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LapsPayload.TYPE, LapsPayload.CODEC);
		if (BoatTest.isServer()) {
			new TestDirector().register();
		}
	}
}
