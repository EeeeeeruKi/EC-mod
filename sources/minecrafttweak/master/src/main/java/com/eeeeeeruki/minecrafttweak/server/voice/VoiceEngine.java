//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.server.voice;

import com.eeeeeeruki.minecrafttweak.feature.client.VoiceReadingFeature;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** サーバーのPCで動いている VOICEVOX（や互換ソフト）で声を作る（サーバーを担当の候補にするとき）。 */
final class VoiceEngine {
    private VoiceEngine() {
    }

    private static HttpClient http;

    static boolean enabled() {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        return f != null && f.available() && f.serverEngine.get();
    }

    /** text を声（WAV）にする。音量は入れない（聞く人が決める）。 */
    static synchronized byte[] synthesize(String text, int speaker) throws Exception {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        if (http == null) {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        }
        String base = "http://" + f.host.get().trim() + ":" + f.port.get();
        String query = "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8) + "&speaker=" + speaker;
        HttpResponse<String> q = http.send(HttpRequest.newBuilder(URI.create(base + "/audio_query" + query))
                        .timeout(Duration.ofSeconds(20)).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (q.statusCode() != 200) {
            throw new IllegalStateException("audio_query " + q.statusCode());
        }
        JsonObject json = JsonParser.parseString(q.body()).getAsJsonObject();
        json.addProperty("speedScale", f.speed.get() / 100.0);
        json.addProperty("volumeScale", 1.0);
        HttpResponse<byte[]> wav = http.send(HttpRequest.newBuilder(URI.create(base + "/synthesis?speaker=" + speaker))
                        .timeout(Duration.ofSeconds(60)).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.toString(), StandardCharsets.UTF_8)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
        if (wav.statusCode() != 200) {
            throw new IllegalStateException("synthesis " + wav.statusCode());
        }
        return wav.body();
    }
}
