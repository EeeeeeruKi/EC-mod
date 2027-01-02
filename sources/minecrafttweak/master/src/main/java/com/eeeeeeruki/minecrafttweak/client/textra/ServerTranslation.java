//#file-if TEXTRA
package com.eeeeeeruki.minecrafttweak.client.textra;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.RefuseServerLangFeature;
import com.eeeeeeruki.minecrafttweak.network.TranslationNetwork;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** サーバーが訳した日本語を受け取って、画面に重ねる（ゲームのスレッドだけで触る）。 */
public final class ServerTranslation {
    private static final Map<String, Map<String, String>> RECEIVED = new HashMap<>();
    private static boolean serverActive;
    private static boolean applied;
    private static boolean dirty;
    private static boolean empty;

    private ServerTranslation() {
    }

    public static void register() {
        TranslationNetwork.client = ServerTranslation::receive;
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            serverActive = false;
            RECEIVED.clear();
        });
    }

    /** サーバーが翻訳していて、受け取る設定のとき。この間は自分では翻訳しない。 */
    static boolean suppresses() {
        return serverActive && !RefuseServerLangFeature.on();
    }

    private static void receive(boolean active, byte[] data) {
        serverActive = active;
        if (!active) {
            RECEIVED.clear();
            return;
        }
        if (data.length == 0) {
            return;
        }
        try (Reader reader = new InputStreamReader(new GZIPInputStream(new ByteArrayInputStream(data)), StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            json.entrySet().forEach(ns -> ns.getValue().getAsJsonObject().entrySet().forEach(e -> RECEIVED
                    .computeIfAbsent(ns.getKey(), n -> new HashMap<>()).put(e.getKey(), e.getValue().getAsString())));
            dirty = true;
        } catch (IOException | RuntimeException e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read the server translation: {}", e.toString());
        }
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!suppresses()) {
            if (applied) {
                applied = false;
                TextraLanguage.remove();
            }
            return;
        }
        if (mc.getOverlay() != null || !"ja_jp".equals(mc.getLanguageManager().getSelected())) {
            return;
        }
        if (!applied) {
            TextraLanguage.remove(); // 自分で訳して重ねていた分を外す
        } else if (!dirty && (empty || TextraLanguage.applied())) {
            return;
        }
        Map<String, String> japanese = new HashMap<>();
        RECEIVED.forEach((namespace, map) -> {
            // 自分の側に日本語があるmodは、そのまま使う
            ResourceLocation ja = ResourceLocation.tryBuild(namespace, "lang/ja_jp.json");
            if (ja != null && mc.getResourceManager().getResourceStack(ja).stream()
                    .allMatch(r -> TextraTranslator.PACK_ID.equals(r.sourcePackId()))) {
                japanese.putAll(map);
            }
        });
        applied = true;
        dirty = false;
        empty = japanese.isEmpty();
        if (!japanese.isEmpty()) {
            TextraLanguage.apply(japanese);
        }
    }
}
