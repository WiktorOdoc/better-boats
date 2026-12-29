package io.github.wiktorodoc.betterboats.boattest.launcher;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Owns the processes of a boat test: starts them in order, and when anything ends, ends all of them. Doesn't use any
 * Minecraft classes.
 *
 * <p>Each game also watches this process by itself (see ProcessWatchdog), as nothing runs here when it's killed, which
 * is what Ctrl+C in Gradle does on Windows.
 */
public final class BoatTestLauncher {
	private static final String MARKER = "[boat test] ";
	private static final Set<String> PATTERNS = Set.of("oval", "figure8", "straight", "crash", "wall", "speedway", "tunnel", "pace", "ram", "idle");
	private static final Set<String> ICE = Set.of("blue", "packed");
	/** Same as in BoatTest, which this doesn't use as it needs Minecraft's classes. */
	private static final String RIDERS_NEEDED = "The other riders are needed";
	/** Set on every start, as there are three of them, and nobody looks at them much. Far enough to see the boats around. */
	private static final Map<String, String> RIDER_GRAPHICS = Map.ofEntries(
			Map.entry("renderDistance", "6"),
			Map.entry("maxFps", "60"),
			Map.entry("enableVsync", "false"),
			Map.entry("graphicsPreset", "\"custom\""),
			Map.entry("ao", "false"),
			Map.entry("biomeBlendRadius", "0"),
			Map.entry("renderClouds", "\"false\""),
			Map.entry("particles", "2"),
			Map.entry("mipmapLevels", "0"),
			Map.entry("entityShadows", "false"),
			Map.entry("cutoutLeaves", "false"),
			Map.entry("improvedTransparency", "false"),
			Map.entry("textureFiltering", "0"),
			Map.entry("weatherRadius", "3"));
	private static final Pattern SOFT_COLLISIONS = Pattern.compile("\"softCollisions\"\\s*:\\s*\\w+\\s*,?\\s*");
	private static final Pattern SOFT_COLLISIONS_OFF = Pattern.compile("\"softCollisions\"\\s*:\\s*false");
	private static final String FAILURE = "FAILED: ";
	private static final long SERVER_TIMEOUT_SECONDS = 300;
	private static final long CLIENT_TIMEOUT_SECONDS = 300;
	private static final long STOP_TIMEOUT_SECONDS = 15;

	private final Path root;
	private final Path dir;
	private final String pattern;
	private final String lag;
	private final String jitter;
	private final String ice;
	private final String autopilot;

	private final List<Child> children = new ArrayList<>();
	private final CountDownLatch serverReady = new CountDownLatch(1);
	private final CountDownLatch riderJoined = new CountDownLatch(1);
	/** Two of them, only on the speedway. */
	private final CountDownLatch extraRidersJoined = new CountDownLatch(2);
	private final AtomicBoolean extraRidersStarted = new AtomicBoolean();
	private final CountDownLatch stopRequested = new CountDownLatch(1);
	private final AtomicBoolean shutDown = new AtomicBoolean();
	private volatile int exitCode;
	private volatile GamesStart extraRidersStart;

	private BoatTestLauncher(String[] args) {
		root = Path.of(args[0]);
		dir = Path.of(args[1]);
		pattern = args[2];
		lag = args[3];
		jitter = args[4];
		ice = args[5];
		autopilot = args[6];
	}

	public static void main(String[] args) throws Exception {
		System.exit(new BoatTestLauncher(args).run());
	}

	private int run() throws Exception {
		if (!PATTERNS.contains(pattern)) {
			say("Unknown pattern '" + pattern + "', use one of " + PATTERNS.stream().sorted().toList());
			return 1;
		}
		if (!ICE.contains(ice)) {
			say("Unknown ice '" + ice + "', use one of " + ICE.stream().sorted().toList());
			return 1;
		}
		if (!autopilot.equals("true") && !autopilot.equals("false")) {
			say("-Pautopilot is true or false");
			return 1;
		}
		if (!isMilliseconds(lag) || !isMilliseconds(jitter)) {
			say("-Plag and -Pjitter are whole milliseconds from 0 to 2000, like -Plag=15 -Pjitter=10");
			return 1;
		}
		if (isAlreadyRunning()) {
			say("A boat test is already running. Stop it with: gradlew stopBoatTest");
			return 1;
		}
		if (!prepareEula()) {
			return 1;
		}
		prepareFiles();

		Runtime.getRuntime().addShutdownHook(new Thread(this::shutDown, "Boat test shutdown"));
		// If the Gradle daemon dies, nothing would be left to cancel this
		ProcessHandle.current().parent().ifPresent(parent -> parent.onExit().thenRun(stopRequested::countDown));
		daemon("Boat test stop watcher", this::watchStopFile);
		recordSession();

		int port = freeTcpPort();
		Map<String, Integer> truthPorts = freeUdpPorts("player", "rider", "rider2", "rider3");

		try {
			say("Starting the server...");
			Child server = start("server", List.of(), List.of("--port", Integer.toString(port), "nogui"));
			if (!awaitUnlessStopped(serverReady, SERVER_TIMEOUT_SECONDS, "The server didn't start")) {
				return exitCode;
			}
			daemon("Boat test terminal", () -> forwardTerminal(server));

			String address = "127.0.0.1:" + port;
			boolean race = pattern.equals("speedway");
			say(race ? "Starting the riders' games..." : "Starting the rider's game...");
			startGame("rider", "Rider1", address, truthPorts);
			extraRidersStart = () -> {
				startGame("rider2", "Rider2", address, truthPorts);
				startGame("rider3", "Rider3", address, truthPorts);
			};
			if (race) {
				startExtraRiders();
			}
			if (!awaitUnlessStopped(riderJoined, CLIENT_TIMEOUT_SECONDS, "The rider didn't join")
					|| race && !awaitUnlessStopped(extraRidersJoined, CLIENT_TIMEOUT_SECONDS, "The other riders didn't join")) {
				return exitCode;
			}

			// Last, so your window has the focus
			say("Starting your game...");
			startGame("player", "You", address, truthPorts);

			say("Running. To stop everything: Ctrl+C here, /boattest stop in game, gradlew stopBoatTest, or close a game window.");
			say("In game, /boattest lists the commands. Logs: " + dir.resolve("logs"));
			stopRequested.await();
		} finally {
			shutDown();
		}
		return exitCode;
	}

	private static boolean isMilliseconds(String text) {
		return text.matches("\\d{1,4}") && Integer.parseInt(text) <= 2000;
	}

	private boolean awaitUnlessStopped(CountDownLatch latch, long seconds, String failure) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
		while (!latch.await(200, TimeUnit.MILLISECONDS)) {
			if (stopRequested.getCount() == 0) {
				return false;
			}
			if (System.nanoTime() > deadline) {
				say(failure + ", see " + dir.resolve("logs"));
				exitCode = 1;
				return false;
			}
		}
		return stopRequested.getCount() != 0;
	}

	private boolean isAlreadyRunning() throws IOException {
		Path session = dir.resolve("session.txt");
		if (!Files.exists(session)) {
			return false;
		}
		for (String line : Files.readAllLines(session)) {
			String[] parts = line.split(" ");
			if (parts.length == 2 && ProcessHandle.of(Long.parseLong(parts[0]))
					.filter(process -> process.isAlive() && startMillis(process) == Long.parseLong(parts[1])).isPresent()) {
				return true;
			}
		}
		return false;
	}

	/** Only you can accept the EULA, so this never writes eula=true. It only copies your acceptance. */
	private boolean prepareEula() throws IOException {
		Path eula = root.resolve("eula.txt");
		Files.createDirectories(root);
		if (!Files.exists(eula)) {
			Files.writeString(eula, """
					# The boat test runs a Minecraft server, which requires the Minecraft EULA: https://aka.ms/MinecraftEULA
					# If you agree to it, change false to true.
					eula=false
					""");
		}
		if (Files.readAllLines(eula).stream().noneMatch(line -> line.trim().equalsIgnoreCase("eula=true"))) {
			say("The test server needs you to accept the Minecraft EULA (only once):");
			say("  1. Read https://aka.ms/MinecraftEULA");
			say("  2. If you agree, set eula=true in " + eula);
			say("  3. Run runBoatTest again");
			return false;
		}
		Path server = Files.createDirectories(dir.resolve("server"));
		Files.copy(eula, server.resolve("eula.txt"), StandardCopyOption.REPLACE_EXISTING);
		return true;
	}

	private void prepareFiles() throws IOException {
		Files.deleteIfExists(dir.resolve("stop.request"));
		Files.createDirectories(dir.resolve("logs"));
		// A new world every time, or the boats of earlier runs would be in the rider's way
		Path world = dir.resolve("server").resolve("world");
		deleteTree(world);
		// Written every time, as it must stay local: offline mode lets anyone join under any name
		Files.writeString(dir.resolve("server").resolve("server.properties"), """
				server-ip=127.0.0.1
				online-mode=false
				white-list=false
				gamemode=creative
				difficulty=peaceful
				spawn-protection=0
				allow-flight=true
				view-distance=16
				simulation-distance=10
				pause-when-empty-seconds=0
				max-players=8
				generate-structures=false
				sync-chunk-writes=false
				level-name=world
				level-type=minecraft:flat
				generator-settings={"biome":"minecraft:the_void","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:blue_ice","height":1}]}
				""");

		String options = """
				pauseOnLostFocus:false
				inactivityFpsLimit:"minimized"
				onboardAccessibility:false
				skipMultiplayerWarning:true
				tutorialStep:none
				renderDistance:16
				""";
		writeIfMissing(dir.resolve("player").resolve("options.txt"), options);
		for (String rider : List.of("rider", "rider2", "rider3")) {
			writeIfMissing(dir.resolve(rider).resolve("options.txt"), options + "soundCategory_master:0.0\n");
			setOptions(dir.resolve(rider).resolve("options.txt"), RIDER_GRAPHICS);
			// Without the rider's own ghosts and numbers
			Path config = dir.resolve(rider).resolve("config").resolve("betterboats.json");
			writeIfMissing(config, """
					{"ownVanillaGhost": false, "ownPredictedGhost": false, "overlay": false}
					""");
			copySoftCollisions(dir.resolve("player").resolve("config").resolve("betterboats.json"), config);
		}
	}

	/** Doesn't follow links. */
	private static void deleteTree(Path directory) throws IOException {
		if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
			return;
		}
		try (Stream<Path> paths = Files.walk(directory)) {
			for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(path);
			}
		}
	}

	private static void writeIfMissing(Path file, String content) throws IOException {
		if (!Files.exists(file)) {
			Files.createDirectories(file.getParent());
			Files.writeString(file, content);
		}
	}

	/** So that the riders collide like you do. On if you have no settings yet, as that's the default. */
	private static void copySoftCollisions(Path yours, Path riders) throws IOException {
		boolean on = !Files.exists(yours) || !SOFT_COLLISIONS_OFF.matcher(Files.readString(yours)).find();
		String without = SOFT_COLLISIONS.matcher(Files.readString(riders)).replaceAll("");
		Files.writeString(riders, without.replaceFirst("\\{", "{\"softCollisions\": " + on + ", "));
	}

	/** Keeps all the others. Never for your game, whose settings are yours. */
	private static void setOptions(Path file, Map<String, String> values) throws IOException {
		Map<String, String> options = new LinkedHashMap<>();
		for (String line : Files.readAllLines(file)) {
			int colon = line.indexOf(':');
			if (colon > 0) {
				options.put(line.substring(0, colon), line.substring(colon + 1));
			}
		}
		options.putAll(values);
		Files.write(file, options.entrySet().stream().map(option -> option.getKey() + ":" + option.getValue()).toList());
	}

	/** Only once. Also later, when the speedway is first used. */
	private void startExtraRiders() throws IOException {
		if (extraRidersStarted.compareAndSet(false, true)) {
			extraRidersStart.start();
		}
	}

	/** Each game tells the others where its boat really is. */
	private void startGame(String role, String name, String address, Map<String, Integer> truthPorts) throws IOException {
		String others = truthPorts.entrySet().stream().filter(entry -> !entry.getKey().equals(role))
				.map(entry -> entry.getValue().toString()).collect(Collectors.joining(","));
		start(role, List.of("-Dboattest.truth.listen=" + truthPorts.get(role), "-Dboattest.truth.send=" + others),
				List.of("--username", name, "--quickPlayMultiplayer", address,
						"--width", role.equals("player") ? "854" : "427", "--height", role.equals("player") ? "480" : "240"));
	}

	private Child start(String role, List<String> extraJvmArgs, List<String> extraArgs) throws IOException {
		List<String> args = new ArrayList<>();
		args.add("-Dboattest.role=" + role);
		args.add("-Dboattest.dir=" + dir);
		args.add("-Dboattest.pattern=" + pattern);
		args.add("-Dboattest.lag=" + lag);
		args.add("-Dboattest.jitter=" + jitter);
		args.add("-Dboattest.ice=" + ice);
		args.add("-Dboattest.autopilot=" + autopilot);
		args.add("-Dboattest.launcher=" + ProcessHandle.current().pid());
		args.add("-Dboattest.launcher.started=" + startMillis(ProcessHandle.current()));
		args.addAll(extraJvmArgs);
		args.addAll(Files.readAllLines(dir.resolve("launch").resolve(role + ".txt"), StandardCharsets.UTF_8));
		args.addAll(extraArgs);

		// An argument file, as the classpath is too long for a Windows command line. Java reads it in the native encoding.
		Path argFile = dir.resolve("launch").resolve(role + ".args");
		Charset nativeCharset = Charset.forName(System.getProperty("sun.jnu.encoding", "UTF-8"));
		Files.write(argFile, args.stream().map(BoatTestLauncher::quote).toList(), nativeCharset);

		String java = ProcessHandle.current().info().command()
				.orElse(Path.of(System.getProperty("java.home"), "bin", "java").toString());
		Path workingDir = Files.createDirectories(dir.resolve(role));
		synchronized (children) {
			if (shutDown.get()) {
				throw new IllegalStateException("The boat test is already stopping");
			}
			Process process = new ProcessBuilder(java, "@" + argFile)
					.directory(workingDir.toFile())
					.redirectErrorStream(true)
					.start();
			Child child = new Child(role, process);
			children.add(child);
			recordSession();
			daemon("Boat test " + role + " output", () -> readOutput(child));
			process.onExit().thenRun(() -> onExit(child));
			return child;
		}
	}

	private static String quote(String arg) {
		return '"' + arg.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
	}

	private void readOutput(Child child) {
		try (BufferedReader output = new BufferedReader(new InputStreamReader(child.process().getInputStream()));
				PrintWriter log = new PrintWriter(Files.newBufferedWriter(dir.resolve("logs").resolve(child.role() + ".log")), true)) {
			String line;
			while ((line = output.readLine()) != null) {
				log.println(line);
				int marker = line.indexOf(MARKER);
				if (marker < 0) {
					continue;
				}
				String message = line.substring(marker + MARKER.length());
				if (child.role().equals("server") && message.equals("Server ready")) {
					serverReady.countDown();
				} else if (child.role().equals("server") && message.equals("Rider1 joined")) {
					riderJoined.countDown();
				} else if (child.role().equals("server") && (message.equals("Rider2 joined") || message.equals("Rider3 joined"))) {
					extraRidersJoined.countDown();
				} else if (child.role().equals("server") && message.equals(RIDERS_NEEDED)) {
					startExtraRiders();
					message = "Starting the other riders' games...";
				}
				boolean failed = message.startsWith(FAILURE);
				if (failed && (shutDown.get() || Files.exists(dir.resolve("stop.request")))) {
					continue; // The server only stopped before this game did
				}
				say(message);
				if (failed) {
					exitCode = 1;
					stopRequested.countDown();
				}
			}
		} catch (IOException e) {
			if (!shutDown.get()) {
				say("Lost the output of the " + child.role() + ": " + e);
			}
		}
	}

	private void onExit(Child child) {
		if (!shutDown.get() && stopRequested.getCount() != 0 && !Files.exists(dir.resolve("stop.request"))) {
			int code = child.process().exitValue();
			if (code != 0) {
				exitCode = 1;
				say("The " + child.role() + " exited with code " + code + ", see " + dir.resolve("logs").resolve(child.role() + ".log"));
			} else {
				say("The " + child.role() + " was closed, stopping everything.");
			}
		}
		stopRequested.countDown();
	}

	private void watchStopFile() {
		Path stop = dir.resolve("stop.request");
		try {
			while (!Files.exists(stop)) {
				Thread.sleep(250);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		stopRequested.countDown();
	}

	/** Lines typed into the terminal are server commands. */
	private void forwardTerminal(Child server) {
		try {
			// Not closed: neither is ours to close
			BufferedReader terminal = new BufferedReader(new InputStreamReader(System.in));
			OutputStream console = server.process().getOutputStream();
			String line;
			while ((line = terminal.readLine()) != null) {
				if (line.trim().equals("stop")) {
					stopRequested.countDown(); // The server's own stop would look like lost connections
					return;
				}
				console.write((line + "\n").getBytes());
				console.flush();
			}
		} catch (IOException e) {
			// The server is gone, which ends the test anyway
		}
	}

	private void recordSession() {
		List<String> lines = new ArrayList<>();
		lines.add(sessionLine(ProcessHandle.current()));
		synchronized (children) {
			children.forEach(child -> lines.add(sessionLine(child.process().toHandle())));
		}
		try {
			Files.write(dir.resolve("session.txt"), lines);
		} catch (IOException e) {
			say("Could not record the session, stopBoatTest won't find it: " + e);
		}
	}

	private static String sessionLine(ProcessHandle process) {
		return process.pid() + " " + startMillis(process);
	}

	private static long startMillis(ProcessHandle process) {
		return process.info().startInstant().map(java.time.Instant::toEpochMilli).orElse(-1L);
	}

	private void shutDown() {
		if (!shutDown.compareAndSet(false, true)) {
			return;
		}
		List<Child> toStop;
		synchronized (children) {
			toStop = List.copyOf(children);
		}
		try {
			Files.writeString(dir.resolve("stop.request"), "launcher");
		} catch (IOException e) {
			toStop.forEach(child -> child.process().destroy());
		}
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(STOP_TIMEOUT_SECONDS);
		for (Child child : toStop) {
			try {
				if (!child.process().waitFor(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)) {
					child.process().descendants().forEach(ProcessHandle::destroyForcibly);
					child.process().destroyForcibly().waitFor(5, TimeUnit.SECONDS);
				}
			} catch (InterruptedException e) {
				child.process().destroyForcibly();
			}
		}
		if (toStop.stream().noneMatch(child -> child.process().isAlive())) {
			try {
				Files.deleteIfExists(dir.resolve("session.txt"));
			} catch (IOException e) {
				// A stale session is recognized by the start times
			}
			say("All processes stopped.");
		}
	}

	private static int freeTcpPort() throws IOException {
		try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
			return socket.getLocalPort();
		}
	}

	/** One for each role, all open at once so they differ. */
	private static Map<String, Integer> freeUdpPorts(String... roles) throws IOException {
		Map<String, Integer> ports = new LinkedHashMap<>();
		List<DatagramSocket> sockets = new ArrayList<>();
		try {
			for (String role : roles) {
				DatagramSocket socket = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
				sockets.add(socket);
				ports.put(role, socket.getLocalPort());
			}
		} finally {
			sockets.forEach(DatagramSocket::close);
		}
		return ports;
	}

	private static void daemon(String name, Runnable task) {
		Thread thread = new Thread(task, name);
		thread.setDaemon(true);
		thread.start();
	}

	private static void say(String message) {
		System.out.println(MARKER + message);
		System.out.flush();
	}

	private interface GamesStart {
		void start() throws IOException;
	}

	private record Child(String role, Process process) {
	}
}
