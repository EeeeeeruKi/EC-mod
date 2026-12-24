//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.client.renderer.RenderType$CompositeRenderType")
public interface AfkRenderTypeAccess {
    @Accessor("state")
    RenderType.CompositeState minecrafttweak$state();
}
