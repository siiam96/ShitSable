package dev.ryanhcode.sable.mixin.entity.entities_stick_sublevels.player;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.mixinterface.entity.entities_stick_sublevels.player.ServerboundMovePlayerPacketExtension;
import dev.ryanhcode.sable.util.PlotPositionGuard;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicLong;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {

    @Shadow
    public ServerPlayer player;

    @Shadow
    public abstract void teleport(double x, double y, double z, float yRot, float xRot);

    @Unique
    private static final AtomicLong sable$LAST_TICK_REPAIR_WARN_MS = new AtomicLong();

    @Inject(method = "tick", at = @At("HEAD"))
    public void sable$guardPlayerPlotSpace(final CallbackInfo ci) {
        if (this.player == null) {
            return;
        }
        final Vec3 pos = this.player.position();
        if (!PlotPositionGuard.isInsidePlotBounds(this.player.level(), pos)) {
            PlotPositionGuard.rememberWorldPos(this.player, pos);
            return;
        }
        final Vec3 safe = PlotPositionGuard.resolveOutOfPlot(this.player.level(), pos, this.player);
        if (!PlotPositionGuard.isFinite(safe)) {
            return;
        }
        this.player.absMoveTo(safe.x, safe.y, safe.z, this.player.getYRot(), this.player.getXRot());
        this.teleport(safe.x, safe.y, safe.z, this.player.getYRot(), this.player.getXRot());
        PlotPositionGuard.rememberWorldPos(this.player, safe);
        final long now = System.currentTimeMillis();
        final long last = sable$LAST_TICK_REPAIR_WARN_MS.get();
        if (now - last >= 5_000L && sable$LAST_TICK_REPAIR_WARN_MS.compareAndSet(last, now)) {
            Sable.LOGGER.warn("Projected player {} out of sub-level plot space {} -> {}",
                    this.player.getGameProfile().getName(), pos, safe);
        }
    }

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V", shift = At.Shift.AFTER))
    public void handleMovePlayer(final ServerboundMovePlayerPacket packet, final CallbackInfo ci) {
        ((ServerboundMovePlayerPacketExtension) packet).sable$handle(this.player);
    }

    /**
     * FIXME: Don't just disable this check to handle sub-level freezing
     */
    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isChangingDimension()Z"))
    private boolean sable$disableMovedTooQuicklyCheck(final ServerPlayer instance, final Operation<Boolean> original) {
        if (Sable.HELPER.getTrackingSubLevel(instance) != null) {
            return true;
        }

        return original.call(instance);
    }

}
