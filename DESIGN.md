# Digivice Link: design notes

Scan a real Digimon V-Pet through a D-Com / A-Com and have that Digimon appear in Minecraft as a Digimobs partner.
Status 2026-12-30: the scanner and the Forge add-on work in a real game client with emulated V-Pets. No real V-Pet
has been scanned yet.

## What is known

- **Com unit**: DMComm firmware talks over USB serial at 9600 baud. Send a code such as `V2-....-....`; it answers with
  `r:XXXX` (received from the V-Pet), `s:XXXX` (sent) and `t` (timeout). `V` = 2-prong, `X` = 3-prong, `Y` = Xros Mini.
  Second character: `0` listen only, `1` com goes first, `2` V-Pet goes first.
  Source: https://github.com/dmcomm/dmcomm-project (MIT)
- **DM20**: layout fully documented in dmcomm-python `protocol/dm20.py` (MIT). Ten 16-bit words: player name (4 letters),
  version, Digimon index (134 entries), attribute, power, and a second Digimon in tag mode.
- **Original V-Pet**: two words: slot 3-14 on the growth chart, effort 0-4, version 0-4. Version + slot gives the Digimon.
  Source: https://dmcomm.github.io/orig_battle/
  A Ver. 1 V-Pet that goes second echoes the version it was sent, so scans must let the V-Pet go first (`V2` codes).
  Slot 3 is the first Child stage, so eggs and babies cannot be scanned.
- **First contact**: serial 9600 baud, newline ending. With no V-Pet attached, send `t` for the voltage test; an A-Com ends with
  "A-Com detected". V-Pet output must be under 3V. Some D-Coms have a known over-voltage fault, so do this before connecting a V-Pet.
  Source: https://dmcomm.github.io/guide/nano/ and the circuit README in dmcomm-project
- **Wiring**: 2-prong: signal is the prong nearest the screen, the other is ground. 3-prong: centre is signal, outer are ground.
- **Original Pendulum**: sends fixed values whatever the Digimon is, so it cannot be identified from a battle.
- **Digivice 1999 / D-3 / D-Ark**: the com can talk to at least the first two, but no published bit layout was found.
  Would need captures from the real V-Pet.
  ACom Wiki (https://acomwiki.mintmaker.net, pages d3 and dark) has working codes for both the D-3 and D-Ark: `V` signal, mostly two words.
  They give items or trigger a Jogress; none is a battle, apart from a D-Ark "punching bag" (`V1-020F-000F-080F-@C00F`).
  All 12 D-3 codes have digits summing to 14 (mod 16), which looks like a checksum (our inference; test on captures).
  The wiki has no page for the 1999 Digivice.
- **Never send the wiki's item, egg, Jogress or copy codes during a scan**: they change the V-Pet.
- **Data Link, iC, Twin, Fusion Loader**: infrared (`DL...` style codes). A D-Com is wired and cannot reach them; that needs a
  Pi Pico or WiFiCom build with IR parts. The wiki's Data Link codes only give points, food, items and DNA.
- **Digimobs**: 2.5.6 (2026-11-05), Minecraft 1.20.1, Forge, needed on client and server. Closed source, All Rights
  Reserved; no public API found. Digimon save data has `Digimon`, `Stats`, `Evolutions` and `Specials` compounds.

## Design

    V-Pet -- prongs -- D-Com -- USB serial --> our Forge mod (client) --> our Forge mod (server) --> Digimobs entity

1. **Scanner** (client): opens the chosen COM port, sends the code for the chosen V-Pet, collects the `r:` words.
2. **Decoder**: one module per V-Pet; turns the words into species, version, attribute, power and tamer name.
   Plain Java with no Minecraft in it, so it is tested against saved captures.
3. **Species map** (JSON): V-Pet + version + index -> Digimobs entity id, with a listed fallback when Digimobs lacks one.
4. **Spawner** (server): creates the Digimobs entity, sets owner and stats, puts it with the player.
   A repeat scan updates the existing partner instead of adding a copy.

It is a separate add-on that uses Digimobs at run time. It ships no Digimobs code, models or textures.

## Limits to design around

- The V-Pets send what a battle needs, not a full save. Age, hunger and training mostly do not come across.
- Scans use the battle connection, so the V-Pet may count a win or a loss.
- V-Pets send no serial number. Repeat scans are matched on V-Pet type + tamer name (DM20), type + version (Pendulums) or type alone.
- Minecraft -> V-Pet is out of scope for now.

## Milestones

1. **Read the V-Pet**: a small command-line scanner prints the Digimon's name from a real scan. Saves every capture.
2. **Create the partner**: a command in a test world makes an owned Digimobs partner from typed-in values.
   This is the riskiest step, because the taming data is undocumented.
3. **Join them**: a Digivice Link item or key runs a scan and the partner appears.
4. More V-Pets, evolution when the V-Pet's Digimon evolves, multiplayer checks.

## Scanner notes

- Decoder classes target Java 17 so the Forge mod can use them unchanged. Serial access is jSerialComm.
- V-Pet starts the battle; we reply as the weakest opponent. The V-Pet decides the result, and it still counts as a battle.
- DM20 names, attributes and powers match dmcomm-python's tables. Original V-Pet names use the DM20 order per version:
  confirmed for Ver.1 and one Ver.2 slot, assumed for the rest until real scans agree.
- ESP32 ports are never opened by default, and `check`/`scan` stop unless the device answers DMComm's `i` query.
- Commands (from `scanner/`): `gradlew installDist`, then `build/install/digivice-link-scanner/bin/digivice-link-scanner`
  with `ports`, `check COMx` (no V-Pet attached), `scan COMx dm20|original|pen20|penz`. Scans are logged in `captures/`.
- **No hardware needed**: `sim:<Digimon>` in place of the port gives a pretend D-Com and V-Pet (`EmulatedComLink`, `EmulatedVPet`),
  for example `scan sim:Greymon dm20 --tamer=LINK --power=91`. `--fault=loose|garbled|silent|voltage|stranger` fakes problems.
  The Forge mod can use the same class. Emulated scans are labelled and never saved in `captures/`.
  The emulator follows the same published layouts as the decoder, so it cannot show that a real V-Pet agrees with them.

## Digimobs findings (2.5.6 on Forge 47.4.32, tested 2026-12-30)

- **Digimobs can create owned partners itself**: `/realize tamed <player> <id> [<pos>]`. The player must be online.
  The add-on can run this command as the server, so it needs no Digimobs code and no hand-built taming data.
- Owner is the entity's `Owner` UUID. `Digimon.Nickname` takes the tamer name. Both survived a server restart.
- New partners are level 1. Setting `Stats.Level` with `/data merge` sticks but leaves Attack, Defense and the rest at their
  level 1 values. Digimobs' own `Stats.levelUp()` works them all out from the level, without any chance involved.
- `scanner/src/main/resources/digivicelink/dm20.tsv` maps the 134 battle-ready DM20 Digimon: 122 have a Digimobs id. All ids
  were created once on the server. Stage and attribute agree with the V-Pet except Whamon and Magnamon (stage), and
  Piccolomon and Imperialdramon: Paladin Mode (attribute). DM20 Metal Greymon is the Virus one (`metalgreymonvirus`).
- Not in Digimobs: Vademon, Skull Mammon, Aegisdramon, Titamon, Deltamon, Belphemon: Rage Mode, Demon, Barbamon, Leviamon,
  Belial Vamdemon, Deathmon, Murmukusmon. They need a fallback or a clear "not in the mod" message.
- Digimobs' own V-Pet item stores only Digimobs' data. The entity's Forge data and UUID are lost, so the link to the real V-Pet is
  kept in the partner's `Stats` data. Evolving in game changes the Digimon in place and keeps everything.

## Forge add-on (`mod/`)

- Needed on client and server, next to Digimobs. It compiles the scanner's classes in and contains nothing from Digimobs.
- Client commands: `/digivicescan check <port>` (voltage test, no V-Pet attached), `/digivicescan vpet <port> dm20|original|pen20|penz`,
  `/digivicescan emulate <V-Pet> <Digimon> [power or effort]`. A port must pass `check` once before `V-Pet` will use it.
- Server commands: `/digivicelink link` ties the last scanned V-Pet to your nearest Digimon, `/digivicelink forget` unlinks it.
- The client sends the raw words; the server decodes them. A changed client could still invent a scan.
- **First scan** creates a partner with Digimobs' command. **Repeat scan** updates it: a throwaway Digimon of the new species is
  created, its species data, body size and evolution tree are copied onto the partner, and it is removed in the same tick.
  The partner keeps its UUID, level, stats, bond, personality and nickname. Its evolution tree is replaced (chosen, not required).
- A V-Pet is known by its type and tamer name, so two DM20s with the same tamer name share a partner.
- If the partner is not loaded (in a V-Pet, far away, dead), the scan changes nothing and says so. A Digimon that dies leaves an egg.
- World settings in `serverconfig/digivicelink-server.toml`: `allowEmulatedScans` (default false), `scanCooldownSeconds` (10).
- **Strength**: `PartnerLevel` maps the V-Pet's power to a level inside its stage, using the levels Digimobs gives wild Digimon:
  Child 10-39 -> 11-21, Adult 40-106 -> 22-35, Perfect 107-168 -> 36-45, Ultimate 169-255 -> 46-100. The original V-Pet has no
  power, so its effort hearts (0-4) are spread over the same levels. The level is set one short and `levelUp()` is called once,
  by reflection. A scan only ever raises a level. World setting `powerSetsLevel` turns it off.
- `/realize tamed` needs the player's name; it refuses a UUID.
- Tested in a dev client: create, update, same again, second V-Pet, link, forget, missing partner, restart, not in the mod, levels,
  evolving in game, Pendulum partners, and storing and releasing the partner with Digimobs' V-Pet item.
  Not tested: a normal launcher install, `check` and `V-Pet` against real hardware, the digibank and digifarm.

## Pendulums

- **Original (1998)**: sends fixed values in battle whatever the Digimon is, so a scan cannot identify it.
- **Ver.20th and Pendulum Z**: use the same `V` signal as the DM20, but their own layouts. Two other projects describe them;
  neither has been checked against a real Pendulum here. Bit positions, low bit 0, every word ending in `E`:
  - **Ver.20th**, 10 words, digits sum to 12 (mod 16): word 1 version = bits 4-7 (6 Silver Black, 7 Silver Blue, 8 Dukemon Color,
    9 Beelzebumon Color); word 2 attribute = bits 4-5, index = bits 6-13; word 5 power = bits 4-11; word 6 copy = bits 14-15.
    The three published battle codes on Humulos fit: words `388E`, `2D4E` and `2A8E` give indexes 226, 181 and 170, which are
    Alphamon, Terriermon and Agumon Hakase in dmcomm's attack-data list, matching what each code is for.
  - **Pendulum Z**, 6 words, digits sum to 8 (mod 16): word 1 version = bits 4-7 (6 Nature Spirits to 11 Virus Busters);
    word 2 attribute = bits 4-5, index = bits 6-12, stage = bits 13-15; word 5 power = bits 4-11. Versions 6-8 and 9-11 use different lists.
  - **Who speaks first**: omnipet says a real Ver.20th never opens and needs a `V1` code, while vbhelper waits for it with `V2`.
    Both wait for a Pendulum Z.
  - vbhelper also reports that a Pendulum only gives its Digimon to a reply with its own version, and that a reply with a wrong
    checksum makes it show an error instead of fighting. Both unconfirmed.
  Sources: https://github.com/sundeth/omnipet (CC BY-NC, so facts only and no code),
  https://github.com/caiocerqueira023-svg/vbhelper (MIT), https://humulos.com/digimon/pen20/digirom/ , https://github.com/dmcomm/attack-data
- **Scans** (built from the above, tested with emulated Pendulums only):
  - *Ver.20th*: we speak first for 20 seconds (`V1`, laid out like the published battle codes), then wait for it for 20 (`V2`), then
    speak first again. The first `V1` try claims version 6; when the Pendulum's first word shows another version, we ask again as that one.
  - *Pendulum Z*: we wait for it (`V2`) and answer as number 4, a Virus Child in both lists.
  - Both answers copy the Pendulum's own version, and Agumon (118) is not one of the three Ver.20th Digimon whose published battles
    unlock something, so a scan should not unlock anything.
  - A scan is refused unless the checksum is right and the Digimon agrees with something else in the message: its attribute on a
    Ver.20th, its stage on a Z. (Z attributes are not used for that: a few Jogress Digimon come in two attributes.)
  - Strength: each V-Pet has its own power scale, so `PartnerLevel` has one set of bounds for each. A Pendulum Z's Adults start at 26
    where a DM20's start at 40. A Z's Baby II can battle and becomes an In-Training partner, level 6-10.
- **Lists**: `pen20.tsv`, `penz1.tsv` (versions 6-8) and `penz2.tsv` (9-11). Names and numbers come from dmcomm's attack-data; stage, attribute
  and power from Humulos. Those two and vbhelper's list agree on every Ver.20th entry they share, and on the Z apart from spelling and the attribute of
  Lucemon: Satan Mode. Digimobs has 201 of 224 battle-ready Ver.20th Digimon, and 81 and 82 of 97 on the Z's lists.
- **Recorder**: `listen COMx pen20|penz` sends `V0`, DMComm's listen-only mode, so nothing ever answers the Pendulum. In the
  firmware that hears one word and then silence, because the V-Pet waits for an answer. It gives the version, and shows whether a
  Ver.20th opens at all. Useful when a scan fails.
- **Pendulum Color**: `C` signal like the Digital Monster Color, second word `4470`. Published Jogress codes carry version, Digimon
  index, attribute and stage. A battle message was not found, and a Jogress changes the V-Pet, so scans must not use it.
  Sources: https://github.com/ultramcu/acom-digimon , https://dmcomm.github.io/

## Digital Monster Color (later)

- Uses its own `C` signal: 8 words per message. The classic DMComm sketch (V/X/Y only) cannot talk to it. It needs newer
  firmware ("DMComm Arduino"), and Humulos warns that some D-Coms are incompatible. Never update a user's firmware without asking.
- Inferred from published codes, not documented: words 1-2 header `4744 4C43`, 3 message number, 4 version - 1,
  5 Digimon index within the version, 6 power, 7 attribute (1 Virus, 2 Data, 3 Vaccine), 8 sum of words 1-7.
  Sources: https://humulos.com/digimon/dmc/digirom/ , https://dmcomm.github.io/guide/pi-pico/
