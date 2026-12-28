package com.eeeeeeruki.callai;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1回の返事までに使った 検索の回数・トークン・時間 を数えて、返事のいちばん下に出します。
 * サブのモデル・アドバイザー・確認役のAIが使った分も足します。本人の認証を待っていた時間は入れません。
 */
public final class Usage {
    /** candidate に付ける目印（AIには送り返さない） */
    static final String KEY = "_spent";

    private static final class State {
        final long start = System.nanoTime();
        long waited;
        int searches;
        long in;
        long out;
        long cached;
        /** トークン数を教えてくれなかった返事があった */
        boolean unknown;
    }

    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

    private Usage() {}

    static void begin(UUID uuid) {
        STATES.put(uuid, new State());
    }

    static void forget(UUID uuid) {
        STATES.remove(uuid);
    }

    static void clear() {
        STATES.clear();
    }

    static void search(UUID uuid) {
        State s = STATES.get(uuid);
        if (s == null) return;
        synchronized (s) {
            s.searches++;
        }
    }

    /** 本人の答えを待っていた時間（ナノ秒） */
    static void waited(UUID uuid, long nanos) {
        State s = STATES.get(uuid);
        if (s == null) return;
        synchronized (s) {
            s.waited += nanos;
        }
    }

    /** AIの返事1つ分を足します */
    static void add(UUID uuid, JsonObject candidate) {
        if (candidate == null) return;
        JsonElement e = candidate.remove(KEY);
        State s = STATES.get(uuid);
        if (s == null) return;
        synchronized (s) {
            if (e == null || !e.isJsonObject()) {
                s.unknown = true;
                return;
            }
            JsonObject o = e.getAsJsonObject();
            s.in += num(o, "in");
            s.out += num(o, "out");
            s.cached += num(o, "cached");
        }
    }

    /** 数え終わって、返事の下に出す文を返します（オフなら空） */
    static String take(UUID uuid, boolean english) {
        State s = STATES.remove(uuid);
        if (s == null || !GeminiConfig.USAGE_SHOW.get()) return "";
        synchronized (s) {
            return line(s.searches, s.in, s.out, s.cached, s.unknown, System.nanoTime() - s.start - s.waited, english);
        }
    }

    static String line(int searches, long in, long out, long cached, boolean unknown, long nanos, boolean english) {
        double sec = Math.max(0, nanos) / 1e9;
        String time = sec < 60 ? String.format(Locale.ROOT, "%.1f", sec) + (english ? "s" : "秒")
                : (long) sec / 60 + (english ? "m " : "分") + (long) sec % 60 + (english ? "s" : "秒");
        String tokens;
        if (in + out == 0) {
            tokens = english ? "tokens unknown" : "トークン 不明";
        } else if (english) {
            tokens = "tokens " + n(in + out) + (unknown ? "+" : "") + " (in " + n(in) + (cached > 0 ? ", cached " + n(cached) : "") + " / out " + n(out) + ")";
        } else {
            tokens = "トークン " + n(in + out) + (unknown ? "以上" : "") + "（入力 " + n(in) + (cached > 0 ? "・うちキャッシュ " + n(cached) : "") + " / 出力 " + n(out) + "）";
        }
        return (english ? "searches " + searches : "検索 " + searches + "回") + " | " + tokens + " | " + time;
    }

    private static String n(long v) {
        return String.format(Locale.ROOT, "%,d", v);
    }

    // ------------------------------------------------------------------
    // それぞれのAPIの返事から読み取る
    // ------------------------------------------------------------------

    private static long num(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : 0;
    }

    private static JsonObject spent(long in, long out, long cached) {
        JsonObject o = new JsonObject();
        o.addProperty("in", in);
        o.addProperty("out", out);
        o.addProperty("cached", cached);
        return o;
    }

    /** from の分を to に足します（1回の返事のために何回か送った時） */
    static void merge(JsonObject from, JsonObject to) {
        if (from == null || to == null || !from.has(KEY)) return;
        JsonObject a = from.getAsJsonObject(KEY);
        JsonObject b = to.has(KEY) ? to.getAsJsonObject(KEY) : new JsonObject();
        to.add(KEY, spent(num(a, "in") + num(b, "in"), num(a, "out") + num(b, "out"), num(a, "cached") + num(b, "cached")));
    }

    static JsonObject gemini(JsonObject u) {
        return spent(num(u, "promptTokenCount") + num(u, "toolUsePromptTokenCount"),
                num(u, "candidatesTokenCount") + num(u, "thoughtsTokenCount"), num(u, "cachedContentTokenCount"));
    }

    static JsonObject openai(JsonObject u) {
        JsonObject d = u.has("prompt_tokens_details") && u.get("prompt_tokens_details").isJsonObject()
                ? u.getAsJsonObject("prompt_tokens_details") : new JsonObject();
        return spent(num(u, "prompt_tokens"), num(u, "completion_tokens"), num(d, "cached_tokens"));
    }

    static JsonObject claude(JsonObject u) {
        long[] t = new long[3];
        addClaude(u, t);
        // アドバイザーと会話の圧縮の分は、全体の数に入っていないので足す
        if (u.has("iterations") && u.get("iterations").isJsonArray()) {
            for (JsonElement e : u.getAsJsonArray("iterations")) {
                if (!e.isJsonObject()) continue;
                JsonObject it = e.getAsJsonObject();
                String type = it.has("type") && it.get("type").isJsonPrimitive() ? it.get("type").getAsString() : "";
                if (type.equals("advisor_message") || type.equals("compaction")) addClaude(it, t);
            }
        }
        return spent(t[0], t[1], t[2]);
    }

    private static void addClaude(JsonObject u, long[] t) {
        long read = num(u, "cache_read_input_tokens");
        t[0] += num(u, "input_tokens") + read + num(u, "cache_creation_input_tokens");
        t[1] += num(u, "output_tokens");
        t[2] += read;
    }
}
