package com.mcadminpanel.client;

import com.mcadminpanel.Txt;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Localized text from user-editable JSON (overlays, command catalog). A value is either a translation key / plain
 * string, or an object keyed by language code: {@code {"en_us": "...", "ja_jp": "..."}}.
 */
public final class L10n {
    private L10n() {
    }

    public static String language() {
        return Minecraft.getInstance().getLanguageManager().getSelected().getCode();
    }

    @Nullable
    public static Component of(@Nullable JsonElement el) {
        if (el == null || el.isJsonNull()) return null;
        if (el.isJsonPrimitive()) {
            String s = el.getAsString();
            return I18n.exists(s) ? Txt.translatable(s) : Txt.literal(s);
        }
        if (el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject();
            for (String lang : new String[]{language(), "en_us"}) {
                if (o.has(lang)) return Txt.literal(o.get(lang).getAsString());
            }
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                return Txt.literal(e.getValue().getAsString());
            }
        }
        return null;
    }

    public static Component orElse(@Nullable JsonElement el, Component fallback) {
        Component c = of(el);
        return c != null ? c : fallback;
    }

    /** Translates {@code key} if a translation exists, otherwise returns null. */
    @Nullable
    public static Component ifExists(@Nullable String key) {
        return key != null && !key.isEmpty() && I18n.exists(key) ? Txt.translatable(key) : null;
    }
}
