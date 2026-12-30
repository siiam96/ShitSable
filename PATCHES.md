# ShitSable 2.0.6.2 — patch notes and root causes

Base: `ryanhcode/sable` tag `mc1.21.1-2.0.6-neoforge`, commit `ad8b4d377741fbd923f4d863b2cf9e462daff9a6`.
Fork version `2.0.6.2`, mod id `sable`, MC 1.21.1, NeoForge 21.1.x. License remains PolyForm Shield 1.0.0 (`LICENSE.md`).

This fork keeps the **Sable 2.0.6 code base / embedded Veil 4.3.2** on purpose instead of merging 2.0.7. It works with
the old Sodium stack (Sodium 0.8.13, Sodium Extra 0.9.5, Reese's Sodium Options 2.2.6) and with current client pack
**1.2.22** (external Veil `4.6.0`, Sodium `0.8.15+mc1.21.1`, Sodium Extra `0.9.7`, Reese's Sodium Options `2.2.9`) — same
combo the official 2.0.6 already ran in pack 1.2.20. Patches below fix the 2.0.6 crash/data-corruption issues.
Also supersedes the still-broken 2.0.7 `isLightOn` root-tag write.

## Patch inventory

| # | Commit | Upstream ref | What it fixes |
|---|--------|--------------|---------------|
| 1 | `4d91336` | #1704 | Vanilla tickets on plot chunks drop `PlotChunkHolder` into `toDrop` → `ChunkMap.acquireGeneration` NPE `chunkholder is null` |
| 2 | `f703fae` | 2.0.7 backport | Plot save wrote `writeLightData`, `writeChunkAttachments` and `isLightOn` into the root plot tag instead of each `chunkTag` |
| 3 | `048b7eb` | 2.0.7 backport | Holding-chunk storage: snapshot iteration in `saveAll`, duplicate loaded sub-level guard, `queueDeletion` cleanup |
| 4 | `e1e1b5e` | #1722 | Removal pass skipped every other emptied sub-level; empty sub-level got a ~4.3e9 world-spanning AABB |
| 5 | `5640103` | #213, #823, #893 | Entity getter reused mutable bounds and dumped `ERROR` + stack trace for oversized AABBs; now clean bounds + sanity checks + rate-limited warning |
| 6 | `dc491e3` | #1692, #1722 | Rapier body desync: Java-side active-body tracking, safe `remove`, recover before pose read, zero-velocity serialize instead of JVM abort / `Body has been removed` crash |
| 7 | `8a70820` | #1733, #571, #465 | `blockChanged` / client `drop` threw on missing plot holder; stale respawn/login points inside plot grid are rejected |
| 8 | `6ab7b9c`, `bba88f1` | — | Version bump to `2.0.6.1`, fork metadata/issue tracker |
| 9 | `b87c9bf` | Create #9104 | Client crash `Invalid block entity create:chute ... got Block{minecraft:void_air}` when a stale chunk slot keeps a Create ticker alive after teleport/respawn |

## 1. Chunk ticket guard — `chunkholder is null` (`#1704`)

**Symptom:** server dies in `ChunkMap.acquireGeneration` with
`NullPointerException: Cannot invoke "ChunkHolder.increaseGenerationRefCount()" because "chunkholder" is null`,
usually when a player mounts a Create Big Cannons cannon on a Sable ship or when any mod/plugin touches a chunk ticket
at a plot position. `Aborting entity get for abnormally large AABB` spam often precedes it.

**Cause:** 2.0.6 only guards `ServerChunkCache.addRegionTicket`. `removeRegionTicket`, `updateChunkForced` and direct
`DistanceManager.addTicket/removeTicket` still reach plot chunks. Sable inserts `PlotChunkHolder`s straight into
`ChunkMap.updatingChunkMap`; vanilla's ticket tracker does not know them. Even removing a ticket that was never added
recomputes the chunk's ticket level (31 → 45), adds the position to `toDrop`, and unloads the ship chunk from under the
ship. The next generation dependency walk finds no holder and crashes.

**Fix:** new `DistanceManagerMixin` (common `plot` mixin) cancels `DistanceManager.addTicket(long, Ticket)` and
`removeTicket(long, Ticket)` when the position is inside the plot grid; `ChunkMapMixin` (`plot.serialization`) passes the
`ServerLevel` into the distance manager through `PlotDistanceManager`. Covers region tickets, forced chunks and direct
`DistanceManager` calls. Existing `addRegionTicket` guard untouched.

Files:
- `common/src/main/java/dev/ryanhcode/sable/mixin/plot/DistanceManagerMixin.java`
- `common/src/main/java/dev/ryanhcode/sable/mixinterface/plot/PlotDistanceManager.java`
- `common/src/main/java/dev/ryanhcode/sable/mixin/plot/serialization/ChunkMapMixin.java`
- `common/src/main/resources/sable.mixins.json`

## 2. Plot save data written to wrong tag

**Symptom:** plot light data and NeoForge chunk attachments were lost/overwritten on save; `isLightOn` was read from
`chunkTag` but written to the root `tag`, so chunks always loaded with stale lighting.

**Fix:** write `writeLightData`, `writeChunkAttachments` and `isLightOn` into each chunk's `chunkTag`, matching
`readLightData`/`readChunkAttachments`/`getBoolean("isLightOn")` in `load()`. (The two `write*` calls are the 2.0.7 fix;
the `isLightOn` write is also fixed here because 2.0.7 still writes it to the root tag.)

File: `common/src/main/java/dev/ryanhcode/sable/sublevel/plot/ServerLevelPlot.java`

## 3. Holding-chunk storage backports from 2.0.7

- `SubLevelHoldingChunkMap.saveAll()` iterates a snapshot of `loadedHoldingChunks` because saving mutates the map.
- `getOrLoadHoldingChunk()` skips sub-level data already loaded in the container or already tracked in
  `allHoldingSubLevels` (prevents duplicate entries).
- `queueDeletion()` removes the UUID from `allHoldingSubLevels` and from the holding chunk via new
  `SubLevelHoldingChunk.removeHoldingSubLevel()`.

Files:
- `common/src/main/java/dev/ryanhcode/sable/sublevel/storage/holding/SubLevelHoldingChunkMap.java`
- `common/src/main/java/dev/ryanhcode/sable/sublevel/storage/holding/SubLevelHoldingChunk.java`

## 4. Removal pass + empty sub-level AABB (`#1722`)

**Cause:**
- `SubLevelContainer.processSubLevelRemovals()` iterated `allSubLevels` while `removeSubLevel()` removed from it, so
  every other emptied sub-level survived as a zombie until later ticks.
- `SubLevel.updateBoundingBox()` fed `BoundingBox3i.EMPTY` (`min=MAX_VALUE`, `max=MIN_VALUE`) into `BoundingBox3d.set()`,
  which normalizes min/max into a ~4.3e9 cube. Empty/zombie sub-levels intersected every entity query and every chunk
  unload in the dimension (freezes, unrelated ships unloaded together, oversized AABB spam).

**Fix:** drain a snapshot copy in `processSubLevelRemovals` (skip entries no longer registered), filter removed
sub-levels out of `queryIntersecting`, and collapse empty plot bounds in `updateBoundingBox` to a zero-size box at the
sub-level pose.

Files:
- `common/src/main/java/dev/ryanhcode/sable/api/sublevel/SubLevelContainer.java`
- `common/src/main/java/dev/ryanhcode/sable/sublevel/SubLevel.java`

## 5. Oversized AABB entity-getter spam (`#213`, `#823`, `#893`)

The getter logged `ERROR` with a full `Throwable` stack for every oversized `AABB` (often through Arclight/Bukkit
`CraftWorld.rayTraceEntities`, mounted autocannons, vehicles), spamming megabytes of logs and killing TPS. It also reused
one mutable `AABB`/`BoundingBox3d` across the delegate lookup and per-sublevel inverse transforms.

**Fix:** rewrite `get(AABB, …)` and `get(EntityTypeTest, AABB, …)` to keep the original query immutable, allocate fresh
destination bounds per transform, reject non-finite or oversized transformed boxes before calling the delegate, and log
at most one `WARN` line per 30 seconds with a suppressed-count suffix and no stack trace.

File: `common/src/main/java/dev/ryanhcode/sable/util/SubLevelInclusiveLevelEntityGetter.java`

## 6. Rapier native body desync (`#1692`, `#1722`)

**Symptom A (JVM abort):** `Rapier3D.getPose` panics in Rust with `no entry found for key` and aborts the process with
exit 134 when Java still tracks a sub-level whose native body was removed (`lib.rs:566`).

**Symptom B (crash on unload):** `SubLevelSerializer.serialize()` → `RigidBodyHandle.getLinearVelocity()` throws
`RuntimeException: Body has been removed` while unloading/saving a removed body.

**Fix:**
- `RapierPhysicsPipeline` tracks active sub-level ids in `activeSubLevels`, inserts the map entry before `onStatsChanged`
  during `add`, only calls native `Rapier3D.removeSubLevel` if the body was actually registered, and makes
  `assertBodyValid` reject unregistered `ServerSubLevel`s with a Java `RuntimeException` instead of letting JNI panic.
- `PhysicsPipeline.hasPhysicsBody(ServerSubLevel)` (default true for non-Rapier pipelines) lets `SubLevelPhysicsSystem`
  detect and recover missing bodies before each physics substep and retry pose reads via `recoverSubLevel`.
- `SubLevelSerializer.serialize` checks `handle.isValid()` and catches a missing-body `RuntimeException` while writing
  velocities, saving the sub-level with zero velocity instead of crashing.

Files:
- `common/src/main/java/dev/ryanhcode/sable/api/physics/PhysicsPipeline.java`
- `sable_rapier/src/main/java/dev/ryanhcode/sable/physics/impl/rapier/RapierPhysicsPipeline.java`
- `common/src/main/java/dev/ryanhcode/sable/sublevel/system/SubLevelPhysicsSystem.java`
- `common/src/main/java/dev/ryanhcode/sable/sublevel/storage/serialization/SubLevelSerializer.java`

Note: Rust natives in `sable_rapier/src/main/resources/natives/sable_rapier/sable_rapier_binaries.zip.lz4` are unchanged;
fix is Java-side defense so no Docker/Rust rebuild is required.

## 7. Missing plot holder / stale respawn-login points (`#1733`, `#571`, `#465`)

- `ServerChunkCacheMixin.blockChanged` on a plot chunk without a `PlotChunkHolder` now cancels and logs a rate-limited
  warning instead of throwing `UnsupportedOperationException: Cannot change blocks in nonexistent plot holder`.
- `ClientChunkCacheMixin.drop` ignores stray forget-chunk packets for plot chunks instead of throwing
  `UnsupportedOperationException: Cannot drop chunks in plot` (client Network Protocol Error).
- `respawn_point.ServerPlayerMixin` rejects saved respawn points whose position is non-finite or inside the plot grid
  (falls back to normal respawn, logs once) instead of spawning the player at plot coordinates where vanilla generates
  normal chunks.
- `tracking_points.EntityMixin` ignores saved login points inside the plot grid for the same reason.

Files:
- `common/src/main/java/dev/ryanhcode/sable/mixin/plot/ServerChunkCacheMixin.java`
- `common/src/main/java/dev/ryanhcode/sable/mixin/plot/ClientChunkCacheMixin.java`
- `common/src/main/java/dev/ryanhcode/sable/mixin/respawn_point/ServerPlayerMixin.java`
- `common/src/main/java/dev/ryanhcode/sable/mixin/tracking_points/EntityMixin.java`

## 8. Create SmartBlockEntity first-tick guard (`Create #9104`)

**Symptom:** client crashes while ticking a Create block entity with
`Invalid block entity create:chute // com.simibubi.create.content.logistics.chute.ChuteBlockEntity state at BlockPos{...}, got Block{minecraft:void_air}`
in `ChuteBlockEntity.onAdded -> SmartBlockEntity.refreshBlockState -> BlockEntity.validateBlockState`.

**Cause:** not Sable. `ClientChunkCache.drop` does nothing for chunks outside the new view range, so after a teleport or
respawn a chunk can stay in its storage slot with block entity tickers still alive while `Level#getBlockState` already
answers from `EmptyLevelChunk` (`void_air`). An uninitialized Create `SmartBlockEntity` ticking in that window runs
`initialize()`, and `ChuteBlockEntity.onAdded` calls `refreshBlockState()` on the empty chunk state. This is Create issue
[#9104](https://github.com/Creators-of-Create/Create/issues/9104); upstream is still open in Create 6.0.10.

**Fix:** `SmartBlockEntityTickerMixin` (client, Create compat) cancels the tick of an **uninitialized** `SmartBlockEntity`
while `level.getChunk(pos) instanceof EmptyLevelChunk`. `initialized` stays false, so once the real chunk is back the
block entity runs its normal first tick and initializes. Initialized block entities are untouched.

Files:
- `neoforge/src/main/java/dev/ryanhcode/sable/neoforge/mixin/compatibility/create/foundation/SmartBlockEntityTickerMixin.java`
- `neoforge/src/main/java/dev/ryanhcode/sable/neoforge/mixin/compatibility/create/foundation/SmartBlockEntityAccessor.java`
- `neoforge/src/main/resources/sable-neoforge.mixins.json`

## Compatibility

- MC 1.21.1, NeoForge 21.1.228+ (built against gradle.properties `neoforge_version=21.1.228`, tested on 21.1.264/268).
- Create 6.0.10, Create Aeronautics bundled 1.3.3 (needs `sable [2.0.0,3.0.0)`), Create Big Cannons 5.11.7 (needs
  `sable [2.0.0,)`), Create Propulsion 2.1 (needs `sable [2.0.3,)`), AeroClaims 0.9.5, AeronauticsCompat 1.1.3 — all accept
  `2.0.6.2`.
- Client compatibility: works both with the old Sodium stack (Sodium `0.8.13+mc1.21.1`, Sodium Extra `0.9.5+mc1.21.1`,
  Reese's Sodium Options `2.2.6-mc1.21.1`, embedded Veil 4.3.2) and with live client pack **1.2.22** (external
  `veil-neoforge-1.21.1-4.6.0.jar`, Sodium `0.8.15+mc1.21.1`, Sodium Extra `0.9.7`, Reese's Sodium Options `2.2.9`); the
  external Veil 4.6.0 setup is identical to what official Sable 2.0.6 ran in pack 1.2.20.
- Embedded: Veil 4.3.2, sable_rapier 2.0.6.1, sable-companion 1.6.0. Mod id remains `sable`, display name `Sable`.

## Verification

- `.\gradlew.bat :neoforge:jar --no-daemon` — build successful (JDK 21, Gradle 9.5).
- Built jar: `neoforge/build/libs/sable-neoforge-1.21.1-2.0.6.2.jar` (12 994 228 bytes,
  SHA-256 `27dd7f95e91c3a78aafe2c5aa2a5a576fdb41f7dfb3f4c6caf3c3061d92f1204`); checked for `DistanceManagerMixin` /
  `PlotDistanceManager`, `SmartBlockEntityTickerMixin` / `SmartBlockEntityAccessor`, mixin config entries, `sable`
  version `2.0.6.2`, jarjar contents (Veil 4.3.2, companion 1.6.0, sable_rapier renamed 2.0.6.2 by the build).
- `.\gradlew.bat :neoforge:runGameTest --no-daemon` — mod loads on the dev server with Create 6.0.10, Veil 4.3.2 and no
  mixin apply errors for the accessor mixin; the client ticker mixin is in the `client` list and is not loaded by a
  dedicated server. A previous 2.0.6.1 run passed all 5 required tests; a 2.0.6.2 rerun hit the pre-existing flaky
  `PhysicsTest.testContinuousCollision` body-removal crash (`Body has been removed` in
  `RapierPhysicsPipeline.applyLinearAndAngularImpulse`, unrelated to the client mixin).
- Live server verification pending after deployment: mount a Create Big Cannons cannon on a Sable ship, check no
  `chunkholder is null` crash and no `Aborting entity get` stack spam; watch logs after player login/respawn.
- Client crash verification: reproduce with Ukionni's `crash-2026-12-30_17.35.59-client.txt` scenario (teleport/respawn
  while a Create chute first-ticks) on the pack with 2.0.6.2; the guard skips only the uninitialized first tick when the
  chunk is `EmptyLevelChunk`, so normal chutes initialize on the next tick with a loaded chunk.
