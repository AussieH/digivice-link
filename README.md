# Digivice Link

Digivice Link scans a real Digimon virtual pet through a **D-Com** or **A-Com** and brings its Digimon into Minecraft as your partner in the [Digimobs](https://modrinth.com/mod/digimobs) mod. Scan the V-Pet again later, and the same partner changes to match it.

> **Early days.** Everything here has been tested with an *emulated* D-Com and V-Pet, including in a real game. It has **not** been tested with real hardware yet, so expect surprises.

## What works

| V-Pet | What a scan reads |
|---|---|
| Digital Monster Ver.20th (DM20) | Digimon, attribute, power, tamer name |
| Original V-Pet (1997 style) | Digimon, effort hearts |
| Pendulum Ver.20th | Digimon, attribute, power, version |
| Pendulum Z | Digimon, attribute, power, version |

Most of these V-Pets' Digimon exist in Digimobs: 122 of the DM20's 134 that can battle, 201 of the Pendulum Ver.20th's 224, and 163 of the 194 in the Pendulum Z's two lists. For the others, the mod tells you and changes nothing.

The Pendulum formats come from other projects' notes and published codes. If a Pendulum sends something that doesn't fit, the scan is refused rather than guessed.

Not supported: the original Pendulum (it doesn't say which Digimon it has), the Pendulum Color (it needs newer D-Com firmware), the 1999 Digivice, D-3 and D-Ark (no published data format), and the Digital Monster Color (it needs newer D-Com firmware).

## Before you connect a V-Pet

Some D-Coms put out **too much voltage and can damage a V-Pet**. Always run the voltage check first, with **no V-Pet attached**. The mod won't scan a real V-Pet until its port has passed.

A scan is a real battle from the V-Pet's point of view, so the V-Pet may count a win or a loss. A Pendulum Ver.20th may count two, because the first try finds out its version.

## The Minecraft mod

You need Minecraft 1.20.1, Forge 47 and Digimobs 2.5 or newer. Digivice Link goes in the `mods` folder on **both** the client and the server.

| Command | What it does |
|---|---|
| `/digivicescan check <port>` | Voltage check, with no V-Pet attached |
| `/digivicescan vpet <port> dm20` | Scans a V-Pet (`dm20`, `original`, `pen20` or `penz`) |
| `/digivicescan emulate dm20 Greymon 90` | Scans a pretend V-Pet, here with power 90 |
| `/digivicelink link` | Ties your last scanned V-Pet to your nearest Digimon |
| `/digivicelink forget` | Unlinks that V-Pet; you keep the Digimon |

- The first scan creates a partner. Later scans change that partner's species and keep its nickname, bond and items. Its Digimobs evolution tree is replaced by the new species' tree.
- The V-Pet's power (or effort hearts) sets the partner's level, within the levels Digimobs uses for that stage. A scan never lowers a level.
- A V-Pet is recognized by its type and tamer name, so two DM20s with the same tamer name count as one. Pendulums send no name and are recognized by their version, so two of the same version count as one.

World settings are in `serverconfig/digivicelink-server.toml`:

| Setting | Default | |
|---|---|---|
| `allowEmulatedScans` | `false` | Accept pretend V-Pets. For testing: it gives any player any Digimon |
| `powerSetsLevel` | `true` | Raise partners to the level their V-Pet's power is worth |
| `scanCooldownSeconds` | `10` | Wait between scans |

The server trusts the client's scan, so a player with a modified client could fake one.

## The command-line scanner

It reads V-Pets without Minecraft. You need Java 17 or newer:

```
cd scanner
./gradlew installDist
build/install/digivice-link-scanner/bin/digivice-link-scanner ports
```

`check COM5`, `scan COM5 dm20` and `decode` work as the built-in help describes. Use `sim:Greymon` in place of a port to try it without hardware.

If a Pendulum won't scan, `listen COM5 pen20` (or `penz`) records what it sends, without ever answering it. A V-Pet waits for an answer after its first word, so this can show the Pendulum's version but not its Digimon. Add `--note="Greymon, power 91"` to save a note beside the recording. Recordings go in a `captures` folder where you run it.

## Building the mod

You need a Java 17 JDK:

```
cd mod
./gradlew build
```

The jar ends up in `mod/build/libs`. For `runClient`, put your own copy of `digimobs-2.5.6.jar` in `mod/libs`; it isn't included here.

How it works, and what is known about the V-Pets and Digimobs, is in [DESIGN.md](DESIGN.md).

## Credits and license

MIT; see [LICENSE](LICENSE). It builds on the work of the [DMComm project](https://dmcomm.github.io/); see [THIRD-PARTY.md](THIRD-PARTY.md).

This is an unofficial fan project. It isn't affiliated with or endorsed by Bandai, Toei Animation, Mojang, Microsoft or the Digimobs team. Digimon and related names belong to their owners. No Digimobs code, models, textures or sounds are included.
