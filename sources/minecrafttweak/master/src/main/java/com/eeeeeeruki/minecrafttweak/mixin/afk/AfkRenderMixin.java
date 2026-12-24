//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import com.eeeeeeruki.minecrafttweak.client.afk.AfkFade;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** AFKモードの人を、防具や手に持ったものごと半透明に描く。 */
@Mixin(EntityRenderDispatcher.class)
public abstract class AfkRenderMixin {
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
    private MultiBufferSource minecrafttweak$afkFade(MultiBufferSource buffers, Entity entity) {
        return AfkFade.wrap(entity, buffers);
    }
}
