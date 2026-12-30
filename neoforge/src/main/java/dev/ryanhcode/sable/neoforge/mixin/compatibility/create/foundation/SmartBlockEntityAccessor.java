package dev.ryanhcode.sable.neoforge.mixin.compatibility.create.foundation;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SmartBlockEntity.class)
public interface SmartBlockEntityAccessor {

    @Accessor("initialized")
    boolean isInitialized();

}
