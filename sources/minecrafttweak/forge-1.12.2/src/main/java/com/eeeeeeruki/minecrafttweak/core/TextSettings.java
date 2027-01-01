package com.eeeeeeruki.minecrafttweak.core;

import com.eeeeeeruki.minecrafttweak.feature.client.ChatExtrasFeature;
import net.minecraft.util.text.TextFormatting;
import com.eeeeeeruki.minecrafttweak.legacy.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 設定コード（インポート/エクスポート）。
 * 「項目番号-値」を「,」でつなぐ。例: "1-t,1a-2,v1-12,s3-f"
 * - N … このMODの N番の機能のオン/オフ（t / f）
 * - N＋英字 … N番の機能の詳細設定（a が1つ目、b が2つ目…）
 * - 頭文字＋N … Quark（q）、バニラ（v）、Sodium（s）、Sodium Extra（se）などの設定
 *
 * コードは2つに分かれる。
 * - MODのコード … このMODの機能と Quark（サーバーでも使える設定）
 * - 描画のコード … バニラ・Sodium・Sodium Extra（クライアントの設定）
 * 「〆」（前の形の「MT3.」「MT2.」「MT1.」も）で始まるものは圧縮コード。中身は普通のコード。
 */
public final class TextSettings {
    private static final List<CodeProvider> PROVIDERS = new ArrayList<>();
    static final Pattern KEY = Pattern.compile("([a-z]*)(\\d+)(?:([a-z]+)|\\.(\\d+))?");

    private TextSettings() {
    }

    public static void registerProvider(CodeProvider provider) {
        PROVIDERS.add(provider);
    }

    public static List<CodeProvider> providers() {
        return Collections.unmodifiableList(PROVIDERS);
    }

    public static Component onOff(boolean value) {
        return value
                ? com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.config.on").withStyle(TextFormatting.GREEN)
                : com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.config.off").withStyle(TextFormatting.RED);
    }

    /** 「サーバー設定」の、許可する / 許可しない。 */
    public static Component allowed(boolean value) {
        return value
                ? com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.other.allow").withStyle(TextFormatting.GREEN)
                : com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.other.deny").withStyle(TextFormatting.RED);
    }

    public static Boolean parseBool(String raw) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "t", "true", "on", "y", "yes", "1", "o" -> Boolean.TRUE;
            case "f", "false", "off", "n", "no", "0", "x" -> Boolean.FALSE;
            default -> null;
        };
    }

    public enum Group { MOD, CLIENT }

    /** このMODの機能と Quark の、全部入りの設定コード。 */
    public static String currentText() {
        return currentText(Group.MOD, false);
    }

    /**
     * 今の設定を設定コードにする（エクスポート）。
     * diffOnly なら、初期値と違う項目だけを入れる。
     */
    public static String currentText(Group group, boolean diffOnly) {
        StringBuilder sb = new StringBuilder();
        if (group == Group.MOD) {
            for (Feature feature : Features.all()) {
                if (feature.hiddenFeature() || feature.retired() || !feature.inTextSettings()) {
                    continue; // 表示しない機能などは設定コードに出さない
                }
                if (!diffOnly || feature.isEnabledLocally()) {
                    append(sb, String.valueOf(feature.number()), feature.isEnabledLocally() ? "t" : "f");
                }
                for (FeatureOption option : feature.options()) {
                    if (option.secret() || option.deviceOnly()) {
                        continue; // APIキーなどは設定コードに入れない
                    }
                    String v = option.textValue();
                    if (!diffOnly || !v.equals(option.defaultTextValue())) {
                        append(sb, option.number(), v);
                    }
                }
            }
        }
        for (CodeProvider provider : PROVIDERS) {
            if (provider.clientOnly() != (group == Group.CLIENT)) {
                continue;
            }
            try {
                if (!provider.available()) {
                    continue;
                }
                for (CodeEntry entry : provider.entries()) {
                    try {
                        if (!entry.available()) {
                            continue;
                        }
                        String v = entry.textValue();
                        if (v == null) {
                            continue;
                        }
                        if (diffOnly && v.equals(entry.defaultTextValue())) {
                            continue;
                        }
                        append(sb, entry.key(), v);
                    } catch (Throwable ignored) {
                        // 読めない項目は飛ばす
                    }
                }
            } catch (Throwable ignored) {
                // 読めないMODは飛ばす
            }
        }
        return sb.toString();
    }

    private static void append(StringBuilder sb, String key, String value) {
        if (sb.length() > 0) {
            sb.append(',');
        }
        sb.append(key).append('-').append(value);
    }

    public record Result(int changed, List<Component> messages, List<Component> errors) {
    }

    /** サーバーのコマンド用（クライアントの設定は変えない）。 */
    public static Result apply(String input) {
        return apply(input, false, false);
    }

    /** 圧縮コードを戻して、いくつかのコードを1つにつなぐ。 */
    private static String expand(String input, List<Component> errors) {
        StringBuilder sb = new StringBuilder();
        for (String token : input.trim().split("\\s+")) {
            if (token.isEmpty()) {
                continue;
            }
            String part = token;
            if (CodeCompression.isCompressed(token)) {
                part = CodeCompression.decode(token);
                if (part == null) {
                    errors.add(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.code.error.compressed"));
                    continue;
                }
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(part);
        }
        return sb.toString();
    }

    /**
     * 設定コードを入れる（インポート）。
     * resetFirst なら、コードに入っている側（MOD / 描画）の設定を先に全部初期値に戻す。
     */
    public static Result apply(String input, boolean allowClient, boolean resetFirst) {
        List<Component> messages = new ArrayList<>();
        List<Component> errors = new ArrayList<>();
        String text = Normalizer.normalize(expand(input, errors), Normalizer.Form.NFKC)
                .replace('、', ',').replace(';', ',').replaceAll("\\s+", "");
        if (text.replace(",", "").isEmpty()) {
            if (errors.isEmpty()) {
                errors.add(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.empty"));
            }
            return new Result(0, messages, errors);
        }
        if (TweakConfig.SPEC.isLoaded()) {
            // 「チャットの画像」「チャットのファイル添付」だったころの番号を、新しい番号に直す
            text = ChatMerge.translate(text, resetFirst, ChatExtrasFeature.INSTANCE.isEnabledLocally());
        }
        Set<CodeProvider> touched = new LinkedHashSet<>();
        if (resetFirst) {
            resetGroups(text, allowClient, touched);
        }
        int changed = 0;
        for (String entry : text.split(",")) {
            if (entry.isEmpty()) {
                continue;
            }
            int dash = entry.indexOf('-');
            if (dash <= 0 || dash == entry.length() - 1) {
                errors.add(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.format", entry));
                continue;
            }
            Component error = applyOne(entry.substring(0, dash), entry.substring(dash + 1), messages, allowClient, touched);
            if (error != null) {
                errors.add(error);
            } else {
                changed++;
            }
        }
        for (CodeProvider provider : touched) {
            try {
                provider.afterApply();
            } catch (Throwable t) {
                errors.add(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.code.error.save", provider.displayName(),
                        String.valueOf(t.getMessage())));
            }
        }
        return new Result(changed, messages, errors);
    }

    private static void resetGroups(String text, boolean allowClient, Set<CodeProvider> touched) {
        boolean mod = false;
        boolean client = false;
        for (String entry : text.split(",")) {
            int dash = entry.indexOf('-');
            if (dash <= 0) {
                continue;
            }
            String name = entry.substring(0, dash).toLowerCase(Locale.ROOT);
            if (name.startsWith(Features.HIDDEN_MARK)) {
                name = name.substring(Features.HIDDEN_MARK.length());
            }
            Matcher m = KEY.matcher(name);
            if (!m.matches()) {
                continue;
            }
            String prefix = m.group(1);
            if (prefix.isEmpty()) {
                mod = true;
                continue;
            }
            for (CodeProvider provider : PROVIDERS) {
                if (provider.prefix().equals(prefix)) {
                    if (provider.clientOnly()) {
                        client = true;
                    } else {
                        mod = true;
                    }
                }
            }
        }
        if (mod && TweakConfig.SPEC.isLoaded()) {
            for (Feature feature : Features.all()) {
                if (feature.hiddenFeature() || !feature.inTextSettings()) {
                    continue; // 表示しない機能などは、コードを入れても変えない
                }
                feature.setEnabled(false);
                for (FeatureOption option : feature.options()) {
                    if (!option.secret() && !option.deviceOnly()) {
                        option.reset(); // APIキーなどは設定コードを入れても消さない
                    }
                }
            }
        }
        for (CodeProvider provider : PROVIDERS) {
            boolean target = provider.clientOnly() ? client && allowClient : mod;
            if (!target) {
                continue;
            }
            try {
                if (!provider.available()) {
                    continue;
                }
                for (CodeEntry entry : provider.entries()) {
                    try {
                        String def = entry.defaultTextValue();
                        if (def != null && entry.available() && !def.equals(entry.textValue())) {
                            entry.apply(def);
                            touched.add(provider);
                        }
                    } catch (Throwable ignored) {
                        // 戻せない項目は飛ばす
                    }
                }
            } catch (Throwable ignored) {
                // 読めないMODは飛ばす
            }
        }
    }

    private static Component applyOne(String key, String raw, List<Component> messages,
                                      boolean allowClient, Set<CodeProvider> touched) {
        key = key.toLowerCase(Locale.ROOT);
        boolean hidden = key.startsWith(Features.HIDDEN_MARK); // 表示しない機能（#1 など）
        Matcher m = KEY.matcher(hidden ? key.substring(Features.HIDDEN_MARK.length()) : key);
        if (!m.matches() || (hidden && !m.group(1).isEmpty())) {
            return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.key", key);
        }
        String prefix = m.group(1);
        if (!prefix.isEmpty()) {
            if (m.group(3) != null || m.group(4) != null) {
                return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.key", key);
            }
            return applyProvider(prefix, key, raw, messages, allowClient, touched);
        }

        int featureNo;
        int optionNo = 0;
        try {
            featureNo = Integer.parseInt(m.group(2));
            if (m.group(3) != null) {
                optionNo = FeatureOption.indexOfLetters(m.group(3)) + 1;
            } else if (m.group(4) != null) {
                optionNo = Integer.parseInt(m.group(4)); // 古い「1.1」の書き方も読める
            }
        } catch (NumberFormatException e) {
            return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.key", key);
        }

        List<Feature> all = Features.numbered(hidden);
        if (featureNo < 1 || featureNo > all.size()) {
            return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.no_feature", key);
        }
        Feature feature = all.get(featureNo - 1);
        Component name = com.eeeeeeruki.minecrafttweak.legacy.Component.translatable(feature.nameKey());

        if (!feature.inTextSettings()) {
            return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.not_by_code", key);
        }

        if (optionNo == 0) {
            Boolean b = parseBool(raw);
            if (b == null) {
                return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.bool", key, raw);
            }
            if (!TweakConfig.SPEC.isLoaded()) {
                return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.not_loaded");
            }
            feature.setEnabled(b);
            if (feature.hiddenFeature()) {
                return null; // 表示しない機能は、名前を出さない
            }
            messages.add(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.set", key, name, onOff(b)));
            return null;
        }

        if (optionNo < 1 || optionNo > feature.options().size()) {
            return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.no_option", key);
        }
        FeatureOption option = feature.options().get(optionNo - 1);
        Component error = option.apply(raw);
        if (error != null) {
            return error;
        }
        if (feature.hiddenFeature()) {
            return null; // 表示しない機能は、名前を出さない
        }
        messages.add(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.set", key,
                com.eeeeeeruki.minecrafttweak.legacy.Component.translatable(option.nameKey()), option.displayValue()));
        return null;
    }

    private static Component applyProvider(String prefix, String key, String raw, List<Component> messages,
                                           boolean allowClient, Set<CodeProvider> touched) {
        for (CodeProvider provider : PROVIDERS) {
            if (!provider.prefix().equals(prefix)) {
                continue;
            }
            if (provider.clientOnly() && !allowClient) {
                return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.code.error.client_only", key);
            }
            if (!provider.available()) {
                return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.code.error.not_installed", key, provider.displayName());
            }
            for (CodeEntry entry : provider.entries()) {
                if (!entry.key().equals(key)) {
                    continue;
                }
                Component error;
                try {
                    if (!entry.available()) {
                        return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.code.error.unavailable", key);
                    }
                    error = entry.apply(raw);
                } catch (Throwable t) {
                    error = com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.code.error.failed", key, String.valueOf(t.getMessage()));
                }
                if (error != null) {
                    return error;
                }
                touched.add(provider);
                messages.add(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.set", key, entry.name(),
                        com.eeeeeeruki.minecrafttweak.legacy.Component.literal(String.valueOf(entry.textValue()))));
                return null;
            }
            return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.code.error.no_item", key);
        }
        if (!allowClient && (prefix.equals("v") || prefix.equals("s") || prefix.equals("se"))) {
            return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.code.error.client_only", key);
        }
        return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.code.error.no_prefix", key);
    }

    /** 番号つきの一覧（チャットの /minecrafttweak list 用）。 */
    public static List<Component> listLines() {
        List<Component> lines = new ArrayList<>();
        for (Feature feature : Features.numbered(false)) {
            if (feature.hiddenFeature() || feature.retired()) {
                continue;
            }
            lines.add(com.eeeeeeruki.minecrafttweak.legacy.Component.literal(feature.number() + ". ").withStyle(TextFormatting.YELLOW)
                    .append(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable(feature.nameKey()).withStyle(TextFormatting.WHITE))
                    .append(com.eeeeeeruki.minecrafttweak.legacy.Component.literal(" : ").withStyle(TextFormatting.GRAY))
                    .append(onOff(feature.isEnabledLocally())));
            for (FeatureOption option : feature.options()) {
                if (option.absent()) {
                    continue;
                }
                lines.add(com.eeeeeeruki.minecrafttweak.legacy.Component.literal("   " + option.number() + " ").withStyle(TextFormatting.GOLD)
                        .append(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable(option.nameKey()).withStyle(TextFormatting.GRAY))
                        .append(com.eeeeeeruki.minecrafttweak.legacy.Component.literal(" : ").withStyle(TextFormatting.GRAY))
                        .append(option.displayValue()));
            }
        }
        return lines;
    }
}
