package dev.ryanhcode.sable.util;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Players and other kickable entities must never live in plot space. Sometimes a vehicle passenger position,
 * a stale save or a plot-space packet leaves them at the raw ~20M plot coordinates.
 */
public final class PlotPositionGuard {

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
}
