package io.github.wiktorodoc.betterboats.boattest.client;

import io.github.wiktorodoc.betterboats.boattest.client.pilot.RiderPilot;
import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import io.github.wiktorodoc.betterboats.boattest.common.DrivePayload;
import io.github.wiktorodoc.betterboats.boattest.common.LapsPayload;
import io.github.wiktorodoc.betterboats.boattest.common.ProcessWatchdog;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

public final class BoatTestClient implements ClientModInitializer {
	private static @Nullable RiderPilot pilot;
	private static @Nullable SyncMeter meter;
	private static @Nullable DrivePayload drive;
	private static List<LapsPayload.Laps> laps = List.of();

	private boolean cameraSetUp;
	private boolean connectionFailed;

	public static @Nullable RiderPilot pilot() {
		return pilot;
	}

	public static @Nullable SyncMeter meter() {
		return meter;
	}

	public static @Nullable DrivePayload drive() {
		return drive;
	}

	/** On the speedway, empty before the first race. */
	public static List<LapsPayload.Laps> laps() {
		return laps;
	}

	@Override
	public void onInitializeClient() {
		if (!BoatTest.isActive()) {
			return;
		}
		ProcessWatchdog.setGracefulStop(() -> {
			Minecraft client = Minecraft.getInstance();
			client.execute(client::stop);
		});

		TruthLink truth = TruthLink.open();
		meter = new SyncMeter(truth);
		pilot = new RiderPilot(truth, BoatTest.isRider());

		ClientPlayNetworking.registerGlobalReceiver(DrivePayload.TYPE, (payload, context) -> {
			drive = payload;
			if (pilot != null) {
				pilot.follow(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(LapsPayload.TYPE, (payload, context) -> laps = payload.drivers());
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		LevelExtractionEvents.END_EXTRACTION.register(context -> meter.onFrame(context.level(), context.deltaTracker()));
	}

	private void tick(Minecraft client) {
		if (!connectionFailed && client.gui.screen() instanceof DisconnectedScreen) {
			connectionFailed = true;
			// The marker makes the launcher end the test
			BoatTest.report("FAILED: " + (BoatTest.isRider() ? BoatTest.name() : "your game")
					+ " lost the connection, the reason is in logs/server.log");
		}
		if (!BoatTest.isRider() || client.player == null || client.level == null) {
			return;
		}
		if (!cameraSetUp) {
			cameraSetUp = true;
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		}
		// Only the camera: steering and sending the boat's position don't depend on where it is
		Entity camera = client.player;
		if (drive != null && drive.followPlayer()) {
			for (Player player : client.level.players()) {
				if (player.getGameProfile().name().equals(BoatTest.PLAYER_NAME)) {
					camera = player;
				}
			}
		}
		if (client.getCameraEntity() != camera) {
			client.setCameraEntity(camera);
		}
	}
}
