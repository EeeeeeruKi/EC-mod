package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.feature.client.DiceBotFeature;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * BCDice のダイスを投げる見た目（サーバー側）。振ったダイスの目を、近くにいる（このMODが入った）プレイヤーに送る。
 * 見た目はクライアントが作る（client/DiceEffects）。チャットの結果と同じ目が出る。
 * 送り道はチャットの画像の「画像のデータ」を借りる（番号の代わりに {@link #DATA_ID}）。
 */
public final class DiceThrow {
    private DiceThrow() {
    }

    public static final String DATA_ID = "@dice";
    /** 1回に投げる数の上限（重くならないように） */
    private static final int MAX_DICE = 20;
    /** 見える距離（ブロック） */
    private static final double RANGE = 64;
    /** 種類: 0 ふつう / 1 十の位の10面（00〜90）/ 2 一の位の10面（0〜9）/ 3 100面 */
    public static final int NORMAL = 0, TENS = 1, ONES = 2, D100 = 3;

    /** このMODが入っているクライアント（ホストの設定をたずねてきた人）。メモリの方針で、多くなったら空にする。 */
    private static final Set<UUID> MODDED = Collections.synchronizedSet(new HashSet<>());

    public static void markModded(ServerPlayer player) {
        if (MODDED.size() > 1024) {
            MODDED.clear();
        }
        MODDED.add(player.getUUID());
    }

    private static boolean enabled() {
        try {
            return DiceBotFeature.INSTANCE != null && DiceBotFeature.INSTANCE.diceEffect != null && DiceBotFeature.INSTANCE.diceEffect.get();
        } catch (Exception e) {
            return false;
        }
    }

    /** BCDice-API の結果（rands）から、投げるダイスを作る。形のあるダイスだけ（4・6・8・10・12・20・100面）。 */
    public static List<int[]> fromRands(JsonObject result) {
        List<int[]> dice = new ArrayList<>();
        if (result == null || !result.has("rands") || !result.get("rands").isJsonArray()) {
            return dice;
        }
        for (JsonElement e : result.getAsJsonArray("rands")) {
            int sides, value;
            String kind = "normal";
            try {
                if (e.isJsonObject()) {
                    JsonObject o = e.getAsJsonObject();
                    sides = o.get("sides").getAsInt();
                    value = o.get("value").getAsInt();
                    if (o.has("kind")) {
                        kind = o.get("kind").getAsString();
                    }
                } else if (e.isJsonArray() && e.getAsJsonArray().size() >= 2) {
                    value = e.getAsJsonArray().get(0).getAsInt();
                    sides = e.getAsJsonArray().get(1).getAsInt();
                } else {
                    continue;
                }
            } catch (RuntimeException ex) {
                continue;
            }
            if ("tens_d10".equals(kind)) {
                dice.add(new int[]{10, Math.floorMod(value / 10, 10) * 10, TENS});
            } else if ("d9".equals(kind)) {
                dice.add(new int[]{10, Math.floorMod(value, 10), ONES});
            } else if (sides == 100 && value >= 1 && value <= 100) {
                // 100面は、十の位と一の位の10面ダイス2つ（100 は 00 と 0）
                dice.add(new int[]{10, (value % 100) / 10 * 10, TENS});
                dice.add(new int[]{10, value % 10, ONES});
            } else if ((sides == 4 || sides == 6 || sides == 8 || sides == 10 || sides == 12 || sides == 20)
                    && value >= 1 && value <= sides) {
                dice.add(new int[]{sides, value, NORMAL});
            }
            if (dice.size() >= MAX_DICE) {
                break;
            }
        }
        return dice;
    }

    /** ダイスを投げる（サーバーのメインスレッドで呼ぶ）。size はブロック単位の大きさ。 */
    public static void send(MinecraftServer server, ServerPlayer thrower, List<int[]> dice, float size) {
//#if DICE_FX
        if (dice.isEmpty() || !enabled()) {
            return;
        }
        JsonObject root = new JsonObject();
        root.addProperty("e", thrower.getId());
        root.addProperty("x", thrower.getX());
        root.addProperty("y", thrower.getEyeY());
        root.addProperty("z", thrower.getZ());
        root.addProperty("yaw", thrower.getYRot());
        root.addProperty("pitch", thrower.getXRot());
        root.addProperty("s", size);
        JsonArray list = new JsonArray();
        for (int i = 0; i < dice.size() && i < MAX_DICE; i++) {
            JsonArray d = new JsonArray();
            d.add(dice.get(i)[0]);
            d.add(dice.get(i)[1]);
            d.add(dice.get(i)[2]);
            list.add(d);
        }
        root.add("d", list);
        byte[] data = root.toString().getBytes(StandardCharsets.UTF_8);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            // このMODが入っている人（ホストの設定をたずねてきた人）と、1人プレイ・LAN を開いている本人
            boolean modded = MODDED.contains(p.getUUID()) || server.isSingleplayerOwner(p.getGameProfile());
            if (p.level() == thrower.level() && p.distanceToSqr(thrower) <= RANGE * RANGE && modded) {
                com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork.sendData(p, DATA_ID, 0, 1, data);
            }
        }
//#endif
    }
}
