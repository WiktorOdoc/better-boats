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
| `/boattest oval [speed]`                            | Straight to 60 blocks/s, U-turn, and back (default)     |
| `/boattest figure8 [speed]`                         | Figure 8 at 30 blocks/s                                 |
| `/boattest straight [speed]`                        | Straight on, at up to 72 blocks/s                       |
| `/boattest pace`                                    | Rides beside you (gets a little extra acceleration)     |
| `/boattest ram`                                     | Rams you, works best standing or slow                   |
| `/boattest idle`                                    | Stands still                                            |
| `/boattest reset`                                   | Both back to the start                                  |
| `/boattest lag <you\|rider\|both> <ms> [jitter]`    | One-way lag (default 50 ms + up to 30 ms jitter)        |
| `/boattest stall <you\|rider\|both> <ms> [every]`   | Freezes uploads periodically                            |
| `/boattest view <you\|rider>`                       | Optional: point the rider window's camera at you        |
| `/boattest status`                                  | Current pattern and lag                                 |

Start options: `./gradlew runBoatTest -Ppattern=figure8 -Plag=20 -Pjitter=5`

Files are in `run/boatTest/<version>/` (logs, options, mods folders). The world is new on every run.
The server runs in offline mode and only accepts connections from your own PC.
