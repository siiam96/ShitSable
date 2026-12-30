package dev.ryanhcode.sable.util;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * A {@link LevelEntityGetter} that delegates all calls to a child, taking into account sub-levels and their plots
 *
 * @param <T>
 */
public class SubLevelInclusiveLevelEntityGetter<T extends EntityAccess> implements LevelEntityGetter<T> {
    public static final int MAX_GET_SIDE_LENGTH = 100_000;
    private static final long WARN_INTERVAL_MS = 30_000L;
    private static final AtomicLong LAST_WARN_MS = new AtomicLong();
    private static final AtomicInteger SUPPRESSED_WARNS = new AtomicInteger();

    private final Level level;
    private final LevelEntityGetter<T> delegate;

    public SubLevelInclusiveLevelEntityGetter(final Level level, final LevelEntityGetter<T> delegate) {
        this.level = level;
        this.delegate = delegate;
    }

    /**
     * Queries with an oversized AABB used to spam the log (with a full stack trace) on every entity lookup.
     * Keep the protection, but warn at most once per 30 seconds and without a stack trace.
     */
    private static void warnOversized(final AABB aabb) {
        final long now = System.currentTimeMillis();
        final long last = LAST_WARN_MS.get();
        if (now - last < WARN_INTERVAL_MS || !LAST_WARN_MS.compareAndSet(last, now)) {
            SUPPRESSED_WARNS.incrementAndGet();
            return;
        }

        final int suppressed = SUPPRESSED_WARNS.getAndSet(0);
        final double side = aabb == null ? -1.0 : aabb.getSize();
        Sable.LOGGER.warn("Ignoring oversized entity query (side={}): {}{}", side, aabb,
                suppressed > 0 ? " (" + suppressed + " similar suppressed)" : "");
    }

    private static boolean isOversized(final AABB aabb) {
        return aabb == null || !(aabb.getSize() <= MAX_GET_SIDE_LENGTH);
    }

    private static boolean isSane(final AABB aabb) {
        if (aabb == null || isOversized(aabb)) {
            return false;
        }

        return Double.isFinite(aabb.minX) && Double.isFinite(aabb.minY) && Double.isFinite(aabb.minZ)
                && Double.isFinite(aabb.maxX) && Double.isFinite(aabb.maxY) && Double.isFinite(aabb.maxZ);
    }

    @Override
    public @Nullable T get(final int i) {
        return this.delegate.get(i);
    }

    @Override
    public @Nullable T get(final UUID uUID) {
        return this.delegate.get(uUID);
    }

    @Override
    public @NotNull Iterable<T> getAll() {
        return this.delegate.getAll();
    }

    @Override
    public <U extends T> void get(final EntityTypeTest<T, U> entityTypeTest, final AbortableIterationConsumer<U> abortableIterationConsumer) {
        this.delegate.get(entityTypeTest, abortableIterationConsumer);
    }

    @Override
    public void get(final AABB aABB, final Consumer<T> consumer) {
        if (isOversized(aABB)) {
            warnOversized(aABB);
            return;
        }

        final AABB originalQuery = aABB;
        final BoundingBox3d originalBounds = new BoundingBox3d(originalQuery);
        final Matrix4d bakedMatrix = new Matrix4d();

        final SubLevel containingSubLevel = Sable.HELPER.getContaining(this.level, originalQuery.getCenter());
        this.delegate.get(originalQuery, consumer);

        BoundingBox3d queryBounds = originalBounds;
        if (containingSubLevel != null) {
            final BoundingBox3d transformed = new BoundingBox3d();
            final AABB transformedAabb = originalBounds.transform(containingSubLevel.logicalPose(), transformed).toMojang();
            if (isSane(transformedAabb)) {
                this.delegate.get(transformedAabb, consumer);
            }
            queryBounds = transformed;
        }

        final Iterable<SubLevel> intersecting = Sable.HELPER.getAllIntersecting(this.level, queryBounds);

        for (final SubLevel otherSubLevel : intersecting) {
            if (otherSubLevel == containingSubLevel) {
                continue;
            }

            final BoundingBox3d local = new BoundingBox3d();
            final AABB localBounds = queryBounds.transformInverse(otherSubLevel.logicalPose(), bakedMatrix, local).toMojang();
            if (isSane(localBounds)) {
                this.delegate.get(localBounds, consumer);
            }
        }
    }

    @Override
    public <U extends T> void get(final @NotNull EntityTypeTest<T, U> entityTypeTest, final AABB aABB, final AbortableIterationConsumer<U> abortableIterationConsumer) {
        if (isOversized(aABB)) {
            warnOversized(aABB);
            return;
        }

        final AABB originalQuery = aABB;
        final BoundingBox3d originalBounds = new BoundingBox3d(originalQuery);
        final Matrix4d bakedMatrix = new Matrix4d();

        final SubLevel containingSubLevel = Sable.HELPER.getContaining(this.level, originalQuery.getCenter());
        this.delegate.get(entityTypeTest, originalQuery, abortableIterationConsumer);

        BoundingBox3d queryBounds = originalBounds;
        if (containingSubLevel != null) {
            final BoundingBox3d transformed = new BoundingBox3d();
            final AABB transformedAabb = originalBounds.transform(containingSubLevel.logicalPose(), transformed).toMojang();
            if (isSane(transformedAabb)) {
                this.delegate.get(entityTypeTest, transformedAabb, abortableIterationConsumer);
            }
            queryBounds = transformed;
        }

        final Iterable<SubLevel> intersecting = Sable.HELPER.getAllIntersecting(this.level, queryBounds);

        for (final SubLevel otherSubLevel : intersecting) {
            if (otherSubLevel == containingSubLevel) {
                continue;
            }

            final BoundingBox3d local = new BoundingBox3d();
            final AABB localBounds = queryBounds.transformInverse(otherSubLevel.logicalPose(), bakedMatrix, local).toMojang();
            if (isSane(localBounds)) {
                this.delegate.get(entityTypeTest, localBounds, abortableIterationConsumer);
            }
        }
    }

    public void getIgnoringSubLevels(final AABB aABB, final Consumer<T> consumer) {
        this.delegate.get(aABB, consumer);
    }

    public <U extends T> void getIgnoringSubLevels(final EntityTypeTest<T, U> entityTypeTest, final AABB aABB, final AbortableIterationConsumer<U> abortableIterationConsumer) {
        this.delegate.get(entityTypeTest, aABB, abortableIterationConsumer);
    }
}
