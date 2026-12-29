package io.github.wiktorodoc.betterboats.boattest.server;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.wiktorodoc.betterboats.boattest.common.BoatTest;
import io.github.wiktorodoc.betterboats.boattest.common.DrivePayload;
import io.github.wiktorodoc.betterboats.boattest.common.Ice;
import io.github.wiktorodoc.betterboats.boattest.common.LapsPayload;
import io.github.wiktorodoc.betterboats.boattest.common.Pattern;
import io.github.wiktorodoc.betterboats.boattest.common.ProcessWatchdog;
import io.github.wiktorodoc.betterboats.boattest.mixin.ConnectionAccessor;
import io.github.wiktorodoc.betterboats.boattest.mixin.ServerCommonPacketListenerImplAccessor;
import io.netty.channel.Channel;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The server side of the test: commands, boats and lag. */
public final class TestDirector {
	// Away from the speedway, which is at negative X and Z
	private static final Vec3 RIDER_START = new Vec3(1000.5, -60.0, 0.5);
	// Behind +X is the oval's other lane, so you start on the other side
	private static final Vec3 PLAYER_START = new Vec3(995.5, -60.0, 0.5);
	/** The middles of the gates behind the speedway's start line from the inside to the outside, facing +X. */
	private static final Vec3 GATE_1 = new Vec3(-141.0, 14.0, -99.5);
	private static final Vec3 GATE_2 = new Vec3(-141.0, 14.0, -95.5);
	private static final Vec3 GATE_3 = new Vec3(-141.0, 14.0, -91.5);
	private static final Vec3 GATE_4 = new Vec3(-141.0, 14.0, -87.5);
	/** Above the flat track, where the riders that only race wait unseen during other patterns. */
	private static final Vec3 PARKED = new Vec3(1000.5, -40.0, 0.5);
	/** The west end of the ice line with gaps, beside the speedway, facing +X. */
	private static final Vec3 TUNNEL_RIDER_START = new Vec3(-185.5, 14.0, -65.5);
	private static final float FACING_EAST = -90.0F;
	// The client has to know a boat before it can be put into it
	/** Players wait this far behind their boat, as they would push it away before they are put into it. */
	private static final double BEHIND_BOAT = 2.0;
	private static final int TICKS_BEFORE_SPAWN = 20;
	private static final int TICKS_BEFORE_MOUNT = 40;
	private static final int REMOUNT_CHECK_TICKS = 100;
	/** The top layer of the flat world, right below the boats. */
	private static final int ICE_Y = -61;
	/** Like the server's view distance, so what you see is converted too. */
	private static final int ICE_RADIUS_CHUNKS = 16;
	/** Beside the start lanes for the wall pattern: the rider's towards +X, yours towards -X. */
	private static final int[] WALL_X = {1003, 992};
	private static final int WALL_LENGTH = 400;
	/** Empty boats in the rider's first lane for the crash pattern, this far apart along Z. */
	private static final int OBSTACLE_SPACING = 40;
	private static final int OBSTACLES = 6;
	/** Per tick, so switching doesn't freeze the server. */
	private static final int CHUNKS_PER_TICK = 48;

	private final Driver you;
	private final Driver rider;
	/** Only on the speedway. */
	private final List<Driver> extraRiders;
	private final List<Driver> everyone;

	private Pattern pattern = Pattern.byId(System.getProperty("boattest.pattern", Pattern.SPEEDWAY.id));
	private int speed = pattern.defaultSpeed;
	private boolean followPlayer = false;
	private boolean autopilot = Boolean.getBoolean("boattest.autopilot");
	private Ice ice = Ice.byId(System.getProperty("boattest.ice", Ice.BLUE.id));
	/** Chunks whose ice is already {@link #ice}. */
	private final Set<Long> iceDone = new HashSet<>();
	private int run;
	private int tick;
	private int setupTick = -1;
	/** Who is put into a new boat. */
	private List<Driver> setupDrivers = List.of();
	private boolean wallsBuilt;
	/** Done once the speedway can be used, null before it is built. */
	private @Nullable CompletableFuture<?> speedway;
	private final DirtTrack dirt = new DirtTrack();
	private boolean dirtWanted = true;
	private final StartLights startLights = new StartLights();
	/** Whether the riders may go. */
	private boolean started = true;
	private boolean ready;
	private final List<AbstractBoat> obstacles = new ArrayList<>();
	private boolean allJoined;

	public TestDirector() {
		SimulatedLag.Settings initial = SimulatedLag.Settings.NONE.withDelay(
				Integer.getInteger("boattest.lag", 0), Integer.getInteger("boattest.jitter", 0));
		you = new Driver(BoatTest.PLAYER_NAME, EntityTypes.ACACIA_BOAT, initial);
		rider = new Driver(BoatTest.RIDER_NAME, EntityTypes.DARK_OAK_BOAT, initial);
		extraRiders = List.of(
				new Driver(BoatTest.RIDER2_NAME, EntityTypes.PALE_OAK_BOAT, initial),
				new Driver(BoatTest.RIDER3_NAME, EntityTypes.BAMBOO_RAFT, initial));
		everyone = List.of(you, rider, extraRiders.get(0), extraRiders.get(1));
	}

	public void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			ProcessWatchdog.setGracefulStop(() -> server.halt(false));
			setUpWorld(server);
		});
		ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> onJoin(listener.player, server));
		ServerTickEvents.END_SERVER_TICK.register(this::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> registerCommands(dispatcher));
	}

	private void onJoin(ServerPlayer player, MinecraftServer server) {
		String name = player.getGameProfile().name();
		Driver driver = everyone.stream().filter(each -> each.name.equals(name)).findFirst().orElse(null);
		if (driver == null) {
			return;
		}
		// So you can use any command while testing. This server only listens on 127.0.0.1
		server.getPlayerList().op(new NameAndId(player.getGameProfile()));
		if (extraRiders.contains(driver) && pattern != Pattern.SPEEDWAY) {
			park(player);
		}

		Channel channel = ((ConnectionAccessor) ((ServerCommonPacketListenerImplAccessor) player.connection).boattest$connection())
				.boattest$channel();
		channel.eventLoop().execute(() -> {
			if (channel.isActive() && channel.pipeline().get("boattest_lag") == null) {
				channel.pipeline().addFirst("boattest_lag", driver.lag.createHandler());
			}
		});
		BoatTest.report(name + " joined");
	}

	private void tick(MinecraftServer server) {
		tick++;
		// First of all, and nobody goes there before it's done, see SpeedwayMap
		if (pattern.onMap() && !isSpeedwayDone(server)) {
			return;
		}
		if (!ready) {
			ready = true;
			BoatTest.report("Server ready");
		}
		convertIce(server);
		LapsPayload laps = LapTimer.changes();
		if (laps != null) {
			server.getPlayerList().getPlayers().forEach(player -> ServerPlayNetworking.send(player, laps));
		}
		if (!drivers().stream().allMatch(driver -> find(server, driver) != null)) {
			allJoined = false;
			return;
		}
		if (!allJoined) {
			allJoined = true;
			begin(drivers());
		}
		if (startLights.tick(server.overworld())) {
			started = true;
			broadcast(server);
		}
		if (setupTick >= 0) {
			setUp(server);
		} else if (tick % REMOUNT_CHECK_TICKS == 0) {
			// Whose boat broke
			List<Driver> lost = drivers().stream().filter(driver -> driver != you && (driver.boat == null || find(server, driver).getVehicle() != driver.boat)).toList();
			if (!lost.isEmpty()) {
				begin(lost);
			}
		}
	}

	private boolean isSpeedwayDone(MinecraftServer server) {
		if (speedway == null) {
			speedway = SpeedwayMap.build(server.overworld());
			layDirt(server);
		}
		return speedway.isDone();
	}

	private void layDirt(MinecraftServer server) {
		if (speedway == null) {
			return; // Later, when it's built
		}
		if (dirtWanted) {
			dirt.lay(server.overworld(), SpeedwayMap.icePlates(server.overworld()));
		} else {
			dirt.remove(server.overworld());
		}
	}

	/** Who takes part in the current pattern. */
	private List<Driver> drivers() {
		return pattern == Pattern.SPEEDWAY ? everyone : List.of(you, rider);
	}

	private void begin(List<Driver> drivers) {
		setupTick = 0;
		setupDrivers = drivers;
	}

	private void setUp(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (setupTick == 0) {
			LapTimer.setRunning(pattern == Pattern.SPEEDWAY);
			if (setupDrivers.contains(you)) {
				started = pattern != Pattern.SPEEDWAY;
				if (started) {
					startLights.cancel();
				} else {
					startLights.start(); // Already now, as everyone is in their boat long before the lamps go off
				}
			}
			if ((pattern == Pattern.WALL) != wallsBuilt) {
				wallsBuilt = pattern == Pattern.WALL;
				setWalls(level, wallsBuilt);
			}
			obstacles.forEach(Entity::discard);
			obstacles.clear();
			if (pattern != Pattern.SPEEDWAY) {
				parkExtraRiders(server);
			}
			for (Driver driver : setupDrivers) {
				ServerPlayer player = find(server, driver);
				// Not at the start if only the rider begins, for patterns that are relative to you
				driver.place = setupDrivers.contains(you) || pattern.fromStart ? start(driver) : find(server, you).position().add(3.0, 0.0, 0.0);
				leaveBoat(player);
				discard(driver.boat);
				if (extraRiders.contains(driver)) {
					player.setGameMode(GameType.CREATIVE);
				}
				Vec3 behind = driver.place.subtract(Vec3.directionFromRotation(0.0F, facing()).scale(BEHIND_BOAT));
				player.connection.teleport(behind.x, behind.y, behind.z, facing(), 0.0F);
				if (pattern == Pattern.SPEEDWAY) {
					LapTimer.restart(driver.name);
				}
			}
		} else if (setupTick == TICKS_BEFORE_SPAWN) {
			for (Driver driver : setupDrivers) {
				driver.boat = spawnBoat(level, pattern == Pattern.SPEEDWAY ? driver.raceBoat : EntityTypes.OAK_BOAT, driver.place, facing());
			}
			if (pattern == Pattern.CRASH) {
				for (int i = 1; i <= OBSTACLES; i++) {
					AbstractBoat obstacle = spawnBoat(level, EntityTypes.OAK_BOAT, RIDER_START.add(0.0, 0.0, i * OBSTACLE_SPACING), 0.0F);
					if (obstacle != null) {
						obstacles.add(obstacle);
					}
				}
			}
		} else if (setupTick == TICKS_BEFORE_MOUNT) {
			for (Driver driver : setupDrivers) {
				if (driver.boat != null) {
					find(server, driver).startRiding(driver.boat, true, false);
				}
			}
			run++;
			broadcast(server);
			BoatTest.report("Rider drives " + describePattern() + " | lag: " + describeLag(", "));
			setupTick = -1;
			return;
		}
		setupTick++;
	}

	/** Two blocks high, along Z, and gone again for the other patterns, whose lanes cross them. */
	private static void setWalls(ServerLevel level, boolean present) {
		BlockState state = (present ? Blocks.STONE_BRICKS : Blocks.AIR).defaultBlockState();
		for (int x : WALL_X) {
			for (int z = -WALL_LENGTH; z <= WALL_LENGTH; z++) {
				for (int y = ICE_Y + 1; y <= ICE_Y + 2; y++) {
					level.setBlock(new BlockPos(x, y, z), state, Block.UPDATE_CLIENTS);
				}
			}
		}
	}

	private void parkExtraRiders(MinecraftServer server) {
		for (Driver driver : extraRiders) {
			ServerPlayer player = find(server, driver);
			if (player != null) {
				park(player);
			}
		}
	}

	/** Out of the way of the other patterns, but still there for the next race. */
	private static void park(ServerPlayer player) {
		leaveBoat(player);
		player.setGameMode(GameType.SPECTATOR);
		player.teleportTo(PARKED.x, PARKED.y, PARKED.z);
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

	private Vec3 start(Driver driver) {
		return switch (pattern) {
			case SPEEDWAY -> driver == you ? GATE_1 : driver == rider ? GATE_2 : driver == extraRiders.get(0) ? GATE_3 : GATE_4;
			case TUNNEL -> driver == you ? GATE_3 : TUNNEL_RIDER_START; // The ice line is in view from there
			default -> driver == you ? PLAYER_START : RIDER_START;
		};
	}

	private float facing() {
		return pattern.onMap() ? FACING_EAST : 0.0F;
	}

	private static @Nullable AbstractBoat spawnBoat(ServerLevel level, EntityType<? extends AbstractBoat> type, Vec3 position, float yaw) {
		AbstractBoat boat = type.create(level, EntitySpawnReason.COMMAND);
		if (boat != null) {
			boat.setInitialPos(position.x, position.y, position.z);
			boat.setYRot(yaw);
			boat.setYHeadRot(yaw);
			level.addFreshEntity(boat);
		}
		return boat;
	}

	/**
	 * The world generates blue ice. Loaded chunks near the players get the chosen ice a few at a time, nearest first,
	 * so also chunks that load later while driving.
	 */
	private void convertIce(MinecraftServer server) {
		ServerLevel level = server.overworld();
		Block from = ice == Ice.BLUE ? Ice.PACKED.block() : Ice.BLUE.block();
		BlockState to = ice.block().defaultBlockState();
		int budget = CHUNKS_PER_TICK;
		for (int ring = 0; ring <= ICE_RADIUS_CHUNKS && budget > 0; ring++) {
			for (ServerPlayer player : level.players()) {
				ChunkPos center = player.chunkPosition();
				for (int dx = -ring; dx <= ring && budget > 0; dx++) {
					for (int dz = -ring; dz <= ring && budget > 0; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
							continue;
						}
						int chunkX = center.x() + dx;
						int chunkZ = center.z() + dz;
						LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
						if (chunk == null || !iceDone.add(ChunkPos.pack(chunkX, chunkZ))) {
							continue; // Not loaded yet, or done
						}
						budget--;
						BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
						for (int x = 0; x < 16; x++) {
							for (int z = 0; z < 16; z++) {
								pos.set(chunkX * 16 + x, ICE_Y, chunkZ * 16 + z);
								if (chunk.getBlockState(pos).is(from)) {
									level.setBlock(pos, to, Block.UPDATE_CLIENTS);
								}
							}
						}
					}
				}
			}
		}
	}

	private void broadcast(MinecraftServer server) {
		for (Driver driver : everyone) {
			ServerPlayer player = find(server, driver);
			if (player != null) {
				ServerPlayNetworking.send(player, new DrivePayload(run, pattern.id, pattern.speedOn(ice, speed), start(driver),
						followPlayer, autopilot, started, pattern.trackIce(ice).friction()));
			}
		}
	}

	private static @Nullable ServerPlayer find(MinecraftServer server, Driver driver) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.getGameProfile().name().equals(driver.name)) {
				return player;
			}
		}
		return null;
	}

	/** Always noon with clear weather, and no mobs in the way. */
	private static void setUpWorld(MinecraftServer server) {
		CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput();
		for (String command : List.of("time set noon", "weather clear", "gamerule advance_time false", "gamerule advance_weather false",
				"gamerule spawn_mobs false")) {
			server.getCommands().performPrefixedCommand(source, command);
		}
	}

	private String describePattern() {
		String description = pattern.id;
		if (pattern.defaultSpeed > 0) {
			int driven = pattern.speedOn(ice, speed);
			description += " at " + driven + " blocks/s" + (driven < speed ? " (" + speed + " is too fast here)" : "");
		}
		return description + (pattern.onMap() ? " on the map" : " on " + ice.id + " ice") + (autopilot ? ", your autopilot on" : "");
	}

	private String describeLag(String separator) {
		return drivers().stream().map(driver -> driver.name + " " + driver.lag.settings().describe()).collect(Collectors.joining(separator));
	}

	private void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
		LiteralArgumentBuilder<CommandSourceStack> root = literal("boattest").executes(context -> showHelp(context.getSource()));

		for (Pattern each : Pattern.values()) {
			LiteralArgumentBuilder<CommandSourceStack> node = literal(each.id)
					.executes(context -> drive(context.getSource(), each, each.defaultSpeed));
			if (each.defaultSpeed > 0) {
				node.then(argument("speed", integer(each.minSpeed, each.maxSpeed))
						.executes(context -> drive(context.getSource(), each, IntegerArgumentType.getInteger(context, "speed"))));
			}
			root.then(node);
		}

		Map<String, List<SimulatedLag>> targets = Map.of(
				"you", List.of(you.lag), "rider1", List.of(rider.lag), "rider2", List.of(extraRiders.get(0).lag),
				"rider3", List.of(extraRiders.get(1).lag),
				"all", everyone.stream().map(driver -> driver.lag).toList());
		LiteralArgumentBuilder<CommandSourceStack> lag = literal("lag");
		LiteralArgumentBuilder<CommandSourceStack> stall = literal("stall");
		targets.forEach((who, lags) -> {
			lag.then(literal(who).then(argument("ms", integer(0, 2000))
					.executes(context -> setLag(context.getSource(), who, lags, IntegerArgumentType.getInteger(context, "ms"), 0))
					.then(argument("jitter", integer(0, 2000))
							.executes(context -> setLag(context.getSource(), who, lags,
									IntegerArgumentType.getInteger(context, "ms"), IntegerArgumentType.getInteger(context, "jitter"))))));
			stall.then(literal(who).then(argument("ms", integer(0, 2000))
					.executes(context -> setStall(context.getSource(), who, lags, IntegerArgumentType.getInteger(context, "ms"), 1000))
					.then(argument("every", integer(100, 10000))
							.executes(context -> setStall(context.getSource(), who, lags,
									IntegerArgumentType.getInteger(context, "ms"), IntegerArgumentType.getInteger(context, "every"))))));
		});
		root.then(lag).then(stall);

		LiteralArgumentBuilder<CommandSourceStack> iceNode = literal("ice");
		for (Ice each : Ice.values()) {
			iceNode.then(literal(each.id).executes(context -> setIce(context.getSource(), each)));
		}
		root.then(iceNode);
		root.then(literal("dirt")
				.then(literal("on").executes(context -> setDirt(context.getSource(), true)))
				.then(literal("off").executes(context -> setDirt(context.getSource(), false))));
		root.then(literal("autopilot")
				.then(literal("on").executes(context -> setAutopilot(context.getSource(), true)))
				.then(literal("off").executes(context -> setAutopilot(context.getSource(), false))));
		root.then(literal("view")
				.then(literal("you").executes(context -> setView(context.getSource(), true)))
				.then(literal("rider").executes(context -> setView(context.getSource(), false))));
		root.then(literal("reset").executes(context -> {
			begin(drivers());
			return reply(context.getSource(), "Back to the start");
		}));
		root.then(literal("status").executes(context -> reply(context.getSource(), "Rider drives " + describePattern()
				+ "\nLag: " + describeLag("\nLag: "))));
		root.then(literal("stop").executes(context -> stop(context.getSource())));
		dispatcher.register(root);
	}

	private int drive(CommandSourceStack source, Pattern newPattern, int newSpeed) {
		pattern = newPattern;
		speed = newSpeed;
		if (pattern == Pattern.SPEEDWAY && !extraRiders.stream().allMatch(driver -> find(source.getServer(), driver) != null)) {
			BoatTest.report(BoatTest.RIDERS_NEEDED);
			allJoined = false; // The race begins once they are there
			return reply(source, "The other riders' games are starting, then the race begins");
		}
		ServerPlayer first = find(source.getServer(), rider);
		if (pattern.fromStart) {
			begin(drivers());
		} else if (first != null && rider.boat != null && first.getVehicle() == rider.boat) {
			parkExtraRiders(source.getServer());
			LapTimer.setRunning(false);
			startLights.cancel();
			started = true;
			run++;
			broadcast(source.getServer());
			BoatTest.report("Rider drives " + describePattern());
		} else {
			begin(List.of(rider));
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

	private int setIce(CommandSourceStack source, Ice newIce) {
		ice = newIce;
		iceDone.clear();
		begin(drivers());
		BoatTest.report("Track: " + ice.id + " ice, boats reach " + Math.round(ice.topSpeed()) + " blocks/s");
		return reply(source, "Track: " + ice.id + " ice, back to the start. Boats reach " + Math.round(ice.topSpeed()) + " blocks/s");
	}

	private int setDirt(CommandSourceStack source, boolean on) {
		dirtWanted = on;
		layDirt(source.getServer());
		return reply(source, on ? "The speedway has maps of dirt on its ice" : "The speedway has pressure plates on its ice");
	}

	private int setAutopilot(CommandSourceStack source, boolean on) {
		autopilot = on;
		if (on && pattern.fromStart) {
			begin(drivers());
		} else {
			broadcast(source.getServer());
		}
		return reply(source, on ? "Your game drives the pattern too, in its own lane" : "You drive yourself");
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
		help.append("\n/boattest lag <you|rider1|rider2|rider3|all> <ms> [jitter]: one way");
		help.append("\n/boattest stall <you|rider1|rider2|rider3|all> <ms> [every]: freezes uploads");
		help.append("\n/boattest ice <blue|packed>: what the track is made of");
		help.append("\n/boattest dirt <on|off>: maps of dirt or pressure plates on the speedway's ice");
		help.append("\n/boattest autopilot <on|off>: your game drives the pattern too");
		help.append("\n/boattest view <you|rider>: what the riders' windows show");
		help.append("\n/boattest reset | status | stop");
		return reply(source, help.toString());
	}

	/**
	 * 26.4 only takes its own argument types, which 26.3 doesn't have, so it's looked up. Reading it works the same
	 * in both, with {@link IntegerArgumentType#getInteger}.
	 */
	private static ArgumentType<Integer> integer(int min, int max) {
		try {
			Class<?> wrapper = Class.forName("net.minecraft.commands.arguments.IntegerArgument");
			@SuppressWarnings("unchecked")
			ArgumentType<Integer> type = (ArgumentType<Integer>) wrapper.getMethod("integer", int.class, int.class).invoke(null, min, max);
			return type;
		} catch (ClassNotFoundException e) {
			return IntegerArgumentType.integer(min, max); // 26.3
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Can't make an integer argument", e);
		}
	}

	private static int reply(CommandSourceStack source, String message) {
		source.sendSuccess(() -> Component.literal(message), false);
		return 1;
	}

	private static final class Driver {
		private final String name;
		private final EntityType<? extends AbstractBoat> raceBoat;
		private final SimulatedLag lag;
		private @Nullable AbstractBoat boat;
		/** Where they are put. */
		private Vec3 place = Vec3.ZERO;

		private Driver(String name, EntityType<? extends AbstractBoat> raceBoat, SimulatedLag.Settings lag) {
			this.name = name;
			this.raceBoat = raceBoat;
			this.lag = new SimulatedLag(lag);
		}
	}
}
