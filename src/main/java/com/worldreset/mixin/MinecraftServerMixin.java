package com.worldreset.mixin;

import com.worldreset.WorldResetManager;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
public class MinecraftServerMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void worldreset$onServerTick(BooleanSupplier shouldKeepTicking, CallbackInfo ci) {
        WorldResetManager.onServerTick((MinecraftServer) (Object) this);
    }

    @Inject(method = "shutdown", at = @At("HEAD"))
    private void worldreset$onServerShutdown(CallbackInfo ci) {
        WorldResetManager.onServerStopping((MinecraftServer) (Object) this);
    }
}
