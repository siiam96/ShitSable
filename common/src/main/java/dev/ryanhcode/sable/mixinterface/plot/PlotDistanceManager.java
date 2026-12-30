package dev.ryanhcode.sable.mixinterface.plot;

import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/**
 * Gives Sable's distance-manager mixin access to the level whose plots it must protect.
 */
public interface PlotDistanceManager {

    void sable$setLevel(@Nullable ServerLevel level);

    @Nullable
    ServerLevel sable$getLevel();
}
