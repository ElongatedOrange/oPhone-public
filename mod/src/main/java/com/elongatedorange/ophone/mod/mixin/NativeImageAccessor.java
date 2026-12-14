package com.elongatedorange.ophone.mod.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.channels.WritableByteChannel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(NativeImage.class)
public interface NativeImageAccessor {
    @Invoker("writeToChannel")
    boolean ophone$writeToChannel(WritableByteChannel output) throws IOException;
}
