package com.elongatedorange.ophone.mod.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Invoker("shouldSetOnIngameFocus")
    boolean ophone$shouldSetOnIngameFocus();

    @Accessor("isDown")
    boolean ophone$rawDown();
}
