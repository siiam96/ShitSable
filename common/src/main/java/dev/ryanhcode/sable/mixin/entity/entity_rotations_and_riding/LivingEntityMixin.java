package dev.ryanhcode.sable.mixin.entity.entity_rotations_and_riding;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.api.math.OrientedBoundingBox3d;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin extends Entity{

    @Shadow protected abstract float getJumpPower();

    public LivingEntityMixin(final EntityType<?> entityType, final Level level) {
        super(entityType, level);
    }

    @Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
    public void sable$jumpFromGround(final CallbackInfo ci) {
        final Quaterniondc orientation = EntitySubLevelUtil.getCustomEntityOrientation(this, 1.0f);
        if (orientation == null) return;

        final float power = this.getJumpPower();
        if (!(power <= 1.0E-5F)) {
            final Vector3d deltaMovement = JOMLConversion.toJOML(this.getDeltaMovement());
            final Vector3d up = orientation.transform(OrientedBoundingBox3d.UP, new Vector3d());
            deltaMovement.fma(-up.dot(deltaMovement), up).fma(power, up);
            this.setDeltaMovement(deltaMovement.x, deltaMovement.y, deltaMovement.z);

            if (this.isSprinting()) {
                final float yRot = this.getYRot() * (float) (Math.PI / 180.0);
                final Vec3 horizontalImpulse = new Vec3((double) (-Mth.sin(yRot)) * 0.2, 0.0, (double) Mth.cos(yRot) * 0.2);
                this.addDeltaMovement(JOMLConversion.toMojang(orientation.transform(JOMLConversion.toJOML(horizontalImpulse))));
            }

            this.hasImpulse = true;
        }

        ci.cancel();
    }

    @WrapOperation(method = "dismountVehicle", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;dismountTo(DDD)V"))
    public void sable$onDismountVehicle(final LivingEntity instance, final double x, final double y, final double z, final Operation<Void> original, @Local(argsOnly = true) final Entity vehicle) {
        final Vec3 dismountPosition = new Vec3(x, y, z);
        if (!dev.ryanhcode.sable.util.PlotPositionGuard.isInsidePlotBounds(instance.level(), dismountPosition)) {
            original.call(instance, x, y, z);
            return;
        }

        Vec3 safe = dev.ryanhcode.sable.util.PlotPositionGuard.resolveOutOfPlot(instance.level(), dismountPosition, instance);
        if (!dev.ryanhcode.sable.util.PlotPositionGuard.isFinite(safe)) {
            final Vec3 vehicleWorld = dev.ryanhcode.sable.util.PlotPositionGuard.projectOutOfPlot(vehicle.level(), vehicle.position());
            safe = vehicleWorld != null ? vehicleWorld : instance.position();
        }
        original.call(instance, safe.x, safe.y, safe.z);
    }

    @Redirect(method = "dismountVehicle", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(DD)D"))
    public double sable$maxAltitude(final double a, final double b, @Local(argsOnly = true) final Entity vehicle) {
        final Vec3 vehiclePos = vehicle.position();
        if (dev.ryanhcode.sable.util.PlotPositionGuard.isInsidePlotBounds(vehicle.level(), vehiclePos)) {
            final Vec3 projected = dev.ryanhcode.sable.util.PlotPositionGuard.projectOutOfPlot(vehicle.level(), vehiclePos);
            final double vehicleY = projected != null ? projected.y : this.getY();
            return Math.max(this.getY(), vehicleY);
        }
        return Math.max(a, b);
    }

}
