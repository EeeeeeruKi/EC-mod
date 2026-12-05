package com.eeeeeeruki.minecrafttweak.compat;

import com.eeeeeeruki.minecrafttweak.legacy.Component;
import net.minecraft.entity.player.EntityPlayer;

/**
 * サーバーから送る文の道具（1.12.2 版）。
 * 相手にこのmodがなくても読めるように、代わりの文（fallback）をそのまま使う。
 */
public final class Texts {
    private Texts() {
    }

    public static Component translatableWithFallback(String key, String fallback, Object... args) {
        Object[] plain = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            plain[i] = args[i] instanceof Component ? ((Component) args[i]).getString() : args[i];
        }
        return Component.literal(String.format(fallback, plain));
    }

    public static void sendSystem(EntityPlayer player, Component message) {
        player.sendMessage(message.toVanilla());
    }
}
