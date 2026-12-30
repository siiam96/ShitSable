# ShitSable 2.0.6.4 — patch notes and root causes

Base: `ryanhcode/sable` tag `mc1.21.1-2.0.6-neoforge`, commit `ad8b4d377741fbd923f4d863b2cf9e462daff9a6`.
Fork version `2.0.6.4`, mod id `sable`, MC 1.21.1, NeoForge 21.1.x. License remains PolyForm Shield 1.0.0 (`LICENSE.md`).

This fork keeps the **Sable 2.0.6 code base / embedded Veil 4.3.2** on purpose instead of merging 2.0.7. It works with
the old Sodium stack (Sodium 0.8.13, Sodium Extra 0.9.5, Reese's Sodium Options 2.2.6) and with current client pack
**1.2.25** (external Veil `4.6.0`, Sodium `0.8.15+mc1.21.1`, Sodium Extra `0.9.7`, Reese's Sodium Options `2.2.9`) — same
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
| 10 | `485983a` | — | Players teleported to ~20.48M plot coordinates when sitting on a cannon / vehicle on a Sable sub-level (Create Big Cannons), plot-space coords saved to player NBT stayed corrupted on relog |
| 11 | `dcdfc8f` | — | Arclight `handleMoveVehicle` moves the controlling player to the sub-level vehicle's plot-space packet position every vehicle move packet; player rubber-banded/disconnected and dismounts on unload could land in plot space |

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

## 9. Player plot-space teleport guard (Create Big Cannons sitting on a Sable platform)

**Symptom:** player stands on a Sable physical platform (ship/sub-level), sits on a Create Big Cannons cannon/carriage/seat
and gets server-teleported ~20.48M blocks away to the raw plot center (`(20481033.5, 130, 20495363.5)` in the live incident).
The server logs `moved too quickly! -2.047755E7, -61.2, -2.049365E7`; the two nearby ships unload; after relog the player is
saved at those plot coordinates and keeps logging in there. The earlier 17:35:59 `create:chute ... void_air` client crash was a
symptom of this same plot-space jump (ghost client chunk ticker).

**Cause:** while mounting a vehicle/seat whose entity lives in a sub-level plot, Sable's `EntityMixin#positionRider` /
`rideTick` kick hooks failed to pull the player out of plot space on the server in this Create Big Cannons setup. The raw
vehicle passenger position is already inside the plot grid (~20.48M). `ServerPlayerMixin#startRiding` then either kept the
server player at plot coordinates or sent an inverse-transformed position to the client; the next movement packet was
transformed by `ServerboundMovePlayerPacketMixin`, producing a ~20M delta and a desync. Because the player was then at plot
coordinates while not riding, saving wrote raw plot `Pos` without a `LoginPoint`, so the next login loaded the player inside
the plot grid again (and triggered a new `moved too quickly!` at `/home`).

**Fix (defense in depth):**
- `util/PlotPositionGuard.java`: shared helpers to detect plot-grid positions and project them to world space through the
  loaded sub-level's `logicalPose()`, with finite checks.
- `entity_rotations_and_riding/ServerPlayerMixin`: on `tick` HEAD and `rideTick` TAIL, if the server player is inside plot
  bounds, project them out (or restore the last safe world position, then world spawn); `startRiding`'s teleport wrapper now
  resolves/ projects the target to world coordinates and uses the vanilla `connection.teleport` instead of sending a
  hand-built plot-space `ClientboundPlayerPositionPacket`.
- `entity_rotations_and_riding/LocalPlayerMixin`: same client-side `tick` HEAD / `rideTick` TAIL guard so the local client
  player cannot stay at plot coordinates either.
- `entity_rotations_and_riding/EntityMixin#sable$fixPassengerSaving`: projects a plot-space entity position before writing
  the saved `Pos`; keeps the tracking-point LoginPoint logic for real sub-level riders.
- `tracking_points/EntityMixin#sable$load`: if a saved raw `Pos` (without LoginPoint) lands in the plot grid, projects it
  through the loaded sub-level or falls back to world spawn, healing existing corrupted player NBT on next login; existing
  invalid LoginPoint rejection retained.
- Rate-limited warnings (`Projected player ... out of sub-level plot space`) so future occurrences are visible without log
  spam.

Files:
- `common/src/main/java/dev/ryanhcode/sable/util/PlotPositionGuard.java`
- `common/src/main/java/dev/ryanhcode/sable/mixin/entity/entity_rotations_and_riding/ServerPlayerMixin.java`
- `common/src/main/java/dev/ryanhcode/sable/mixin/entity/entity_rotations_and_riding/LocalPlayerMixin.java`
- `common/src/main/java/dev/ryanhcode/sable/mixin/entity/entity_rotations_and_riding/EntityMixin.java`
- `common/src/main/java/dev/ryanhcode/sable/mixin/tracking_points/EntityMixin.java`

## 10. Arclight vehicle-move plot teleport (riding a CBC cannon on a Sable ship)

**Symptom (after 2.0.6.3 guard):** sitting on a Create Big Cannons `pitch_contraption` mounted on a Sable sub-level made
the server log `Projected player ... out of sub-level plot space` every tick, rubber-banded the client, produced
`moved too quickly! -2.047755E7, ...` and could disconnect/timeout the player. Dismounting when the contraption unloaded
also put the player into plot space.

**Root cause (live diagnostic stack traces):**
- Create Big Cannons' cannon contraption lives at raw sub-level plot coordinates on the server (e.g.
  `(20481033.5, 130.0, 20495363.5)`). When the player controls it, the client sends `ServerboundMoveVehiclePacket` with
  those plot-space coordinates.
- **Arclight's** `ServerGamePacketListenerImplMixin.handleMoveVehicle` moves *both* the root vehicle and the
  `ServerPlayer` to the packet position via `ServerPlayer.absMoveTo(plotX, plotY, plotZ, ...)`. Vanilla/NeoForge only
  resyncs the passenger through `vehicle.positionRider`, which Sable's `sable$onPositionRider` hook then projects to
  world; Arclight's extra player move bypassed Sable and left the player in plot space.
- Sable's `entity.entities_stick_sublevels.player.ServerPlayerMixin.tick` then added the world-space ship pose delta to
  the plot-space player position each tick (scattering positions across the plot plane), while
  `ServerGamePacketListenerImpl.tick` pinned `firstGood` to the plot position. On chunk unload, `dismountVehicle` used
  the raw plot position/height; if the player's plot chunk was not entity-ticking, the old tick guard never ran.

**Fix (2.0.6.4):**
- `entity_rotations_and_riding/EntityMixin#sable$guardPlotAbsMoveTo`: any `ServerPlayer.absMoveTo(...)` into the plot
  grid is cancelled and re-issued at the resolved world position (loaded sub-level projection, last safe world pos, or
  spawn). This stops Arclight's `handleMoveVehicle` (and any other direct move) from putting a player into plot space
  while keeping the vehicle itself in its plot space.
- `entities_stick_sublevels/player/ServerGamePacketListenerImplMixin#sable$guardPlayerPlotSpace` (HEAD of `tick`, before
  `resetPosition`): repairs a plot-space player server-side and sends the client position packet; remembers last safe
  world position every tick.
- `entities_stick_sublevels/player/ServerPlayerMixin#tick`: skip the inherited world-space pose delta when the player is
  already in plot-space (no more scatter amplification).
- `entity_rotations_and_riding/LivingEntityMixin`: `dismountVehicle` wrapper now resolves plot-grid dismount positions
  even when `getContaining` returns null (unloaded/removed sub-level falls back to last safe world position / vehicle
  world projection); `sable$maxAltitude` no longer returns raw plot Y when the sub-level is gone.
- `entity_rotations_and_riding/ServerPlayerMixin`: `dismountTo(plot)` guard; tick/rideTick guards now use shared
  `PlotPositionGuard.resolveOutOfPlot` (tracks last safe world position per player).
- 2.0.6.3 fixes (chute client crash, login/save healing, tracking points) remain included; `PlotPositionGuard` no longer
  keeps the temporary diagnostic stack-trace logger.

Files:
- `common/src/main/java/dev/ryanhcode/sable/util/PlotPositionGuard.java`
- `common/src/main/java/dev/ryanhcode/sable/mixin/entity/entity_rotations_and_riding/{EntityMixin,ServerPlayerMixin,LivingEntityMixin}.java`
- `common/src/main/java/dev/ryanhcode/sable/mixin/entity/entities_stick_sublevels/player/{ServerPlayerMixin,ServerGamePacketListenerImplMixin}.java`

## Compatibility

- MC 1.21.1, NeoForge 21.1.228+ (built against gradle.properties `neoforge_version=21.1.228`, tested on 21.1.264/268).
- Create 6.0.10, Create Aeronautics bundled 1.3.3 (needs `sable [2.0.0,3.0.0)`), Create Big Cannons 5.11.7 (needs
  `sable [2.0.0,)`), Create Propulsion 2.1 (needs `sable [2.0.3,)`), AeroClaims 0.9.5, AeronauticsCompat 1.1.3 — all accept
  `2.0.6.4`.
- Client compatibility: works both with the old Sodium stack (Sodium `0.8.13+mc1.21.1`, Sodium Extra `0.9.5+mc1.21.1`,
  Reese's Sodium Options `2.2.6-mc1.21.1`, embedded Veil 4.3.2) and with live client pack **1.2.25** (external
  `veil-neoforge-1.21.1-4.6.0.jar`, Sodium `0.8.15+mc1.21.1`, Sodium Extra `0.9.7`, Reese's Sodium Options `2.2.9`); the
  external Veil 4.6.0 setup is identical to what official Sable 2.0.6 ran in pack 1.2.20.
- Embedded: Veil 4.3.2, sable_rapier 2.0.6.1, sable-companion 1.6.0. Mod id remains `sable`, display name `Sable`.

## Verification

- `.\gradlew.bat :neoforge:jar --no-daemon` — build successful (JDK 21, Gradle 9.5).
- Built jar: `neoforge/build/libs/sable-neoforge-1.21.1-2.0.6.4.jar` (13 000 146 bytes,
  SHA-256 `0835849f88291ae67625322f901f91796bbbce65adaa508ae03d08b44b6711dc`); checked version `2.0.6.4` in
  `META-INF/neoforge.mods.toml`, new mixin methods present in `EntityMixin`, `ServerPlayerMixin`,
  `ServerGamePacketListenerImplMixin` and `LivingEntityMixin`.
- `.\gradlew.bat :neoforge:runGameTest --no-daemon` — first 2.0.6.4 run failed the upstream physics flake
  `physicstest.testcontinuouscollision` (`Sublevel passed through wall`); immediate rerun **passed all 5 required tests**;
  3 optional tests failed as expected (`physicstest.testgravity`, `physicstest.testsnag`, `assemblytest.testallblocks`).
  Sable 2.0.6.4 loaded with Create 6.0.10 / Veil 4.3.2 and no mixin apply errors. Player riding is not covered by an
  automated test; verify live.
- 2.0.6.3 live diagnostic confirmed Arclight's `handleMoveVehicle` -> `ServerPlayer.absMoveTo(plot)` call every vehicle
  packet; the 2.0.6.4 guard blocks that call. Live server verification pending after deploy: sit on the cannon on the
  Sable platform, steer/aim it, confirm no `Projected player ... out of sub-level plot space` spam, no rubber-banding,
  no `moved too quickly!`, dismount normally and relog; check that riding survives contraption unload without plot-space
  fallback.
