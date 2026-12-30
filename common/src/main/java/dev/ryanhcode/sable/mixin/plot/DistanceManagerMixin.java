package dev.ryanhcode.sable.mixin.plot;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinterface.plot.PlotDistanceManager;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.Ticket;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps vanilla chunk tickets out of Sable's plot grid.
 *
 * <p>Plot chunks are owned by Sable and inserted directly into {@code ChunkMap.updatingChunkMap} as
 * {@code PlotChunkHolder}s. Vanilla's ticket tracker does not know about them: adding or removing any ticket
 * (even a ticket that was never added) for a plot chunk position makes the tracker recompute that chunk's ticket
 * level, drop the plot holder into {@code toDrop}, and unload the ship chunk out from under the ship. The next
 * chunk-generation dependency walk then hits a null chunk holder in {@code ChunkMap.acquireGeneration} and kills
 * the server. See upstream issue #1704.</p>
 */
@Mixin(DistanceManager.class)
public abstract class DistanceManagerMixin implements PlotDistanceManager {

    @Unique
    @Nullable
    private ServerLevel sable$level;

    @Override
    public void sable$setLevel(@Nullable final ServerLevel level) {
        this.sable$level = level;
    }

    @Override
    @Nullable
    public ServerLevel sable$getLevel() {
        return this.sable$level;
    }

    @Unique
    private boolean sable$isInsidePlot(final long chunkPos) {
        final ServerLevel level = this.sable$level;
        if (level == null) {
            return false;
        }

        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return false;
        }

        return container.inBounds(ChunkPos.getX(chunkPos), ChunkPos.getZ(chunkPos));
    }

    @Inject(method = "addTicket(JLnet/minecraft/server/level/Ticket;)V", at = @At("HEAD"), cancellable = true)
    private void sable$guardPlotAddTicket(final long chunkPos, final Ticket<?> ticket, final CallbackInfo ci) {
        if (this.sable$isInsidePlot(chunkPos)) {
            ci.cancel();
        }
    }

    @Inject(method = "removeTicket(JLnet/minecraft/server/level/Ticket;)V", at = @At("HEAD"), cancellable = true)
    private void sable$guardPlotRemoveTicket(final long chunkPos, final Ticket<?> ticket, final CallbackInfo ci) {
        if (this.sable$isInsidePlot(chunkPos)) {
            ci.cancel();
        }
    }
}
