# ShitSable

> **Patched fork of Sable 2.0.6 for Minecraft 1.21.1 / NeoForge 21.1.x.**
> This is **not** official Sable. Upstream: [ryanhcode/sable](https://github.com/ryanhcode/sable),
> base tag `mc1.21.1-2.0.6-neoforge` (commit `ad8b4d377741fbd923f4d863b2cf9e462daff9a6`).
> Fork version: **`2.0.6.4`**. Mod id stays `sable`. License: PolyForm Shield 1.0.0 ([LICENSE.md](LICENSE.md)).
> Issues for this fork: [siiam96/ShitSable/issues](https://github.com/siiam96/ShitSable/issues) — don't spam upstream with fork bugs.

Why this exists: Sable 2.0.6 was crashing our Arclight server with `ChunkMap.acquireGeneration` NPEs, eating plot saves
and vomiting world-spanning AABB stack traces into the log. 2.0.7 fixes some of it but bumps Veil to 4.6.0 and demands
Sodium ≥ 0.8.14-beta.3, which forced a big client mod reshuffle. So we kept the 2.0.6 code base (embedded Veil 4.3.2) and
patched the broken shit ourselves. Works with the old Sodium 0.8.13 stack and with our current client pack 1.2.25+
(external Veil 4.6.0 + Sodium 0.8.15 + Sodium Extra 0.9.7 + Reese's Sodium Options 2.2.9), same setup official Sable 2.0.6
was already running in pack 1.2.20.

**What's fixed** (details, root causes and upstream issue links in [PATCHES.md](PATCHES.md)):
- plot chunks no longer get nuked by vanilla chunk tickets (`chunkholder is null` crash, upstream #1704);
- plot light data, chunk attachments and `isLightOn` now save into each chunk tag instead of the root plot tag;
- 2.0.7 holding-chunk save/load/dedup fixes backported (snapshot save, no duplicate loaded sub-levels, queueDeletion cleanup);
- removal pass no longer skips half the emptied sub-levels; empty sub-levels no longer get world-spanning AABBs (#1722);
- oversized-query AABB spam from the entity getter is cleaned up and rate-limited instead of dumping stack traces (#213, #823, #893);
- missing Rapier bodies are detected on the Java side, recovered, and serialized with zero velocity instead of aborting the JVM or crashing on unload (#1692, #1722);
- missing `PlotChunkHolder` during `blockChanged` / client `drop` no longer throws; stale respawn/login points landing in plot coordinates are rejected (#1733, #571, #465);
- client no longer crashes with `Invalid block entity create:chute ... void_air` when an uninitialized Create block entity first-ticks against an empty/stale client chunk slot (Create #9104);
- players no longer get teleported to ~20.48M plot coordinates when sitting on a Create Big Cannons cannon/carriage or another vehicle on a Sable sub-level, including when Arclight moves the controlling player with a vehicle packet; steering works without rubber-banding, and dismounting/unloading falls back to world space.

Build:
```powershell
.\gradlew.bat :neoforge:jar --no-daemon
# output: neoforge/build/libs/sable-neoforge-1.21.1-2.0.6.4.jar
```

Install: remove the old Sable jar (`sable-neoforge-1.21.1-2.0.6.jar` / `sable-neoforge-1.21.1-2.0.6.1.jar` /
`sable-neoforge-1.21.1-2.0.6.2.jar` / `sable-neoforge-1.21.1-2.0.6.3.jar`), drop `sable-neoforge-1.21.1-2.0.6.4.jar`
into `mods/` on both server and client. Do not install it next to the official Sable jar.

Upstream Sable README below (kept for attribution and reference).

---

<p align="center"><img src="./neoforge/src/main/resources/icon.png" alt="Logo" width="200"></p>
<h1 align="center">Sable<br>
<div align="center">
   <a href="https://discord.gg/createaeronautics">
        <img alt="Discord" src="https://img.shields.io/discord/937435293294919690?style=flat&logo=discord&label=Discord&color=5865F2">
    </a>
    <a href="https://modrinth.com/mod/sable">
        <img src="https://img.shields.io/modrinth/dt/sable?logo=modrinth&amp;label=&amp;suffix=%20&amp;style=flat&amp;color=242629&amp;labelColor=5CA424&amp;logoColor=1C1C1C" alt="Modrinth Download"/>
    </a>
    <a href="https://www.curseforge.com/minecraft/mc-mods/sable">
        <img src="https://img.shields.io/curseforge/dt/1312371?logo=curseforge&amp;label=&amp;suffix=%20&amp;style=flat&amp;color=242629&amp;labelColor=F16436&amp;logoColor=1C1C1C" alt="CurseForge Download"/>
    </a>
</div>
</h1>

<p>Sable is an intrusive library mod for Minecraft that adds my take on interactive moving block structures, called "sub-levels". Sub-levels contain normal Minecraft chunks, entities, and block-entities, but exist at a separate dynamic position and orientation within Minecraft levels. My goal is to maximize compatibility, performance, and immersion of interacting with sub-levels, as simply as possible.</p>

### Compatibility Warning

Sable is an incredibly intrusive mod. It makes extensive use of mixins, and is prone to extensive compatibility issues
with other mods.

### Developers

For adding optional, and simple compatibility to a mod to function alongside Sable,
view [Sable Companion](https://github.com/ryanhcode/sable-companion).

View the [Sable Developer Wiki](https://github.com/ryanhcode/sable/wiki) for documentation and guides.

Join sable zone for development discussion: https://discord.gg/pnkzu2dtVA

# Building Rust Natives

1. Install Docker from https://www.docker.com/get-started/ or from your relevant package manager
2. Run `gradlew sable_rapier:buildImages` (only has to be done once)
3. Run `gradlew sable_rapier:buildRustNatives`

### Thanks

- Dimforge maintainers and contributors for their amazing work on the Rapier physics engine, included in the default
  physics pipeline
- Eriksonn for the sub-level splitting region algorithm, floating blocks, and amazing math wizardry
- Ocelot for the fancy sub-level renderer and an incredible amount of optimization and API help
- Cyvack for many Create compatibility fixes and features, assembly help, and general development
- BeeIsYou for lift math, compatibility fixes, bug-fixes, and lots of general development
- KyanBirb for assets, compatibility fixes, bug-fixes and lots of general development
- Cake for bug-fixes and general development help
- Rhyguy1 for morale

### Licensing

Unless otherwise stated, all content in this repository is licensed under [Polyform Shield License 1.0.0](LICENSE.md) by
RyanHCode.
