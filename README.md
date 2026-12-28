# Better Boats

A Fabric mod that aims to improve multiplayer synchronization of boats ridden by players,
for a better ice boat racing experience.

> **Early development:** boat movement isn't changed yet. The mod currently draws ghosts to show and measure
> how boats are synchronized.

## Ghosts

Requires [Fabric API](https://modrinth.com/mod/fabric-api). Only needed on your client, works on any server.

- **Blue ghost on another player's boat:** where they probably are right now, predicted with boat physics.
- **Red ghost behind your boat:** where vanilla shows you to a player with your ping.
- **Blue ghost on your boat:** where this mod would show you to a player with your ping.

While you drive, an overlay on the right shows your speed, your ping, and how far off both of your ghosts are (average
of the last 3 seconds).

When packets of a boat are late, its blue ghost goes on along its predicted path for up to a second, and then stops
there until packets come again.
It moves to the bottom right while debug information (F3) is shown.
This works because the server sends you your own boat's packets too, so you can test alone.

## Settings

With [Mod Menu](https://modrinth.com/mod/modmenu) installed, select Better Boats in the mod list and press its settings
button. Mod Menu is optional: the settings are also in `config/betterboats.json`, and changes apply as soon as you save
the file.

Keys to toggle the ghosts and the overlay can be bound in Options > Controls > Key Binds (unbound by default).

| Option                 | Default | Meaning                                                      |
|------------------------|---------|--------------------------------------------------------------|
| `showGhosts`           | `true`  | Master switch for all ghosts                                 |
| `ownVanillaGhost`      | `true`  | Red ghost of your boat                                       |
| `ownPredictedGhost`    | `true`  | Blue ghost of your boat                                      |
| `otherPredictedGhosts` | `true`  | Blue ghosts of other players' boats                          |
| `overlay`              | `true`  | Measurements while driving (hidden with F1)                  |
| `speedUnit`            | `"m/s"` | Speed in the overlay, `"m/s"` or `"km/h"` (a block is a meter) |
| `delayOffsetMs`        | `0`     | Added to the estimated delay, higher puts blue ghosts ahead  |
| `ghostHeightOffset`    | `0`     | Blocks to raise ghosts by, from -5 to 5, doesn't affect measurements |
| `ghostOpacity`         | `0.5`   | From 0.05 to 1                                               |

The delay of other players comes from the tab list ping, which vanilla only updates slowly. Better Boats undoes most
of that smoothing, and measures your own ping with the same ping requests as vanilla's debug ping chart, once a second
while there are boats around. Driving a boat yourself for a moment measures your part of the delay exactly.

## Planned features

- Show other players' boats at their predicted position (client)
- No rubber-banding of fast boats during short lag spikes (server)
- More frequent position updates for boats (server)

Only boats driven by a player will be affected. Empty boats, boats with only mobs in them and boats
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

`./gradlew runBoatTest` starts a local server, your game and a rider that drives by itself, with simulated lag and live
measurements. Ctrl+C stops all of them. See **[TESTING.md](TESTING.md)** for the patterns, lag settings and instructions.

## Credits

Inspired by [Mended Boats](https://github.com/2No2Name/MendedBoats) by 2No2Name.

## License

[MIT](LICENSE)
