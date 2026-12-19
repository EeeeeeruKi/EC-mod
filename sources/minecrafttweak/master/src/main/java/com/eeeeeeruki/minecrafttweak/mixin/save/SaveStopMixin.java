//#file-if SAVESCREEN
package com.eeeeeeruki.minecrafttweak.mixin.save;

import com.eeeeeeruki.minecrafttweak.client.save.SaveWatch;
import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.BooleanSupplier;

/** ワールドの保存画面: 強制終了したら、サーバーのスレッドで「終わるまで待つ」をやめる。 */
@Mixin(BlockableEventLoop.class)
public abstract class SaveStopMixin {
    @ModifyVariable(method = "managedBlock", at = @At("HEAD"), argsOnly = true)
    private BooleanSupplier minecrafttweak$stopWaiting(BooleanSupplier done) {
        return SaveWatch.wrapBlock(done);
    }
}
