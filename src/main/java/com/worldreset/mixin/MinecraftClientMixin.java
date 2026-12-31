package com.worldreset.mixin;

import com.worldreset.WorldResetClient;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void worldreset$onClientTick(CallbackInfo ci) {
        WorldResetClient.onClientTick((MinecraftClient) (Object) this);
    }
}
