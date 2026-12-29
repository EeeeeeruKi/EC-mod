package com.eeeeeeruki.callai.client;

import com.eeeeeeruki.callai.CallAI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.multiplayer.ServerData;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * 「このサーバーに、自分の画面を撮らせていいか」の許可。このPCの config/callai-client-allowed.txt に、許可したサーバーを保存します。
 * サーバーの設定に関係なく、許可するまで画面は撮りません（1人用のワールドは、自分のPCの中なので聞きません）。
 */
public final class ScreenConsent {
    private static Set<String> allowed;
    /** 今回の起動の間に「許可しない」と答えたサーバー（何度も聞かない） */
    private static final Set<String> refused = new HashSet<>();

    private ScreenConsent() {}

    private static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("callai-client-allowed.txt");
    }

    private static String server() {
        ServerData d = Minecraft.getInstance().getCurrentServer();
        return d == null || d.ip == null || d.ip.isBlank() ? "(unknown)" : d.ip.trim().toLowerCase(Locale.ROOT);
    }

    private static Set<String> load() {
        if (allowed != null) return allowed;
        allowed = new TreeSet<>();
        try {
            if (Files.exists(file())) {
                for (String l : Files.readAllLines(file(), StandardCharsets.UTF_8)) if (!l.isBlank()) allowed.add(l.trim());
            }
        } catch (Exception e) {
            CallAI.LOGGER.warn("[Call AI] 画面の許可を読めませんでした: {}", e.toString());
        }
        return allowed;
    }

    public static boolean allowed() {
        return Minecraft.getInstance().hasSingleplayerServer() || load().contains(server());
    }

    public static void set(boolean on) {
        if (on) {
            load().add(server());
            refused.remove(server());
        } else {
            load().remove(server());
        }
        try {
            Files.createDirectories(file().getParent());
            Files.write(file(), load(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            CallAI.LOGGER.warn("[Call AI] 画面の許可を保存できませんでした: {}", e.toString());
        }
    }

    /** まだ許可していないサーバーから頼まれた時に、本人に聞きます */
    static void ask() {
        Minecraft mc = Minecraft.getInstance();
        String now = server();
        if (mc.player == null || mc.screen != null || refused.contains(now)) return;
        // 答えるまでは「許可しない」扱い（閉じられても何度も出さない）
        refused.add(now);
        mc.setScreen(new ConfirmScreen(yes -> {
            if (yes) set(true);
            mc.setScreen(null);
        }, new net.minecraft.network.chat.TextComponent("このサーバーに、画面を撮ることを許可しますか？"),
                new net.minecraft.network.chat.TextComponent("「" + now + "」が、AIに見せるために、あなたの今の画面を撮ろうとしています。許可すると、次に話しかけた時から画面が送られます。Call AI の設定画面で、いつでもやめられます。")));
    }
}
