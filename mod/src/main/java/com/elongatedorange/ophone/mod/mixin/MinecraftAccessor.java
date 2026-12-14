package com.elongatedorange.ophone.mod.mixin;

import com.mojang.authlib.minecraft.UserApiService.UserProperties;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Accessor("allowsChat")
    boolean ophone$allowsChat();

    @Accessor("userPropertiesFuture")
    CompletableFuture<UserProperties> ophone$userPropertiesFuture();

    @Invoker("userProperties")
    UserProperties ophone$userProperties();
}
