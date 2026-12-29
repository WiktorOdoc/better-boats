# Testing boat sync alone

```sh
./gradlew runBoatTest
```

This starts a local server, your game (window **YOU**) and a bot (window **RIDER**) that rides a pattern by itself.
Use `.\gradlew` on Windows. The first run asks you to accept the [Minecraft EULA](https://aka.ms/MinecraftEULA) in
`run/boatTest/eula.txt`.

**To stop everything:** Ctrl+C or `stop` in the terminal, `/boattest stop` in game, `./gradlew stopBoatTest`,
or close either game window.

Keep the YOU window focused while driving. The box at the bottom left shows how far the other boat on that screen is
from where it really is, in vanilla and as predicted by Better Boats (the blue ghost).

## Commands

| Command                                             | Effect                                                  |
|-----------------------------------------------------|---------------------------------------------------------|
| `/boattest oval [speed]`                            | Straight to 50 blocks/s, U-turn, and back               |
| `/boattest figure8 [speed]`                         | Figure 8 at 30 blocks/s                                 |
| `/boattest straight [speed]`                        | Straight on, at up to 72 blocks/s                       |
| `/boattest crash [speed]`                           | The oval, with empty boats in the rider's lane          |
| `/boattest wall [speed]`                            | Scrapes along a wall, turned into it at changing angles |
| `/boattest speedway [speed]`                        | Laps of the race track, anticlockwise (default)         |
| `/boattest tunnel`                                  | The map's 1 block ice line with gaps, scraping its walls |
| `/boattest pace`                                    | Rides beside you (gets a little extra acceleration)     |
| `/boattest ram`                                     | Rams you, works best standing or slow                   |
| `/boattest idle`                                    | Stands still                                            |
| `/boattest reset`                                   | Both back to the start                                  |
| `/boattest ice <blue\|packed>`                      | Track made of blue ice, or packed ice (slower, tighter) |
| `/boattest autopilot <on\|off>`                     | Your game drives the pattern too, in its own lane       |
| `/boattest lag <you\|rider\|both> <ms> [jitter]`    | One-way lag (default 15 ms + up to 10 ms jitter)        |
| `/boattest stall <you\|rider\|both> <ms> [every]`   | Freezes uploads periodically                            |
| `/boattest view <you\|rider>`                       | Optional: point the rider window's camera at you        |
| `/boattest status`                                  | Current pattern and lag                                 |

Start options: `./gradlew runBoatTest -Ppattern=figure8 -Plag=50 -Pjitter=30 -Pice=packed -Pautopilot=true`

Lag and jitter are added in both directions, so the ping is twice as high: the default is 30 to 50 ms ping, and
`-Plag=50 -Pjitter=30` is 100 to 160 ms.

For another Minecraft version, add the same properties as for building, for example
`./gradlew runBoatTest "-Pminecraft_version=26.4.1" "-Pfabric_api_version=0.170.1+26.4.1"`. Each version has its own
files in `run/boatTest/<version>/`.

Speeds the ice can't reach are lowered, for example the oval turns at 37 blocks/s on packed ice, and the figure 8 goes
at most 27. With the autopilot on, the rider also measures how it sees you, so the terminal shows both directions. The
autopilot only drives patterns that begin at the start.

Every 5 seconds, each game reports in the terminal how far the other boat was off on its screen: in vanilla and
predicted, how much the prediction was ahead, how much it jumped, how many degrees the boat was turned wrong
(vanilla / predicted), and the frame rate. "Predicted" is the other boat itself in predicted mode, and its blue ghost in debug
mode (set `mode` in `run/boatTest/<version>/<player or rider>/config/betterboats.json`).

The speedway patterns build a race track the first time they are used, from
`src/boatTest/resources/boattest/speedway.litematic`, and beside it a 1 block line of blue ice with a gap and a wall on
each side, like in nether tunnels. The speedway's rider starts on the grid behind the start line and follows the racing
line in `src/boatTest/resources/boattest/speedway_line.txt`: outside on the straights, and in each U-turn in one arc to
the apex at the inner edge of the blue ice and back out. It goes full throttle up to the speed each bend allows and
coasts before them, and finds back to the line after being pushed. A lap takes about 18 seconds. With the autopilot,
you drive a line 3 blocks further inside. The flat test track is at X 1000, away from the speedway.

Hitting boats often makes the server log "moved wrongly!": vanilla's server checks each move against its own copy of
the world, where the other boat isn't exactly where the driver saw it, and sends the driver back.

Files are in `run/boatTest/<version>/` (logs, options, mods folders). The world is new on every run.
The server runs in offline mode and only accepts connections from your own PC.
