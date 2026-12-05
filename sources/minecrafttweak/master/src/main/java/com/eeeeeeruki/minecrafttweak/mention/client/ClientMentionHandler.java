//#file-if MENTION
package com.eeeeeeruki.minecrafttweak.mention.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

public final class ClientMentionHandler {
    private static final long SOUND_INTERVAL_MS = 300;
    private static long lastSound = 0;

    private ClientMentionHandler() {}

    public static void onMention(String sender, String message, int kind) {

        if (!com.eeeeeeruki.minecrafttweak.feature.client.MentionFeature.on()) return; // minEcraft twEEk: 機能がオフなら何もしない
        Minecraft mc = Minecraft.getInstance();

        // ゲーム内でも「ポーン」と鳴らす（まとめて届いた時に重ならないように少し間をあける）
        long now = System.currentTimeMillis();
        if (com.eeeeeeruki.minecrafttweak.feature.client.MentionFeature.option(com.eeeeeeruki.minecrafttweak.feature.client.MentionFeature.INSTANCE.sound) && now - lastSound > SOUND_INTERVAL_MS) {
            lastSound = now;
            try {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.6F));
            } catch (Throwable ignored) {
            }
        }

        // ゲームを見ている時は、音と色付きのチャットだけにする
        if (mc.isWindowActive() || !com.eeeeeeruki.minecrafttweak.feature.client.MentionFeature.option(com.eeeeeeruki.minecrafttweak.feature.client.MentionFeature.INSTANCE.desktopNotify)) return;

        try {
            // タスクバーのアイコンを点滅させる
            GLFW.glfwRequestWindowAttention(mc.getWindow().getWindow());
        } catch (Throwable ignored) {
        }

        String key = switch (kind) {
            case 1 -> "minecrafttweak.mention.notify.op";
            case 2 -> "minecrafttweak.mention.notify.everyone";
            case 3 -> "minecrafttweak.mention.notify.reply";
            default -> "minecrafttweak.mention.notify.player";
        };
        String title = I18n.get(key, sender);
        String body = ChatFormatting.stripFormatting(message);
        WindowsNotifier.show(title, body == null ? "" : body);
    }
}
