//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.mixin.compat;

import com.eeeeeeruki.minecrafttweak.client.CaramelX11Probe;
import com.sun.jna.Library;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * caramelChat の修正: X11 用のネイティブ部品を読み込むところで、XIM が使えないなら何もしない部品にする。
 * caramelChat はコンパイルのときには使わない（入っていなければこの mixin は使われない）。
 */
@Pseudo
@Mixin(targets = "moe.caramel.chat.driver.arch.x11.X11Controller", remap = false)
public abstract class CaramelX11ControllerMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/sun/jna/Native;load(Ljava/lang/String;Ljava/lang/Class;)Lcom/sun/jna/Library;", remap = false),
            require = 0, remap = false)
    private Library minecrafttweak$loadDriver(String path, Class<Library> type) {
        return CaramelX11Probe.load(path, type);
    }
}
