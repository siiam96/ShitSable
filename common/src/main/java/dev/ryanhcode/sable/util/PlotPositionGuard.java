package dev.ryanhcode.sable.util;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Players and other kickable entities must never live in plot space. Sometimes a vehicle passenger position,
 * a stale save or a plot-space teleport leaves them at the raw ~20M plot coordinates.
 */
public final class PlotPositionGuard {

    private static final Map<UUID, Vec3> LAST_SAFE_WORLD_POS = new ConcurrentHashMap<>();

    private PlotPositionGuard() {
    }

    public static boolean isFinite(final @Nullable Vec3 pos) {
        return pos != null
                && Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z);
    }

    public static boolean isInsidePlotBounds(final Level level, final @Nullable Vec3 pos) {
        if (!isFinite(pos)) {
            return false;
        }
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        return container != null
                && container.inBounds(Mth.floor(pos.x) >> 4, Mth.floor(pos.z) >> 4);
    }

    /**
     * @return the world-space position if {@code pos} lies inside a loaded sub-level plot, otherwise null
     */
    public static @Nullable Vec3 projectOutOfPlot(final Level level, final @Nullable Vec3 pos) {
        if (!isInsidePlotBounds(level, pos)) {
            return null;
        }
        final SubLevel subLevel = Sable.HELPER.getContaining(level, pos);
        if (subLevel == null) {
            return null;
        }
        final Vec3 projected = subLevel.logicalPose().transformPosition(pos);
        return isFinite(projected) ? projected : null;
    }

    public static void rememberWorldPos(final Entity entity, final @Nullable Vec3 pos) {
        if (entity instanceof final ServerPlayer player && isFinite(pos) && !isInsidePlotBounds(entity.level(), pos)) {
            LAST_SAFE_WORLD_POS.put(player.getUUID(), pos);
        }
    }

    public static @Nullable Vec3 lastSafeWorldPos(final ServerPlayer player) {
        return LAST_SAFE_WORLD_POS.get(player.getUUID());
    }

    public static Vec3 resolveOutOfPlot(final Level level, final Vec3 pos, final @Nullable Entity entity) {
        final Vec3 projected = projectOutOfPlot(level, pos);
        if (projected != null) {
            return projected;
        }
        if (entity instanceof final ServerPlayer player) {
            final Vec3 lastSafe = LAST_SAFE_WORLD_POS.get(player.getUUID());
            if (isFinite(lastSafe)) {
                return lastSafe;
            }
        }
        if (level instanceof final ServerLevel serverLevel) {
            final BlockPos spawn = serverLevel.getSharedSpawnPos();
            return new Vec3(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
        }
        return pos;
    }
}
