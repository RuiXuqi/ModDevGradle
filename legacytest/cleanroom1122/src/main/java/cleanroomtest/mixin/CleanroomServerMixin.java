package cleanroomtest.mixin;

import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class CleanroomServerMixin {
    private static boolean cleanroomtest$reported;

    @Shadow
    public abstract void tick();

    @Inject(method = "tick", at = @At("HEAD"))
    private void cleanroomtest$onTick(CallbackInfo callbackInfo) {
        if (!cleanroomtest$reported) {
            cleanroomtest$reported = true;
            System.out.println("CLEANROOM_MIXIN_SMOKE_OK");
        }
    }
}
