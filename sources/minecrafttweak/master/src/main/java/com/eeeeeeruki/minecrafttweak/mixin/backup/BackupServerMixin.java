//#file-if FTBB
package com.eeeeeeruki.minecrafttweak.mixin.backup;

import com.eeeeeeruki.minecrafttweak.server.backup.BackupManager;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** FTB Backups 2 のバックアップ: サーバーを覚える／止まってワールドを閉じたあとに、決めておいたバックアップに入れかえる。 */
@Mixin(MinecraftServer.class)
public abstract class BackupServerMixin {
    @Inject(method = "loadLevel", at = @At("HEAD"))
    private void minecrafttweak$backupStart(CallbackInfo ci) {
        BackupManager.onServerStarting((MinecraftServer) (Object) this);
    }

    @Inject(method = "stopServer", at = @At("TAIL"))
    private void minecrafttweak$backupStopped(CallbackInfo ci) {
        BackupManager.onServerStopped((MinecraftServer) (Object) this);
    }
}
