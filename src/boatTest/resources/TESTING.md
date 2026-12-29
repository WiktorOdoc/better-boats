# Testing boat sync alone

```sh
./gradlew runBoatTest
```

This starts a local server, your game (window **YOU**) and three bots (windows **RIDER 1** to **RIDER 3**) that race you on
the speedway by themselves. All other patterns only have the first rider.
Use `.\gradlew` on Windows. The first run asks you to accept the [Minecraft EULA](https://aka.ms/MinecraftEULA) in
`run/boatTest/eula.txt`.

**To stop everything:** Ctrl+C or `stop` in the terminal, `/boattest stop` in game, `./gradlew stopBoatTest`,
or close either game window.

Keep the YOU window focused while driving. The box at the bottom left shows how far the other boats on that screen
are from where they really are, in vanilla and as predicted by Better Boats (the blue ghost), and on the speedway
everyone's last and best lap time and top speed.

## Commands

| Command                                             | Effect                                                  |
|-----------------------------------------------------|---------------------------------------------------------|
| `/boattest oval [speed]`                            | Straight to 50 blocks/s, U-turn, and back               |
| `/boattest figure8 [speed]`                         | Figure 8 at 30 blocks/s                                 |
| `/boattest straight [speed]`                        | Straight on, at up to 72 blocks/s                       |
| `/boattest crash [speed]`                           | The oval, with empty boats in the rider's lane          |
| `/boattest wall [speed]`                            | Scrapes along a wall, turned into it at changing angles |
| `/boattest speedway [speed]`                        | Race of four on the track, anticlockwise (default)      |
| `/boattest tunnel`                                  | The map's 1 block ice line with gaps, scraping its walls |
| `/boattest pace`                                    | Rides beside you (gets a little extra acceleration)     |
| `/boattest ram`                                     | Rams you, works best standing or slow                   |
| `/boattest idle`                                    | Stands still                                            |
| `/boattest reset`                                   | Both back to the start                                  |
| `/boattest ice <blue\|packed>`                      | Track made of blue ice, or packed ice (slower, tighter) |
| `/boattest dirt <on\|off>`                          | Maps of dirt on the speedway's ice, or pressure plates  |
| `/boattest autopilot <on\|off>`                     | Your game drives the pattern too, in its own lane       |
| `/boattest lag <you\|rider1\|rider2\|rider3\|all> <ms> [jitter]` | One-way lag (default 15 ms + up to 10 ms jitter)        |
| `/boattest stall <you\|rider1\|rider2\|rider3\|all> <ms> [every]` | Freezes uploads periodically                            |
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
mode (set `mode` in `run/boatTest/<version>/<player, rider, rider2 or rider3>/config/betterboats.json`).

The speedway patterns build a race track the first time they are used, from
`src/boatTest/resources/boattest/speedway.litematic`, and beside it a 1 block line of blue ice with a gap and a wall on
each side, like in nether tunnels. The flat test track is at X 1000, away from the speedway.

## Speedway

| Gate       | Driver  | Boat        | Line                                                                     |
|------------|---------|-------------|--------------------------------------------------------------------------|
| 1, inside  | You     | Acacia      | Yours. The autopilot's is in `boattest/speedway_line.txt`                |
| 2          | Rider 1 | Dark oak    | Inside, close to the infield all the way around                          |
| 3          | Rider 2 | Pale oak    | Between the others: dives in beside rider 1, and runs wide to rider 3    |
| 4, outside | Rider 3 | Bamboo raft | Outside, along the fence on the straights and wide out of the bends      |

The track's own start sequence begins while the boats are set up. The lamps above the start line come on after 3.7 seconds
and go off after 6.9, which is the start. Each rider reacts 120 to 200 ms after the lamps go off on their screen. When you
restart during a sequence, the next one waits until it's over. While the lamps are on, the pressure plates of the start
line raise a barrier of ice, so you can't start too early.

The ice looks like dirt, lighter on packed ice and darker on blue ice: there's a map in an invisible item frame on each
block. Those are about 10000 entities. If they are too much for your PC, `/boattest dirt off` shows pressure plates
instead, oak on packed ice and spruce on blue ice. They are only shown up to 160 blocks away. Switching during a race makes
the server stop for a moment.

Around the ice are two rows of glowstone with dark oak pressure plates. They slow boats down before the banking, as hitting
it was the fastest way around a bend. Above and beside the pistons of the start line is nothing, as pressure plates there
would raise the barrier under passing boats.

The riders hold forward all the time and follow a smooth curve through 12 to 16 waypoints per lap (in `RaceRoute`). It only
guides them, so they keep their speed instead of correcting every bit. They take about 17 seconds per lap. Their lines
don't touch, but they don't avoid you, and find back to their line after being pushed.

Lap times are from start line to start line, counted in the driver's own ticks, so lag doesn't change them. The first lap
starts when you first cross the line. The best lap and top speed are kept until the server stops.

Riders 2 and 3 are games of their own, which are only started when the speedway is first used: with another start pattern,
the first `/boattest speedway` waits for them. After that they stay, and watch the other patterns as spectators. Starting
later, their windows take the focus, so click on yours again.

All riders' games have a small window, half of your game's memory, and low graphics settings, which are set again on every
start. Your game's settings in `run/boatTest/<version>/player` are never changed.

Hitting boats often makes the server log "moved wrongly!": vanilla's server checks each move against its own copy of
the world, where the other boat isn't exactly where the driver saw it, and sends the driver back.

Files are in `run/boatTest/<version>/` (logs, options, mods folders). The world is new on every run.
The server runs in offline mode and only accepts connections from your own PC.
