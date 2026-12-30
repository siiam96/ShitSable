package dev.ryanhcode.sable.mixin.entity.entity_rotations_and_riding;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.util.PlotPositionGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicLong;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin extends Player {

    @Shadow public ServerGamePacketListenerImpl connection;

    @Unique
    @Nullable
    private Vec3 sable$lastSafeWorldPos;

    @Unique
    private static final AtomicLong sable$LAST_RIDE_WARN_MS = new AtomicLong();

    public ServerPlayerMixin(final Level level, final BlockPos blockPos, final float f, final GameProfile gameProfile) {
        super(level, blockPos, f, gameProfile);
    }

    @Unique
    private @Nullable Vec3 sable$resolvePlayerPlotPosition(final Vec3 plotPos) {
        final Vec3 projected = PlotPositionGuard.projectOutOfPlot(this.level(), plotPos);
        if (projected != null) {
            return projected;
        }
        if (PlotPositionGuard.isFinite(this.sable$lastSafeWorldPos)) {
            return this.sable$lastSafeWorldPos;
        }
        final ServerPlayer self = (ServerPlayer) (Object) this;
        final ServerLevel level = self.serverLevel();
        final BlockPos spawn = level.getSharedSpawnPos();
        return new Vec3(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void sable$guardPlotPosition(final CallbackInfo ci) {
        final Vec3 pos = this.position();
        if (!PlotPositionGuard.isInsidePlotBounds(this.level(), pos)) {
            if (PlotPositionGuard.isFinite(pos)) {
                this.sable$lastSafeWorldPos = pos;
            }
            return;
        }

        final Vec3 resolved = this.sable$resolvePlayerPlotPosition(pos);
        if (resolved == null) {
            return;
        }
        this.setPos(resolved.x, resolved.y, resolved.z);
        this.sable$lastSafeWorldPos = resolved;
        final ServerPlayer self = (ServerPlayer) (Object) this;
        if (this.connection != null) {
            this.connection.teleport(resolved.x, resolved.y, resolved.z, this.getYRot(), this.getXRot());
        }
        Sable.LOGGER.warn("Projected player {} out of sub-level plot space {} -> {}",
                self.getGameProfile().getName(), pos, resolved);
    }

    @Inject(method = "rideTick", at = @At("TAIL"))
    private void sable$guardPlotPositionWhileRiding(final CallbackInfo ci) {
        final Vec3 pos = this.position();
        if (!PlotPositionGuard.isInsidePlotBounds(this.level(), pos)) {
            if (PlotPositionGuard.isFinite(pos)) {
                this.sable$lastSafeWorldPos = pos;
            }
            return;
        }

        final Vec3 resolved = this.sable$resolvePlayerPlotPosition(pos);
        if (resolved == null) {
            return;
        }
        this.setPos(resolved.x, resolved.y, resolved.z);
        this.sable$lastSafeWorldPos = resolved;

        final long now = System.currentTimeMillis();
        final long last = sable$LAST_RIDE_WARN_MS.get();
        if (now - last >= 10_000L && sable$LAST_RIDE_WARN_MS.compareAndSet(last, now)) {
            final ServerPlayer self = (ServerPlayer) (Object) this;
            Sable.LOGGER.warn("Pulled riding player {} out of sub-level plot space {} -> {}",
                    self.getGameProfile().getName(), pos, resolved);
        }
    }

    @WrapOperation(method = "startRiding", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;teleport(DDDFF)V"))
    private void sable$adjustTeleportPacket(final ServerGamePacketListenerImpl instance, final double x, final double y, final double z, final float rot1, final float rot2, final Operation<Void> original) {
        final Vec3 requested = new Vec3(x, y, z);
        Vec3 target = requested;
        if (PlotPositionGuard.isInsidePlotBounds(this.level(), requested)) {
            final Vec3 resolved = this.sable$resolvePlayerPlotPosition(requested);
            if (resolved != null) {
                target = resolved;
            }
        }
        if (!PlotPositionGuard.isFinite(target)) {
            target = this.sable$resolvePlayerPlotPosition(requested);
        }
        if (target == null) {
            original.call(instance, x, y, z, rot1, rot2);
            return;
        }
        this.sable$lastSafeWorldPos = target;
        original.call(instance, target.x, target.y, target.z, rot1, rot2);
    }
}
