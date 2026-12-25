//#file-if EASYSET
package com.eeeeeeruki.minecrafttweak.mixin.easy;

import net.minecraft.server.dedicated.Settings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Properties;

@Mixin(Settings.class)
public interface EasySettingsAccess {
    @Invoker("cloneProperties")
    Properties minecrafttweak$copy();
}
