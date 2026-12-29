<img alt="B..." width=156 src="src/main/resources/assets/betterboats/icon.png" /> 

# Better Boats

A Fabric mod that aims to improve multiplayer synchronization of boats ridden by players,
for a better ice boat racing experience.

Requires [Fabric API](https://modrinth.com/mod/fabric-api). Only needed on your client, works on any server.

## Other players' boats

Vanilla shows other players' boats where they were a moment ago: 100 to 300 ms late, which at racing speed is several
blocks. Better Boats predicts where they are right now on their driver's screen, with boat physics, from the packets
the server sends, and puts their boats there, with their hitboxes. So you see them and bump into them where they are,
which is also close to where the server checks collisions.

When packets of a boat are late, it goes on along its predicted path for up to a second, and then stops there until
packets come again.

## Soft collisions

In vanilla, other boats are like walls: hit one from behind, and you lose almost all of your speed, even if it's nearly as
fast as you. With `softCollisions`, the part of your speed that goes towards the other boat is lowered to 90% of that
boat's speed instead, starting shortly before you touch. The rest of your speed stays, so you only stop when you hit a boat
that doesn't move away from you.

This is on by default and only works in predicted mode. It changes how your own boat drives, and other boats are predicted
as if their drivers had it too, so it works best and is fairest when everyone has the mod. Turn it off where a server doesn't allow that.

## Debug mode and ghosts

In debug mode, other players' boats are where vanilla shows them, and ghosts show the difference. With the ghosts off,
it is exactly like vanilla. A key to switch modes can be bound in Options > Controls > Key Binds.

- **Blue ghost on another player's boat:** where they probably are right now, as predicted mode shows it. Debug mode
  only.
- **Red ghost on another player's boat:** where vanilla shows it. Off by default, to compare in predicted mode.
- **Red ghost behind your boat:** where vanilla shows you to a player with your ping.
- **Blue ghost on your boat:** where this mod shows you to a player with your ping.

While you drive, an overlay on the right shows your speed, your ping, and how far off both of your ghosts are (average
of the last 3 seconds), in both modes. It moves to the bottom right while debug information (F3) is shown.
This works because the server sends you your own boat's packets too, so you can test alone.

## Settings

With [Mod Menu](https://modrinth.com/mod/modmenu) installed, select Better Boats in the mod list and press its settings
button. Mod Menu is optional: the settings are also in `config/betterboats.json`, and changes apply as soon as you save
the file.

Keys to switch the mode and to toggle the ghosts and the overlay can be bound in Options > Controls > Key Binds
(unbound by default).

| Option                 | Default       | Meaning                                                        |
|------------------------|---------------|----------------------------------------------------------------|
| `mode`                 | `"predicted"` | `"predicted"`: other boats where they are, `"debug"`: vanilla    |
| `softCollisions`       | `true`        | Keep more speed when hitting other players' boats              |
| `showGhosts`           | `true`        | Master switch for all ghosts                                   |
| `ownVanillaGhost`      | `true`        | Red ghost of your boat                                         |
| `ownPredictedGhost`    | `true`        | Blue ghost of your boat                                        |
| `otherPredictedGhosts` | `true`        | Blue ghosts of other players' boats, in debug mode             |
| `otherVanillaGhosts`   | `false`       | Red ghosts of other players' boats                             |
| `overlay`              | `true`        | Measurements while driving (hidden with F1)                    |
| `speedUnit`            | `"m/s"`       | Speed in the overlay, `"m/s"` or `"km/h"` (a block is a meter) |
| `delayOffsetMs`        | `0`           | Added to the estimated delay, higher puts predictions ahead    |
| `ghostHeightOffset`    | `0`           | Blocks to raise ghosts by, from -5 to 5, not measured          |
| `ghostOpacity`         | `0.5`         | From 0.05 to 1                                                 |

The delay of other players comes from the tab list ping, which vanilla only updates slowly. Better Boats undoes most
of that smoothing, and measures your own ping with the same ping requests as vanilla's debug ping chart, once a second
while there are boats around. Driving a boat yourself for a moment measures your part of the delay exactly.

## Planned features

- No rubber-banding of fast boats during short lag spikes (server)
- More frequent position updates for boats (server)

Only boats driven by a player are and will be affected. Empty boats, boats with only mobs in them and boats
riding in other vehicles will keep vanilla behavior, so contraptions that use them are not affected.

## Building

Java 25 is required.

```sh
./gradlew build
```

The jar is created in `build/libs`. To build for another Minecraft version, change `minecraft_version`
and `fabric_api_version` in `gradle.properties`, or pass them on the command line:

```sh
./gradlew build "-Pminecraft_version=26.4.1" "-Pfabric_api_version=0.170.1+26.4.1"
```

## Testing

`./gradlew runBoatTest` starts a local server, your game and riders that drive by themselves, with simulated lag and live
measurements. Ctrl+C stops all of them. See **[TESTING.md](src/boatTest/resources/TESTING.md)** for the patterns, lag settings and instructions.

## Credits

Inspired by [Mended Boats](https://github.com/2No2Name/MendedBoats) by 2No2Name.

## License

[MIT](LICENSE)
