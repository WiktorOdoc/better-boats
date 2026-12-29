# Testing boat sync alone

```sh
./gradlew runBoatTest
```

This starts a local server, your game (window **YOU**) and two bots (windows **RIDER 1** and **RIDER 2**) that race you on
the speedway by themselves. All other patterns only have the first rider.
Use `.\gradlew` on Windows. The first run asks you to accept the [Minecraft EULA](https://aka.ms/MinecraftEULA) in
`run/boatTest/eula.txt`.

**To stop everything:** Ctrl+C or `stop` in the terminal, `/boattest stop` in game, `./gradlew stopBoatTest`,
or close either game window.

Keep the YOU window focused while driving. The box at the bottom left shows how far the other boats on that screen
are from where they really are, in vanilla and as predicted by Better Boats (the blue ghost), and on the speedway
everyone's last and best lap time.

## Commands

| Command                                             | Effect                                                  |
|-----------------------------------------------------|---------------------------------------------------------|
| `/boattest oval [speed]`                            | Straight to 50 blocks/s, U-turn, and back               |
| `/boattest figure8 [speed]`                         | Figure 8 at 30 blocks/s                                 |
| `/boattest straight [speed]`                        | Straight on, at up to 72 blocks/s                       |
| `/boattest crash [speed]`                           | The oval, with empty boats in the rider's lane          |
| `/boattest wall [speed]`                            | Scrapes along a wall, turned into it at changing angles |
| `/boattest speedway [speed]`                        | Race of three on the track, anticlockwise (default)     |
| `/boattest tunnel`                                  | The map's 1 block ice line with gaps, scraping its walls |
| `/boattest pace`                                    | Rides beside you (gets a little extra acceleration)     |
| `/boattest ram`                                     | Rams you, works best standing or slow                   |
| `/boattest idle`                                    | Stands still                                            |
| `/boattest reset`                                   | Both back to the start                                  |
| `/boattest ice <blue\|packed>`                      | Track made of blue ice, or packed ice (slower, tighter) |
| `/boattest autopilot <on\|off>`                     | Your game drives the pattern too, in its own lane       |
| `/boattest lag <you\|rider1\|rider2\|all> <ms> [jitter]` | One-way lag (default 15 ms + up to 10 ms jitter)        |
| `/boattest stall <you\|rider1\|rider2\|all> <ms> [every]` | Freezes uploads periodically                            |
| `/boattest view <you\|rider>`                       | Optional: point the riders' cameras at you              |
| `/boattest status`                                  | Current pattern and lag                                 |

Start options: `./gradlew runBoatTest -Ppattern=figure8 -Plag=50 -Pjitter=30 -Pice=packed -Pautopilot=true`

Lag and jitter are added in both directions, so the ping is twice as high: the default is 30 to 50 ms ping, and
`-Plag=50 -Pjitter=30` is 100 to 160 ms.

For another Minecraft version, add the same properties as for building, for example
`./gradlew runBoatTest "-Pminecraft_version=26.4.1" "-Pfabric_api_version=0.170.1+26.4.1"`. Each version has its own
files in `run/boatTest/<version>/`.

Speeds the ice can't reach are lowered, for example the oval turns at 37 blocks/s on packed ice, and the figure 8 goes
at most 27. With the autopilot on, the riders also measure how they see you, so the terminal shows both directions. The
autopilot only drives patterns that begin at the start.

Every 5 seconds, each game reports in the terminal how far the other boats were off on its screen: in vanilla and
predicted, how much the prediction was ahead, how much it jumped, how many degrees the boat was turned wrong
(vanilla / predicted), and the frame rate. "Predicted" is the other boat itself in predicted mode, and its blue ghost in debug
mode (set `mode` in `run/boatTest/<version>/<player, rider or rider2>/config/betterboats.json`).

The speedway patterns build a race track the first time they are used, from
`src/boatTest/resources/boattest/speedway.litematic`, and beside it a 1 block line of blue ice with a gap and a wall on
each side, like in nether tunnels. The flat test track is at X 1000, away from the speedway.

## Speedway

| Driver  | Boat        | Gate    | Line                                                              |
|---------|-------------|---------|-------------------------------------------------------------------|
| Rider 1 | Acacia      | Inside  | Inside, close to the infield all the way around                   |
| You     | Pale oak    | Middle  | Yours. The autopilot's is in `boattest/speedway_line.txt`         |
| Rider 2 | Bamboo raft | Outside | Outside on the straights, turning in early and running wide again |

The riders hold forward all the time and follow a smooth curve through 12 waypoints per lap (in `RaceRoute`). It only
guides them, so they keep their speed instead of correcting every bit. Both take just under 17 seconds per lap. They don't
avoid other boats, but find back to their line after being pushed.

Lap times are from start line to start line, counted in the driver's own ticks, so lag doesn't change them. The first lap
starts when you first cross the line. The best lap is kept until the server stops.

The second rider is a third game, so it takes about as much of your PC as the first. It is only started when the speedway
is first used: with another start pattern, the first `/boattest speedway` waits for it. After that it stays, and watches
the other patterns as a spectator. Starting later, its window takes the focus, so click on yours again.

Hitting boats often makes the server log "moved wrongly!": vanilla's server checks each move against its own copy of
the world, where the other boat isn't exactly where the driver saw it, and sends the driver back.

Files are in `run/boatTest/<version>/` (logs, options, mods folders). The world is new on every run.
The server runs in offline mode and only accepts connections from your own PC.
