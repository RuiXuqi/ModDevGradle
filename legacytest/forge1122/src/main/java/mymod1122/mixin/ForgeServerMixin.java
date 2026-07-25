package mymod1122.mixin;

import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class ForgeServerMixin {
    @Shadow
    public abstract void tick();

    @Inject(method = "tick", at = @At("HEAD"))
    private void mymod1122$onTick(CallbackInfo callbackInfo) {}
}
