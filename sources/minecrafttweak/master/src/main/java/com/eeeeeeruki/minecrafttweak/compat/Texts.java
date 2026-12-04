//#file-if MC<11904
package com.eeeeeeruki.minecrafttweak.compat;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * 1.19.4 より前の版のための、Component.translatableWithFallback の代わり。
 * サーバーから送る文で、相手にこのmodがなくても読めるように、代わりの文（fallback）をそのまま使う。
 */
public final class Texts {
    private Texts() {
    }

    public static MutableComponent translatableWithFallback(String key, String fallback, Object... args) {
        Object[] plain = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            plain[i] = args[i] instanceof Component c ? c.getString() : args[i];
        }
        return Component.literal(String.format(fallback, plain));
    }
//#if MC<11900

    /** 1.19 より前の版のための、Player.sendSystemMessage の代わり。 */
    public static void sendSystem(net.minecraft.world.entity.player.Player player, Component message) {
        player.sendMessage(message, net.minecraft.Util.NIL_UUID);
    }
//#endif
}
