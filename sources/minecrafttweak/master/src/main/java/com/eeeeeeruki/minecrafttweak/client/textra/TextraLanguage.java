//#file-if TEXTRA
package com.eeeeeeruki.minecrafttweak.client.textra;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 今の言語に、訳せた文だけを重ねる。
 * テクスチャやモデルは読み込み直さないので、読み込み画面は出ない。
 */
final class TextraLanguage extends Language {
    private final Language base;
    private final Map<String, String> japanese;

    private TextraLanguage(Language base, Map<String, String> japanese) {
        this.base = base;
        this.japanese = japanese;
    }

    /** ゲームのスレッドから呼ぶ。インスタンスを差し替えると、表示中の文も作り直される。 */
    static void apply(Map<String, String> added) {
        Language now = Language.getInstance();
        Language base = now;
        Map<String, String> merged = new HashMap<>();
        if (now instanceof TextraLanguage overlay) {
            base = overlay.base;
            merged.putAll(overlay.japanese);
        }
        merged.putAll(added);
        swapIn(new TextraLanguage(base, merged));
    }

    static boolean applied() {
        return Language.getInstance() instanceof TextraLanguage;
    }

    /** 重ねた訳を外す。 */
    static void remove() {
        if (Language.getInstance() instanceof TextraLanguage overlay) {
            swapIn(overlay.base);
        }
    }

    private static void swapIn(Language next) {
        Language.inject(next);
        try {
            // I18n は別に言語を持っているので、そちらも差し替える
            Method set = I18n.class.getDeclaredMethod("setLanguage", Language.class);
            set.setAccessible(true);
            set.invoke(null, next);
        } catch (ReflectiveOperationException | RuntimeException e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not update I18n: {}", e.toString());
        }
    }

    @Override
    public String getOrDefault(String key, String defaultValue) {
        String value = japanese.get(key);
        return value != null ? value : base.getOrDefault(key, defaultValue);
    }

    @Override
    public boolean has(String key) {
        return japanese.containsKey(key) || base.has(key);
    }

    @Override
    public boolean isDefaultRightToLeft() {
        return base.isDefaultRightToLeft();
    }

    @Override
    public FormattedCharSequence getVisualOrder(FormattedText text) {
        return base.getVisualOrder(text);
    }

    public Map<String, String> getLanguageData() {
        Map<String, String> data = new LinkedHashMap<>(base.getLanguageData());
        data.putAll(japanese);
        return data;
    }

    public Component getComponent(String key) {
        return japanese.containsKey(key) ? null : base.getComponent(key);
    }
}
