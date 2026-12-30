# ShitSable 2.0.6.4 (patched fork of Sable 2.0.6)

- Stop Arclight's `handleMoveVehicle` from moving a cannon rider into raw plot coordinates on every vehicle move packet; `ServerPlayer.absMoveTo` / `dismountTo` into plot bounds are projected back to world space
- Add connection-tick plot guard before `resetPosition`; skip Sable's inherited world-space pose delta when a player is stuck in plot space; fix dismount height/position fallback when the sub-level is unloaded
- 2.0.6.3, 2.0.6.2 and 2.0.6.1 patches included (see below)

# ShitSable 2.0.6.3 (patched fork of Sable 2.0.6)

- Stop players from being teleported to raw sub-level plot coordinates (~20.48M) when sitting on a Create Big Cannons cannon/carriage/seat on a Sable platform; project/restore plot-space positions on server tick/rideTick/startRiding and client tick/rideTick
- Heal corrupted plot-space `Pos` on entity load/save and keep tracking-point LoginPoint behavior for real sub-level riders
- 2.0.6.2 and 2.0.6.1 patches included (see below)

# ShitSable 2.0.6.2 (patched fork of Sable 2.0.6)

- Skip the first client tick of uninitialized Create `SmartBlockEntity` while the chunk is `EmptyLevelChunk`, fixing the `Invalid block entity create:chute ... void_air` client crash after chunk unload/teleport (Create #9104)
- 2.0.6.1 patches included (see below)

# ShitSable 2.0.6.1 (patched fork of Sable 2.0.6)

- Guard `DistanceManager.addTicket/removeTicket` for plot chunks (fixes `ChunkMap.acquireGeneration` `chunkholder is null`, upstream #1704)
- Write plot light data, chunk attachments and `isLightOn` into each chunk tag instead of the root plot tag
- Backport 2.0.7 holding-chunk storage fixes (snapshot save, duplicate load guard, queueDeletion cleanup)
- Fix removal pass skipping every other emptied sub-level and empty sub-level world-spanning AABB (#1722)
- Clean up entity getter bounds reuse, reject non-finite/oversized transformed queries, rate-limit oversized AABB warning (#213, #823, #893)
- Track active Rapier sub-level bodies on Java side, recover missing bodies on pose read, serialize zero velocity when body is gone (#1692, #1722)
- Guard missing plot holder in server `blockChanged` / client `drop`, reject respawn/login points inside plot grid (#1733, #571, #465)

# Upstream Sable 2.0.6

- Fix an issue where Sable broke entities standing on fluids (like Striders)
- Tweak some Sable fabric networking mixins to hopefully fix it up a bit