package dev.ryanhcode.sable.neoforge.mixin.compatibility.create.foundation;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntityTicker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Create's SmartBlockEntity initializes on its first client tick. When a chunk was just dropped by the client cache
 * (e.g. after a teleport/respawn), its block entity ticker can survive for a tick while Level#getBlockState already
 * answers from EmptyLevelChunk (void_air). ChuteBlockEntity#onAdded then calls refreshBlockState and throws
 * "Invalid block entity create:chute ... got Block{minecraft:void_air}" (Create issue #9104).
 *
 * Skip the first tick until the real chunk is back; initialized stays false, so the block entity boots normally later.
 */
@Mixin(SmartBlockEntityTicker.class)
public class SmartBlockEntityTickerMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void sable$skipUninitializedTickOnEmptyChunk(final Level level, final BlockPos pos, final BlockState state,
                                                        final BlockEntity blockEntity, final CallbackInfo ci) {
        if (level.isClientSide() && blockEntity instanceof SmartBlockEntity smartBlockEntity
                && !((SmartBlockEntityAccessor) smartBlockEntity).isInitialized()
                && level.getChunk(pos.getX() >> 4, pos.getZ() >> 4) instanceof EmptyLevelChunk) {
            ci.cancel();
        }
    }
}
