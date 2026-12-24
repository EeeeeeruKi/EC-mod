//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderType.CompositeState.class)
public interface AfkRenderStateAccess {
    @Accessor("textureState")
    RenderStateShard.EmptyTextureStateShard minecrafttweak$texture();
}
