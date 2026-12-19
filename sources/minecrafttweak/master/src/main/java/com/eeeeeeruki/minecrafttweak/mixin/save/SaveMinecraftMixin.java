//#file-if SAVESCREEN
package com.eeeeeeruki.minecrafttweak.mixin.save;

import com.eeeeeeruki.minecrafttweak.client.save.SaveWatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ワールドの保存画面: シングルプレイから抜けるとき、保存を待つ画面を差しかえ、強制終了で待つのをやめる。 */
@Mixin(Minecraft.class)
public abstract class SaveMinecraftMixin {
    @Shadow
    @Nullable
    private IntegratedServer singleplayerServer;

    @ModifyVariable(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("HEAD"), argsOnly = true)
    private Screen minecrafttweak$saveScreen(Screen next) {
        return SaveWatch.begin(singleplayerServer, next);
    }

    @Redirect(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;isShutdown()Z"))
    private boolean minecrafttweak$forceQuit(IntegratedServer server) {
        return server.isShutdown() || SaveWatch.forced();
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("RETURN"))
    private void minecrafttweak$saveEnd(Screen next, boolean keepResourcePacks, CallbackInfo ci) {
        SaveWatch.end();
    }
}
