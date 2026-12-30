# AGENTS.md — ShitSable workspace (`D:\ShitSable`)

Persistent working memory for ShitSable, the patched Sable 2.0.6 fork. Keep this updated.
Talk to the user in Russian. Repo commits are written in edgy English and authored `siiam96 <svintsow@mail.ru>`.

Last verified: 2026-12-30.

## 1. What this repo is

- **ShitSable** = hard fork of **Sable 2.0.6** for **Minecraft 1.21.1 / NeoForge 21.1.x**.
- Upstream base: `https://github.com/ryanhcode/sable`, tag `mc1.21.1-2.0.6-neoforge`,
  commit `ad8b4d377741fbd923f4d863b2cf9e462daff9a6` (exported as root commit; upstream git history is intentionally not imported).
- Fork repo: `https://github.com/siiam96/ShitSable` (branch `main`). Remote must stay this URL.
- Fork version: **`2.0.6.3`** (`gradle.properties`). Mod id stays `sable`; display name `Sable`; package `dev.ryanhcode.sable`.
- License: **PolyForm Shield License 1.0.0** (`LICENSE.md`). Keep LICENSE/upstream credit in README and jar metadata; do not
  claim official Sable; don't send fork users' bug reports to upstream.
- Why stay on 2.0.6 code base: **2.0.7 bumps Veil to 4.6.0** and we don't want to merge 2.0.7 blindly; we patch the exact
  2.0.6 crash/data bugs. The jar keeps upstream 2.0.6's embedded Veil 4.3.2 and is drop-in compatible with the live client
  pack 1.2.24 (which ships external Veil 4.6.0, Sodium `0.8.15+mc1.21.1`, Sodium Extra `0.9.7`, Reese's Sodium Options
  `2.2.9`) — same combo official Sable 2.0.6 used in pack 1.2.20. It also still works with the legacy Sodium 0.8.13 /
  Sodium Extra 0.9.5 / Reese's 2.2.6 stack. Do not borrow 2.0.7 Java changes that assume Veil 4.6 APIs without checking.

## 2. Commands (PowerShell, from `D:\ShitSable`)

Tools available: JDK 21 (`java`), Gradle wrapper 9.5 (downloads once), Node/Python for inspections, git. Docker is **not**
installed, but not needed: Rust natives are prebuilt and committed in
`sable_rapier/src/main/resources/natives/sable_rapier/sable_rapier_binaries.zip.lz4`; `gradlew sable_rapier:buildImages`
(Docker) is only needed if actually editing Rust (`sable_rapier/src/main/rust/**`).

```powershell
# Main build (first run ~7 min: NeoForm decompile; later ~1 min incremental)
.\gradlew.bat :neoforge:jar --no-daemon --console=plain
# output: neoforge\build\libs\sable-neoforge-1.21.1-2.0.6.3.jar

# If build leaves old 2.0.6 jar around: .\gradlew.bat clean :neoforge:jar --no-daemon
```

- Gradle may print "Lock for cache='...fabric-loom' held by pid ... vscode redhat.java" and wait; VS Code Java language
  server generates `common/bin`, `neoforge/bin`, etc. Those are ignored via `.gitignore` (`bin/`); never commit them.
- Verify built jar quickly with Python:
  - `META-INF/neoforge.mods.toml` has `version = "2.0.6.3"`, `issues` points to ShitSable;
  - `sable.mixins.json` contains `plot.DistanceManagerMixin`; `sable-neoforge.mixins.json` contains
    `compatibility.create.foundation.SmartBlockEntityAccessor` and `SmartBlockEntityTickerMixin`;
  - `META-INF/jarjar/` has veil 4.3.2, sable-companion 1.6.0, sable_rapier (jarjar named by project version 2.0.6.3).
- Git auth on this machine: global git credential is `gh auth git-credential` (account `dealinsu`, **no push access** to
  siiam96/ShitSable). Windows Credential Manager target `git:https://svintsow@github.com` holds a token that belongs to
  **siiam96** (admin on the repo). Read it only via `git credential fill`/Credential Manager into a variable — never print
  it or write it into the repo. For API/gh: set `$env:GH_TOKEN` to that token in-process only.
- Git identity in repo config is already `siiam96 <svintsow@mail.ru>`. Keep commit messages in the repo's edgy English style.

## 3. Source map (fork-relevant)

- `common/src/main/java/dev/ryanhcode/sable/` — shared Java code + mixins.
- `neoforge/` — NeoForge loader project; `sable_rapier/` — Rapier JNI bridge + prebuilt natives (Java patched here, Rust untouched).
- `fabric/` — upstream fabric loader; not built/tested for the server, keep compiling when touching common.
- `sable.mixins.json` — common mixin list (add new common mixins there).
- `common/src/main/resources/META-INF/accesstransformer.cfg` — upstream AT (already opens `ChunkMap$DistanceManager`,
  `ChunkMap.updatingChunkMap`, `DistanceManager.addTicket/removeTicket`, etc.).
- Patch docs: `PATCHES.md` (detailed root causes + upstream issue numbers), `README.md` (fork banner), `changelog.md`.

Key patched files (see `PATCHES.md` for details):
- `mixin/plot/DistanceManagerMixin.java` + `mixinterface/plot/PlotDistanceManager.java` +
  `mixin/plot/serialization/ChunkMapMixin.java` — cancel vanilla add/removeTicket for plot positions (upstream #1704).
- `sublevel/plot/ServerLevelPlot.java` — `save()` writes light/attachments/`isLightOn` into `chunkTag`.
- `sublevel/storage/holding/SubLevelHoldingChunkMap.java`, `SubLevelHoldingChunk.java` — 2.0.7 storage backports.
- `api/sublevel/SubLevelContainer.java`, `sublevel/SubLevel.java` — removal snapshot, filter removed, empty bounds to point (#1722).
- `util/SubLevelInclusiveLevelEntityGetter.java` — immutable query bounds, finite/oversize guards, rate-limited warning (#213/#823/#893).
- `api/physics/PhysicsPipeline.java`, `sable_rapier/.../RapierPhysicsPipeline.java`,
  `sublevel/system/SubLevelPhysicsSystem.java`, `sublevel/storage/serialization/SubLevelSerializer.java` — missing native body guards (#1692/#1722).
- `mixin/plot/ServerChunkCacheMixin.java`, `ClientChunkCacheMixin.java`, `mixin/respawn_point/ServerPlayerMixin.java`,
  `mixin/tracking_points/EntityMixin.java` — missing plot holder guards + reject respawn/login inside plot grid (#1733/#571/#465).
- `neoforge/.../mixin/compatibility/create/foundation/SmartBlockEntityTickerMixin.java` + `SmartBlockEntityAccessor.java`
  — client Create `SmartBlockEntity` first-tick guard against `EmptyLevelChunk` (`void_air` chute crash, Create #9104).
- `util/PlotPositionGuard.java`, `mixin/entity/entity_rotations_and_riding/{ServerPlayerMixin,LocalPlayerMixin,EntityMixin}.java`,
  `mixin/tracking_points/EntityMixin.java` — player plot-space teleport guard for sitting on CBC cannon/seat/vehicle on
  a Sable sub-level (server/client tick+rideTick projection, safe startRiding teleport target, healed raw plot saves).

## 4. Upstream issue references (verified 2026-12-30)

- **#1704** (open): only `addRegionTicket` guarded; `removeRegionTicket`/`updateChunkForced`/direct `DistanceManager`
  tickets at plot positions drop `PlotChunkHolder` into `toDrop` → **our exact crash stack** `ChunkMap.acquireGeneration`
  NPE `chunkholder is null`. Fixed by `DistanceManagerMixin`.
- **#1722** (open): 2.0.6 removal pass skips half of removed sub-levels; empty sub-level gets world-spanning AABB via
  `BoundingBox3i.EMPTY`; unload of a removed body crashes `SubLevelSerializer` → `RapierPhysicsPipeline.getLinearVelocity`.
  Fixed (also #1692).
- **#1692** (open): JVM abort `Rapier3D.getPose` "no entry found for key" at `lib.rs:566` when native body missing.
  Java-side guard added; Rust natives not rebuilt.
- **#1733** (open): crash loop `Cannot change blocks in nonexistent plot holder` / client `Cannot drop chunks in plot`
  from stale respawn/login point in plot coordinates; guards + validation added.
- **#213** (closed, ryanhcode: "Big cannons is fixing this on their end"), **#893** (open log spam), **#823** (open
  vehicle AABB spam) — oversized AABB log spam via entity getter; cleaned + rate-limited. Upstream main still has the old getter code.
- **Create #9104** (open, Create 6.0.10): client crash `Invalid block entity create:chute ... got Block{minecraft:void_air}`
  in `SmartBlockEntity.refreshBlockState` after a stale client chunk slot leaves a block entity ticker alive while
  `getBlockState` answers from `EmptyLevelChunk`. Not Sable's bug; guarded in Sable's Create compat layer.

## 5. Compatibility pins / deployment context

- Server: Epoch: Evolution on Arclight 1.21.1 (`arclight-1.21.1-1.0.2-SNAPSHOT-a3e2991`), NeoForge 21.1.264, Create 6.0.10,
  Create Big Cannons 5.11.7, Create Aeronautics bundled 1.3.3.
- Deployment 2026-12-30:
  - Server FTP `mods/`: `sable-neoforge-1.21.1-2.0.6.2.jar` uploaded (SHA-256 `27dd7f...`); `2.0.6.1` moved to
    `mods-backup-2026-12-30-2.0.6.1/`; original `2.0.6` is in `mods-backup-2026-12-30-orig206/`. Server still running
    `2.0.6.1` in memory until panel restart (new jar picked up on next restart).
  - Client CDN pack `evolution` **1.2.22** published 2026-12-30 15:52 UTC: based on 1.2.21, only changed
    `mods/sable-neoforge-1.21.1-2.0.6.1.jar` → `mods/sable-neoforge-1.21.1-2.0.6.2.jar` (verified manifest diff: 1 file
    added, 1 removed, 0 changed). Server keeps 1.2.20, 1.2.21, 1.2.22 (1.2.19 pruned).
  - Earlier 2.0.6.1 was published in pack **1.2.21** (based on 1.2.20; external Veil 4.6.0 + Sodium 0.8.15 +
    sodium-extra 0.9.7 + reeses 2.2.9 + createbetterfps 1.1.6). Pack was updated externally to 1.2.18–1.2.20 while this fork
    was being built; always check live `latest.json` and base next publish on current version.
  - Client crash `crash-2026-12-30_17.35.59-client.txt` (Ukionni) at 17:35:59 was Create #9104 chute first-tick against
    `EmptyLevelChunk` (`void_air`), not a server crash; 2.0.6.2 guards it. Server log 17:35:59 only shows `Ukionni lost
    connection: Disconnected` and reconnect at 17:39:28.
- Upstream 2.0.7 known fixes already included: `ServerLevelPlot.save` chunkTag writes; holding chunk storage fixes; plus our
  extra `isLightOn` fix (2.0.7 still writes it to root `tag`).
- Known remaining upstream 2.0.6 issues not patched (do not claim fixed): other Sable physics/collision bugs, broad
  mod-compat mixin quirks, any Arclight/ModernFix/Lithium server mixin conflicts outside Sable (server config may disable
  ModernFix `paper_chunk_patches` separately).
- Server access/queries are documented in `D:\launcher\AGENTS.md`; don't duplicate credentials here.
- Release process: tag `v2.0.6.3` on main, build jar, verify, `gh release create` with `sable-neoforge-1.21.1-2.0.6.3.jar` +
  SHA-256; push main to `https://github.com/siiam96/ShitSable.git`. Commit/push as siiam96; push only when user asked.

## 6. Current status (update at end of each session)

- 2026-12-30: base 2.0.6 imported as root commit (945 files) in `D:\ShitSable`; 7 patch commits + version/metadata/docs/ci commits;
  `:neoforge:jar` build succeeded; jar built at `neoforge/build/libs/sable-neoforge-1.21.1-2.0.6.1.jar`
  (12 992 229 bytes, SHA-256 `177546cca6357f283cf8e49d8d55ce7addab992ff23f780e2e526a5c1ed2d724`).
- `:neoforge:runGameTest` ran: all 5 required tests passed; 3 optional tests failed (`physicstest.testgravity`,
  `physicstest.testsnag`, `assemblytest.testallblocks`); no mixin errors, Sable 2.0.6.1 loaded with Veil 4.3.2.
- 2026-12-30 2.0.6.1: pushed to `https://github.com/siiam96/ShitSable`, tag `v2.0.6.1`, release with jar + `.sha256` +
  `PATCHES-2.0.6.1.md`; CI workflow `build.yml` added at `2a122c7`; deployed server jar 2.0.6.1 + pack 1.2.21.
- 2026-12-30 18:5x local 2.0.6.2: patch commit `b87c9bf` (Create #9104 client chute/EmptyLevelChunk guard) + `01bf426`
  version/docs bump; jar `neoforge/build/libs/sable-neoforge-1.21.1-2.0.6.2.jar` (12 994 228 bytes, SHA-256
  `27dd7f95e91c3a78aafe2c5aa2a5a576fdb41f7dfb3f4c6caf3c3061d92f1204`); pushed `main`, tag `v2.0.6.2`, GitHub release
  `https://github.com/siiam96/ShitSable/releases/tag/v2.0.6.2` with jar + `.sha256` + `PATCHES-2.0.6.2.md`.
  Deployed server jar 2.0.6.2 to FTP (old 2.0.6.1 backed up) and published client pack `evolution` 1.2.22
  (manifest verified: only sable jar changed; new jar HTTP 200, old path 404; temp token/script cleaned).
- Pending after 2.0.6.3 deploy: restart server via hosting panel; live-test sitting on CBC cannon/carriage on a Sable
  platform (no ~20M teleport), relog while standing on ship, monitor `Projected player ... out of sub-level plot space`
  warnings and `chunkholder is null`/`Aborting entity get`; Create: Factory 0.7b installed in pack 1.2.23.
- `runGameTest` 2.0.6.3: **All 5 required tests passed**; 3 optional failed as expected (`physicstest.testgravity`,
  `physicstest.testsnag`, `assemblytest.testallblocks`). Earlier 2.0.6.2 rerun had hit a flaky `PhysicsTest.testContinuousCollision`
  Rapier body-removal crash; 2.0.6.1/2.0.6.3 passed. Keep noting it's flaky.
- Addons: pack 1.2.23 installed `create_factory-0.7b-1.21.1.jar` (Create: Factory) on server + client; 1.2.23 based on 1.2.22.
  Next pack version must be **1.2.24** (not 1.2.23) with sable 2.0.6.3.
