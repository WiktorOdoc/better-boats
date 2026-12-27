# Better Boats

A Fabric mod that aims to improve multiplayer synchronization of boats ridden by players,
for a better ice boat racing experience.

> **Early development:** the project is set up, but none of the features below are implemented yet.

## Planned features

- No rubber-banding of fast boats during short lag spikes (server)
- More frequent position updates for boats (server)
- Less delay when watching other players' boats (client and server)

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

## Credits

Inspired by [Mended Boats](https://github.com/2No2Name/MendedBoats) by 2No2Name.

## License

[MIT](LICENSE)
