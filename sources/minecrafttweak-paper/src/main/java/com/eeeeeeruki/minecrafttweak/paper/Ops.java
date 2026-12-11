package com.eeeeeeruki.minecrafttweak.paper;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.bukkit.entity.Player;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** OP のレベル（ops.json の level。Bukkit には OP のレベルを知る方法がないので、ファイルを読む）。 */
final class Ops {
    private Ops() {
    }

    static int level(Player p) {
        if (!p.isOp()) {
            return 0;
        }
        try (Reader r = Files.newBufferedReader(Path.of("ops.json"), StandardCharsets.UTF_8)) {
            for (JsonElement e : JsonParser.parseReader(r).getAsJsonArray()) {
                var o = e.getAsJsonObject();
                if (o.has("uuid") && o.get("uuid").getAsString().equalsIgnoreCase(p.getUniqueId().toString())) {
                    return o.has("level") ? o.get("level").getAsInt() : 4;
                }
            }
        } catch (Exception ignored) {
        }
        return 4; // OP なのに見つからないとき（ほかのプラグインで OP にしたなど）
    }
}
