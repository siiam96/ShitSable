package dev.ryanhcode.sable.mixin.tracking_points;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.tracking_points.SubLevelTrackingPointSavedData;
import dev.ryanhcode.sable.util.PlotPositionGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityMixin {

    @Shadow private Level level;

    @Shadow public abstract void setPosRaw(double d, double e, double f);

    @Inject(method = "load", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;setPosRaw(DDD)V", shift = At.Shift.AFTER))
    private void sable$load(final CompoundTag compoundTag, final CallbackInfo ci) {
        boolean appliedLoginPoint = false;

        if (compoundTag.contains("LoginPoint")) {
            final SubLevelTrackingPointSavedData data = SubLevelTrackingPointSavedData.getOrLoad((ServerLevel) this.level);
            final SubLevelTrackingPointSavedData.TakenLoginPoint point = data.take(compoundTag.getUUID("LoginPoint"), true);

            if (point != null) {
                final Vector3dc position = point.position();
                final ServerLevel serverLevel = (ServerLevel) this.level;
                final SubLevelContainer container = SubLevelContainer.getContainer(serverLevel);
                if (!Double.isFinite(position.x()) || !Double.isFinite(position.y()) || !Double.isFinite(position.z())
                        || (container != null && container.inBounds(Mth.floor(position.x()) >> 4, Mth.floor(position.z()) >> 4))) {
                    Sable.LOGGER.warn("Ignoring saved login point at {} because it lands inside plot coordinates (upstream #1733)", position);
                } else {
                    this.setPosRaw(position.x(), position.y(), position.z());
                    appliedLoginPoint = true;

                    if (point.subLevelId() != null && this instanceof final PlayerFreezeExtension extension) {
                        extension.sable$freezeTo(point.subLevelId(), point.localAnchor().add(0.0, 0.2, 0.0));
                    }

                    // kick them out of vehicle
                    compoundTag.remove("RootVehicle");
                }
            }
        }

        if (!appliedLoginPoint && this.level instanceof final ServerLevel serverLevel) {
            final Entity self = (Entity) (Object) this;
            if (EntitySubLevelUtil.shouldKick(self)) {
                final Vec3 rawPos = self.position();
                if (PlotPositionGuard.isInsidePlotBounds(serverLevel, rawPos)) {
                    Vec3 safe = PlotPositionGuard.projectOutOfPlot(serverLevel, rawPos);
                    if (safe == null) {
                        final BlockPos spawn = serverLevel.getSharedSpawnPos();
                        safe = new Vec3(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
                    }
                    Sable.LOGGER.warn("Ignoring saved plot-space position {} for {}; moving to {}",
                            rawPos, self.getName().getString(), safe);
                    this.setPosRaw(safe.x, safe.y, safe.z);
                }
            }
        }
    }
}
