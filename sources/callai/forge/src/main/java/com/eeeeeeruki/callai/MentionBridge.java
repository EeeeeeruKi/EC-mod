package com.eeeeeeruki.callai;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;

/**
 * Mention Mod か minEcraft twEEk（メンション機能）が入っていれば、「Geminiが考え中」「Geminiが返信中」を出してもらいます。
 */
final class MentionBridge {
    static final int IDLE = 0;
    static final int THINKING = 1;
    static final int REPLYING = 2;

    private static boolean checked;
    private static Method setStatus;

    private MentionBridge() {}

    static boolean available() {
        if (!checked) {
            checked = true;
            if (ModList.get().isLoaded("mentionmod")) {
                setStatus = find("com.eeeeeeruki.mentionmod.api.AiStatusApi");
            }
            if (setStatus == null && ModList.get().isLoaded("minecrafttweak")) {
                setStatus = find("com.eeeeeeruki.minecrafttweak.mention.api.AiStatusApi");
            }
        }
        return setStatus != null;
    }

    private static Method find(String className) {
        try {
            return Class.forName(className).getMethod("setStatus", ServerPlayer.class, String.class, int.class);
        } catch (Throwable t) {
            return null; // その版の twEEk にメンション機能が無いときなど
        }
    }

    static void setStatus(ServerPlayer player, String botName, int status) {
        if (player == null || !available()) return;
        try {
            setStatus.invoke(null, player, botName, status);
        } catch (Throwable ignored) {
        }
    }
}
