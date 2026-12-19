package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureOption;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.HostSettings;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.util.text.TextFormatting;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;

/**
 * OP（レベル3以上）が、設定画面からサーバーの twEEk の設定を変える（サーバー側）。
 * 届くのは {"f": 機能の id, "on": true/false} か {"f": 機能の id, "o": 設定の id, "v": 値}。
 * 変えたら、このMODが入っている全員にホストの設定を送りなおす。
 */
public final class HostEditServer {
    private HostEditServer() {
    }

    /** 設定を変えてよいのは OP レベル3以上。 */
    public static final int LEVEL = 3;

    private static boolean allowed(ServerPlayer p) {
        return p.hasPermissions(LEVEL);
    }

    private static String nameOf(ServerPlayer p) {
        return p.getGameProfile().getName();
    }

    private static Feature find(String id) {
        for (Feature f : Features.all()) {
            if (f.id().equals(id) && f.hostControlled() && f.available()) {
                return f;
            }
        }
        return null;
    }

    /** プレイヤーから「サーバーの設定を変えて」が届いた（サーバーのメインスレッド）。 */
    public static void onUpload(ServerPlayer player, byte[] data) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        if (!allowed(player)) {
            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.host_edit.no_permission").withStyle(TextFormatting.RED));
            return;
        }
        JsonObject in;
        try {
            in = new com.google.gson.JsonParser().parse(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        String id = in.has("f") ? in.get("f").getAsString() : "";
        Feature feature = find(id);
        if (feature == null) {
            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.host_edit.unknown", id).withStyle(TextFormatting.RED));
            resend(server, player);
            return;
        }
        Component name = com.eeeeeeruki.minecrafttweak.legacy.Component.translatable(feature.nameKey());
        Component shown;
        String what;
        if (in.has("o")) {
            String optionId = in.get("o").getAsString();
            FeatureOption option = null;
            for (FeatureOption o : feature.options()) {
                if (o.id().equals(optionId) && o.type() != FeatureOption.Type.STRING) {
                    option = o;
                }
            }
            if (option == null || !in.has("v")) {
                com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.host_edit.unknown", id + "." + optionId).withStyle(TextFormatting.RED));
                resend(server, player);
                return;
            }
            String raw = in.get("v").getAsString();
            if (raw.length() > 64) {
                return;
            }
            Component error = option.apply(raw);
            if (error != null) {
                com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.host_edit.error", error).withStyle(TextFormatting.RED));
                resend(server, player);
                return;
            }
            name = com.eeeeeeruki.minecrafttweak.legacy.Component.translatable(option.nameKey());
            shown = option.displayValue();
            what = feature.id() + "." + option.id() + " = " + option.textValue();
        } else if (in.has("on")) {
            boolean on = in.get("on").getAsBoolean();
            feature.setEnabled(on);
            shown = TextSettings.onOff(on);
            what = feature.id() + " = " + on;
        } else {
            return;
        }
        MinecraftTweak.LOGGER.info("[twEEk] {} changed a server setting: {}", nameOf(player), what);
        com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.host_edit.done", name, shown).withStyle(TextFormatting.GREEN));
        byte[] bytes = HostSettings.build();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p == player || DiceThrow.isModded(server, p)) {
                ChatImageNetwork.sendData(p, HostSettings.REQUEST_ID, 0, 1, bytes);
            }
        }
    }

    /** うまくいかなかったとき、画面の値を元に戻すために今の設定を送る。 */
    private static void resend(MinecraftServer server, ServerPlayer player) {
        ChatImageNetwork.sendData(player, HostSettings.REQUEST_ID, 0, 1, HostSettings.build());
    }
}
