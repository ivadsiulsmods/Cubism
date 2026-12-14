<p align="center"><img src="common/src/main/resources/assets/cubism/icon.png" width="160" alt="Cubism logo"></p>

<h1 align="center">Cubism<br>
<a href="https://www.curseforge.com/minecraft/mc-mods/cubism"><img src="https://img.shields.io/badge/CurseForge-Cubism-F16436?logo=curseforge&logoColor=white&style=flat" alt="Cubism on CurseForge"></a>
<a href="https://discord.gg/mu4cBXxt4f"><img src="https://img.shields.io/badge/Discord-Join-5865F2?logo=discord&logoColor=white&style=flat" alt="Cubism Discord server"></a>
</h1>

Cubism is a Minecraft mod that makes the overworld a finite cube planet in space.

Each of the six faces is a full Minecraft world. When you walk over an edge, gravity turns and you stand on the next face. Above the build height, you can float into space and see the whole planet. Overworld and Nether supported, End not yet supported.

Check out our [wiki](https://github.com/CoolpickB/Cubism/wiki)!

## Requirements

- Minecraft 1.21.1
- NeoForge 21.1.247 or later
- Java 21

To play, select the **Cubism** world type when you create a world. The mod must be on the server and on each client.

## Mod support

This version includes compatibility for Sodium 0.8, Iris 1.8.14, Create 6.0.10, Create Aeronautics 1.3.3 with Sable 2.0.6, Create: Aeroworks 1.5.0, Create Cosmonautics 26.12.310, Chunky, Simple Voice Chat, Entity Culling, Sound Physics Remastered, Xaero's Minimap, Xaero's World Map, and Lithostitched. Cubism does not work with Embeddium or Sodium before 0.8, and NeoForge refuses to start with them. Oculus has no version for Minecraft 1.21.1. Use Iris for shader packs.

To use Sodium together with Create Aeronautics, use Sodium 0.8.13. Sodium 0.8.14 and later do not start with the Veil in Sable 2.0.6.

For a new Cubism world on Minecraft 1.21.1, install Lithostitched 1.8.1 with Lithosphere 1.9 for terrain, Terralith 2.6.2 for biomes and terrain, or both. With both installed, Lithosphere shapes the terrain and Terralith supplies the biomes and surface blocks. The cube keeps its build limit of Y 319. Tall peaks taper off below that limit. World generation takes longer with Lithosphere, especially with whole-cube pregeneration.

With Create Cosmonautics, the overworld planet in deep space has the size of the cube, paints all six faces from the cube's terrain, and scales its cloud layers to the planet's size. A ship climbs into Cubism's local space first and crosses into Cosmonautics deep space once it reaches orbital altitude (`clamp(radius * 8, 960, 2400)` blocks above the surface). Flying back below that altitude returns the ship into Cubism's local space along the same direction so you descend smoothly toward whichever face is under you. The deep-space sky and shaders keep rendering even if you fly outside the instance border. The Moon gets smaller by the same amount and orbits closer. You go to its dimension at Y 1400 and come down there at Y 400. On the cube, Cosmonautics draws its 3D sun, moon and planets aligned to the face you stand on in place of Cubism's flat sun and moon. A player who flies up without a ship stays in Cubism's local space.

In this version, every face uses the light of the face you stand on.

If you find a problem with another mod, open an issue. See [CONTRIBUTING.md](CONTRIBUTING.md).

## Client options

The client options are in `config/cubism-client.properties`. The game writes this file at the first start.

| Key | Default | Effect |
|---|---|---|
| `debugCommands` | `false` | Adds the `/cubelight` command. For debugging. |
| `edgeCameraTilt` | `true` | The camera turns with gravity over an edge. When false, the camera turns only over the last 2 blocks before the seam. You can also set this in the Accessibility options. |
| `showStorageLine` | `false` | F3 shows the storage position and the chunks that are missing near you. For debugging. |
| `traceLoads` | `false` | Each world load writes a timeline to `logs/cubism-load-<time>.log`. For debugging. |
| `traceLook` | `false` | The look and the face of the player go to `logs/cubism-look.log`. For debugging. |

To write the load timeline on a dedicated server, start the server with `-Dcubism.loadTrace=true`.

## Build

1. Install Java 21.
2. Clone this repository.
3. Run `./gradlew build`.

The jar is in `neoforge/build/libs`.

To copy each build into the mods folder of a test instance, add this line to `~/.gradle/gradle.properties`.

```properties
cubism.deployDir.neoforge=/path/to/neoforge/instance/mods
```

## License

MIT. See [LICENSE](LICENSE).

## AI

This mod was heavily assisted by AI code. I extensively test every new feature by hand, and always respond to issues and feedback myself. All of the assets, currently just a few textures, were and will in the future always be human-made.
