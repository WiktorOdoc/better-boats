package io.github.wiktorodoc.betterboats.boattest.server;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import io.github.wiktorodoc.betterboats.boattest.common.DrivePayload;
import io.github.wiktorodoc.betterboats.boattest.common.Pattern;
import io.github.wiktorodoc.betterboats.boattest.common.ProcessWatchdog;
import io.github.wiktorodoc.betterboats.boattest.mixin.ConnectionAccessor;
import io.github.wiktorodoc.betterboats.boattest.mixin.ServerCommonPacketListenerImplAccessor;
import io.netty.channel.Channel;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The server side of the test: commands, boats and lag. */
public final class TestDirector {
	private static final Vec3 RIDER_START = new Vec3(0.5, -60.0, 0.5);
	// Behind +X is the oval's other lane, so you start on the other side
	private static final Vec3 PLAYER_START = new Vec3(-4.5, -60.0, 0.5);
	// The client has to know a boat before it can be put into it
	private static final int TICKS_BEFORE_SPAWN = 20;
	private static final int TICKS_BEFORE_MOUNT = 40;
	private static final int REMOUNT_CHECK_TICKS = 100;
	private static final int DAYLIGHT_TICKS = 6000;

	private final SimulatedLag riderLag;
	private final SimulatedLag playerLag;

	private Pattern pattern = Pattern.byId(System.getProperty("boattest.pattern", Pattern.OVAL.id));
	private int speed = pattern.defaultSpeed;
	private boolean followPlayer = false;
	private int run;
	private int tick;
	private int setupTick = -1;
	private boolean setupIncludesPlayer;
	private @Nullable Vec3 riderPlace;
	private @Nullable AbstractBoat riderBoat;
	private @Nullable AbstractBoat playerBoat;
	private boolean bothJoined;

	public TestDirector() {
		SimulatedLag.Settings initial = SimulatedLag.Settings.NONE.withDelay(
				Integer.getInteger("boattest.lag", 0), Integer.getInteger("boattest.jitter", 0));
		riderLag = new SimulatedLag(initial);
		playerLag = new SimulatedLag(initial);
	}

	public void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			ProcessWatchdog.setGracefulStop(() -> server.halt(false));
			keepDaylight(server);
			BoatTest.report("Server ready");
		});
		ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> onJoin(listener.player, server));
		ServerTickEvents.END_SERVER_TICK.register(this::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> registerCommands(dispatcher));
	}

	private void onJoin(ServerPlayer player, MinecraftServer server) {
		String name = player.getGameProfile().name();
		boolean isRider = name.equals(BoatTest.RIDER_NAME);
		if (!isRider && !name.equals(BoatTest.PLAYER_NAME)) {
			return;
		}
		// So you can use any command while testing. This server only listens on 127.0.0.1
		server.getPlayerList().op(new NameAndId(player.getGameProfile()));

		SimulatedLag lag = isRider ? riderLag : playerLag;
		Channel channel = ((ConnectionAccessor) ((ServerCommonPacketListenerImplAccessor) player.connection).boattest$connection())
				.boattest$channel();
		channel.eventLoop().execute(() -> {
			if (channel.isActive() && channel.pipeline().get("boattest_lag") == null) {
				channel.pipeline().addFirst("boattest_lag", lag.createHandler());
			}
		});
		BoatTest.report(name + " joined");
	}

	private void tick(MinecraftServer server) {
		tick++;
		if (tick % DAYLIGHT_TICKS == 0) {
			keepDaylight(server);
		}
		ServerPlayer rider = find(server, BoatTest.RIDER_NAME);
		ServerPlayer player = find(server, BoatTest.PLAYER_NAME);
		if (rider == null || player == null) {
			bothJoined = false;
			return;
		}
		if (!bothJoined) {
			bothJoined = true;
			begin(true, null);
		}
		if (setupTick >= 0) {
			setUp(server, rider, player);
		} else if (tick % REMOUNT_CHECK_TICKS == 0 && (riderBoat == null || rider.getVehicle() != riderBoat)) {
			begin(false, null); // The rider's boat broke
		}
	}

	/**
	 * @param withPlayer whether you are also put back to the start
	 * @param place where to put the rider, null for the start or beside you, depending on the pattern
	 */
	private void begin(boolean withPlayer, @Nullable Vec3 place) {
		setupTick = 0;
		setupIncludesPlayer = withPlayer;
		riderPlace = place;
	}

	private void setUp(MinecraftServer server, ServerPlayer rider, ServerPlayer player) {
		ServerLevel level = server.overworld();
		if (setupTick == 0) {
			if (riderPlace == null) {
				riderPlace = setupIncludesPlayer || pattern.fromStart ? RIDER_START : player.position().add(3.0, 0.0, 0.0);
			}
			leaveBoat(rider);
			discard(riderBoat);
			rider.teleportTo(riderPlace.x, riderPlace.y, riderPlace.z);
			if (setupIncludesPlayer) {
				leaveBoat(player);
				discard(playerBoat);
				player.teleportTo(PLAYER_START.x, PLAYER_START.y, PLAYER_START.z);
			}
		} else if (setupTick == TICKS_BEFORE_SPAWN) {
			riderBoat = spawnBoat(level, riderPlace);
			if (setupIncludesPlayer) {
				playerBoat = spawnBoat(level, PLAYER_START);
			}
		} else if (setupTick == TICKS_BEFORE_MOUNT) {
			if (riderBoat != null) {
				rider.startRiding(riderBoat, true, false);
			}
			if (setupIncludesPlayer && playerBoat != null) {
				player.startRiding(playerBoat, true, false);
			}
			run++;
			broadcast(server);
			BoatTest.report("Rider drives " + describePattern() + " | lag: you " + playerLag.settings().describe()
					+ ", rider " + riderLag.settings().describe());
			setupTick = -1;
			return;
		}
		setupTick++;
	}

	/** Removes the boat, so that none are left on the track. */
	private static void leaveBoat(ServerPlayer player) {
		Entity vehicle = player.getVehicle();
		player.stopRiding();
		if (vehicle instanceof AbstractBoat boat && boat.getPassengers().isEmpty()) {
			boat.discard();
		}
	}

	private static void discard(@Nullable AbstractBoat boat) {
		if (boat != null) {
			boat.discard();
		}
	}

	private static @Nullable AbstractBoat spawnBoat(ServerLevel level, Vec3 position) {
		AbstractBoat boat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
		if (boat != null) {
			boat.setInitialPos(position.x, position.y, position.z);
			level.addFreshEntity(boat);
		}
		return boat;
	}

	private void broadcast(MinecraftServer server) {
		DrivePayload payload = new DrivePayload(run, pattern.id, speed, RIDER_START, followPlayer);
		server.getPlayerList().getPlayers().forEach(player -> ServerPlayNetworking.send(player, payload));
	}

	private static @Nullable ServerPlayer find(MinecraftServer server, String name) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.getGameProfile().name().equals(name)) {
				return player;
			}
		}
		return null;
	}

	private static void keepDaylight(MinecraftServer server) {
		CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput();
		server.getCommands().performPrefixedCommand(source, "time set noon");
		server.getCommands().performPrefixedCommand(source, "weather clear");
	}

	private String describePattern() {
		return pattern.id + (pattern.defaultSpeed > 0 ? " at " + speed + " blocks/s" : "");
	}

	private void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
		LiteralArgumentBuilder<CommandSourceStack> root = literal("boattest").executes(context -> showHelp(context.getSource()));

		for (Pattern each : Pattern.values()) {
			LiteralArgumentBuilder<CommandSourceStack> node = literal(each.id)
					.executes(context -> drive(context.getSource(), each, each.defaultSpeed));
			if (each.defaultSpeed > 0) {
				node.then(argument("speed", IntegerArgumentType.integer(each.minSpeed, each.maxSpeed))
						.executes(context -> drive(context.getSource(), each, IntegerArgumentType.getInteger(context, "speed"))));
			}
			root.then(node);
		}

		Map<String, List<SimulatedLag>> targets = Map.of(
				"you", List.of(playerLag), "rider", List.of(riderLag), "both", List.of(playerLag, riderLag));
		LiteralArgumentBuilder<CommandSourceStack> lag = literal("lag");
		LiteralArgumentBuilder<CommandSourceStack> stall = literal("stall");
		targets.forEach((who, lags) -> {
			lag.then(literal(who).then(argument("ms", IntegerArgumentType.integer(0, 2000))
					.executes(context -> setLag(context.getSource(), who, lags, IntegerArgumentType.getInteger(context, "ms"), 0))
					.then(argument("jitter", IntegerArgumentType.integer(0, 2000))
							.executes(context -> setLag(context.getSource(), who, lags,
									IntegerArgumentType.getInteger(context, "ms"), IntegerArgumentType.getInteger(context, "jitter"))))));
			stall.then(literal(who).then(argument("ms", IntegerArgumentType.integer(0, 2000))
					.executes(context -> setStall(context.getSource(), who, lags, IntegerArgumentType.getInteger(context, "ms"), 1000))
					.then(argument("every", IntegerArgumentType.integer(100, 10000))
							.executes(context -> setStall(context.getSource(), who, lags,
									IntegerArgumentType.getInteger(context, "ms"), IntegerArgumentType.getInteger(context, "every"))))));
		});
		root.then(lag).then(stall);

		root.then(literal("view")
				.then(literal("you").executes(context -> setView(context.getSource(), true)))
				.then(literal("rider").executes(context -> setView(context.getSource(), false))));
		root.then(literal("reset").executes(context -> {
			begin(true, null);
			return reply(context.getSource(), "Back to the start");
		}));
		root.then(literal("status").executes(context -> reply(context.getSource(), "Rider drives " + describePattern()
				+ "\nLag, you: " + playerLag.settings().describe() + "\nLag, rider: " + riderLag.settings().describe())));
		root.then(literal("stop").executes(context -> stop(context.getSource())));
		dispatcher.register(root);
	}

	private int drive(CommandSourceStack source, Pattern newPattern, int newSpeed) {
		pattern = newPattern;
		speed = newSpeed;
		ServerPlayer rider = find(source.getServer(), BoatTest.RIDER_NAME);
		if (pattern.fromStart) {
			begin(true, null);
		} else if (rider != null && riderBoat != null && rider.getVehicle() == riderBoat) {
			run++;
			broadcast(source.getServer());
			BoatTest.report("Rider drives " + describePattern());
		} else {
			begin(false, null);
		}
		return reply(source, "Rider: " + describePattern() + ", " + pattern.description);
	}

	private int setLag(CommandSourceStack source, String who, List<SimulatedLag> lags, int ms, int jitter) {
		lags.forEach(each -> each.set(each.settings().withDelay(ms, jitter)));
		BoatTest.report("Lag of " + who + ": " + lags.getFirst().settings().describe());
		return reply(source, "Lag of " + who + ": " + lags.getFirst().settings().describe()
				+ ". The tab list ping follows slowly.");
	}

	private int setStall(CommandSourceStack source, String who, List<SimulatedLag> lags, int ms, int every) {
		lags.forEach(each -> each.set(each.settings().withStall(ms, every)));
		BoatTest.report("Lag of " + who + ": " + lags.getFirst().settings().describe());
		return reply(source, "Lag of " + who + ": " + lags.getFirst().settings().describe());
	}

	private int setView(CommandSourceStack source, boolean follow) {
		followPlayer = follow;
		broadcast(source.getServer());
		return reply(source, follow ? "The rider's window follows you" : "The rider's window shows the rider");
	}

	private int stop(CommandSourceStack source) {
		try {
			Files.writeString(BoatTest.dir().resolve("stop.request"), "command");
		} catch (IOException e) {
			return reply(source, "Could not stop, use Ctrl+C in the terminal: " + e);
		}
		return reply(source, "Stopping the boat test");
	}

	private int showHelp(CommandSourceStack source) {
		StringBuilder help = new StringBuilder("Boat test");
		for (Pattern each : Pattern.values()) {
			help.append("\n/boattest ").append(each.id).append(each.defaultSpeed > 0 ? " [speed]" : "")
					.append(": ").append(each.description);
		}
		help.append("\n/boattest lag <you|rider|both> <ms> [jitter]: one way");
		help.append("\n/boattest stall <you|rider|both> <ms> [every]: freezes uploads");
		help.append("\n/boattest view <you|rider>: what the rider's window shows");
		help.append("\n/boattest reset | status | stop");
		return reply(source, help.toString());
	}

	private static int reply(CommandSourceStack source, String message) {
		source.sendSuccess(() -> Component.literal(message), false);
		return 1;
	}
}
