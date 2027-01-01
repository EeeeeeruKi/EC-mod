package com.eeeeeeruki.minecrafttweak.core;

import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/** 機能の追加設定1つ分（数値やオン/オフ）。 */
public final class FeatureOption {
    public enum Type { BOOLEAN, INT, DOUBLE, STRING }

    private final Feature feature;
    private final String id;
    private final Type type;
    private final ModConfigSpec.ConfigValue<?> value;
    private final double min;
    private final double max;
    private String[] filePatterns;
    private boolean folder;
    private int[] presets;
    private java.util.function.BooleanSupplier shownWhen;
    private boolean secret;
    private boolean local;
    private boolean deviceOnly;
    private boolean absent;
    private int choices;
    private boolean first;
    /** サーバーが決める上限なら、もとの設定。 */
    private FeatureOption limitOf;

    FeatureOption(Feature feature, String id, Type type, ModConfigSpec.ConfigValue<?> value, double min, double max) {
        this.feature = feature;
        this.id = id;
        this.type = type;
        this.value = value;
        this.min = min;
        this.max = max;
    }

    /** ファイルを選ぶ「参照」ボタンを出すときのファイルの種類（例: *.ogg）。null なら出さない。 */
    public String[] filePatterns() {
        return filePatterns;
    }

    void setFilePatterns(String[] patterns) {
        this.filePatterns = patterns;
    }

    /** 「参照」ボタンでフォルダを選ぶ設定か。 */
    public boolean folder() {
        return folder;
    }

    void setFolder() {
        this.folder = true;
        this.filePatterns = new String[0];
    }

    /** 大きさ（KB）の設定で、ボタンを押して順に選ぶ値。null なら数字で入れる。 */
    public int[] presets() {
        return presets;
    }

    void setPresets(int[] values) {
        this.presets = values;
    }

    /** いまの値より大きい、次の候補（いちばん大きければ最初に戻る）。 */
    public int nextPreset(String now) {
        try {
            int current = Integer.parseInt(now);
            for (int v : presets) {
                if (v > current) {
                    return v;
                }
            }
        } catch (NumberFormatException ignored) {
        }
        return presets[0];
    }

    public static Component sizeName(String kb) {
        try {
            int v = Integer.parseInt(kb);
            if (v >= 1024 * 1024 && v % (1024 * 1024) == 0) {
                return com.eeeeeeruki.minecrafttweak.legacy.Component.literal(v / (1024 * 1024) + " GB");
            }
            return com.eeeeeeruki.minecrafttweak.legacy.Component.literal(v >= 1024 && v % 1024 == 0 ? v / 1024 + " MB" : v + " KB");
        } catch (NumberFormatException e) {
            return com.eeeeeeruki.minecrafttweak.legacy.Component.literal(kb);
        }
    }

    /** 詳細設定の画面に出すか（ほかのmodが入っているときだけ出す設定など）。 */
    public boolean shown() {
        if (absent) {
            return false;
        }
        try {
            return shownWhen == null || shownWhen.getAsBoolean();
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** この版にはない設定か（番号をそろえるために残しているだけ）。 */
    public boolean absent() {
        return absent;
    }

    void setAbsent() {
        this.absent = true;
    }

    /** APIキーなど人に見せない設定か（設定コードに入れず、画面では伏せ字にする）。 */
    public boolean secret() {
        return secret;
    }

    void setSecret() {
        this.secret = true;
    }

    /** サーバーに合わせない、自分のPCだけの設定か（エンジンの場所・音量など）。 */
    public boolean local() {
        return local;
    }

    void setLocal() {
        this.local = true;
    }

    /**
     * パソコンの中のプログラムの場所など、自分の手でしか変えられない設定か。
     * ほかの人の設定コードで変えられると危ないので、設定コードには出さず、読み込んでも変えない。
     */
    public boolean deviceOnly() {
        return deviceOnly;
    }

    void setDeviceOnly() {
        this.deviceOnly = true;
        this.local = true;
    }

    /** 0 から順に選ぶ設定の、選べる数（0 なら数字で入れる設定）。名前は lang の「<名前>.choice.<番号>」。 */
    public int choices() {
        return choices;
    }

    void setChoices(int count) {
        this.choices = count;
    }

    public Component choiceName(String value) {
        return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable(nameKey() + ".choice." + value);
    }

    /** 詳細設定の画面で、いちばん上に出すか（番号は変わらない）。 */
    public boolean first() {
        return first;
    }

    void setFirst() {
        this.first = true;
    }

    void setVisible(java.util.function.BooleanSupplier visible) {
        this.shownWhen = visible;
    }

    public Feature feature() {
        return feature;
    }

    public String id() {
        return id;
    }

    public Type type() {
        return type;
    }

    /** サーバーが上限を決められる設定か（自分の画面だけの数字の設定）。 */
    boolean canLimit() {
        return (type == Type.INT || type == Type.DOUBLE) && choices == 0 && !local && !secret;
    }

    String limitId() {
        return "server_max_" + id;
    }

    /** この設定の、サーバーが決める上限を作る（初期値は、入れられるいちばん大きい値）。 */
    FeatureOption createLimit(ModConfigSpec.Builder builder) {
        String comment = "Server: the highest value of \"" + id + "\" players may use on this server.\n"
                + "サーバー用: このサーバーで、プレイヤーが使える " + id + " の上限です。";
        ModConfigSpec.ConfigValue<?> v = type == Type.INT
                ? builder.comment(comment).defineInRange(limitId(), (int) max, (int) min, (int) max)
                : builder.comment(comment).defineInRange(limitId(), max, min, max);
        FeatureOption limit = new FeatureOption(feature, limitId(), type, v, min, max);
        limit.limitOf = this;
        return limit;
    }

    public boolean isLimit() {
        return limitOf != null;
    }

    /** サーバーとやり取りするときの、機能の側の名前。 */
    public String hostId() {
        return isLimit() ? feature.id() + HostSettings.LIMIT : feature.id();
    }

    double numberValue() {
        return loaded() && value.get() instanceof Number n ? n.doubleValue() : min;
    }

    /** 画面に出す名前。 */
    public Component name() {
        return isLimit() ? com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.other.limit", limitOf.name()) : com.eeeeeeruki.minecrafttweak.legacy.Component.translatable(nameKey());
    }

    public String nameKey() {
        return feature.nameKey() + "." + id;
    }

    public String descriptionKey() {
        return isLimit() ? "minecrafttweak.other.limit.desc" : nameKey() + ".desc";
    }

    /** 「機能番号＋英字」の形の番号（1a, 1b, …, 1z, 1aa, …）。 */
    public String number() {
        if (isLimit()) {
            return feature.number(); // 上限は設定コードに出さないので、英字は付けない
        }
        return feature.number() + letters(feature.options().indexOf(this));
    }

    static String letters(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index;
        do {
            sb.insert(0, (char) ('a' + n % 26));
            n = n / 26 - 1;
        } while (n >= 0);
        return sb.toString();
    }

    static int indexOfLetters(String letters) {
        int n = 0;
        for (char c : letters.toCharArray()) {
            if (c < 'a' || c > 'z') {
                return -1;
            }
            n = n * 26 + (c - 'a' + 1);
        }
        return n - 1;
    }

    /** 入れられる範囲（数値の設定のときだけ）。 */
    public String rangeText() {
        return switch (type) {
            case INT -> (int) min + " ~ " + (int) max;
            case DOUBLE -> min + " ~ " + max;
            case BOOLEAN -> "t / f";
            case STRING -> "";
        };
    }

    public boolean booleanValue() {
        return loaded() && value.get() instanceof Boolean b && b;
    }

    /** 初期値に戻す。 */
    @SuppressWarnings("unchecked")
    public void reset() {
        if (!loaded()) {
            return;
        }
        ModConfigSpec.ConfigValue<Object> v = (ModConfigSpec.ConfigValue<Object>) value;
        v.set(v.getDefault());
        v.save();
    }

    private boolean loaded() {
        return TweakConfig.SPEC.isLoaded();
    }

    /** 設定コードに書くときの値（t / f / 数値 / 文字）。文字は「,」などを %XX にして入れる。 */
    public String textValue() {
        if (!loaded()) {
            return "?";
        }
        Object v = value.get();
        if (v instanceof Boolean b) {
            return b ? "t" : "f";
        }
        if (type == Type.STRING) {
            return CodeValues.encodeText(String.valueOf(v));
        }
        return String.valueOf(v);
    }

    /** 詳細設定の入力欄に出す文字（文字の設定は %XX にしない）。 */
    public String editText() {
        if (type == Type.STRING) {
            return loaded() ? String.valueOf(value.get()) : "";
        }
        return textValue();
    }

    /** 詳細設定の入力欄から値を入れる。 */
    @SuppressWarnings("unchecked")
    public Component applyEdit(String text) {
        if (type == Type.STRING) {
            if (!loaded()) {
                return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.not_loaded");
            }
            ((ModConfigSpec.ConfigValue<String>) value).set(text.trim());
            value.save();
            return null;
        }
        return apply(text);
    }

    /** 初期値（設定コードの形）。 */
    public String defaultTextValue() {
        Object d = value.getDefault();
        if (d instanceof Boolean b) {
            return b ? "t" : "f";
        }
        if (type == Type.STRING) {
            return CodeValues.encodeText(String.valueOf(d));
        }
        return String.valueOf(d);
    }

    /** 画面やチャットに出すときの値。 */
    public Component displayValue() {
        if (loaded() && value.get() instanceof Boolean b) {
            return TextSettings.onOff(b);
        }
        if (type == Type.STRING) {
            String t = editText();
            if (t.isEmpty()) {
                return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.config.empty_text");
            }
            if (secret) {
                return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.config.secret_set");
            }
            return com.eeeeeeruki.minecrafttweak.legacy.Component.literal(t.length() > 40 ? t.substring(0, 37) + "..." : t);
        }
        if (choices > 0 && loaded()) {
            return choiceName(textValue());
        }
        if (presets != null && loaded()) {
            return sizeName(textValue());
        }
        return com.eeeeeeruki.minecrafttweak.legacy.Component.literal(textValue());
    }

    /** 設定コードの文字から値を入れる。うまくいけば null、だめならエラーの文を返す。 */
    @SuppressWarnings("unchecked")
    public Component apply(String raw) {
        if (!loaded()) {
            return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.not_loaded");
        }
        if (deviceOnly) {
            return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.device_only", number());
        }
        switch (type) {
            case STRING -> {
                ((ModConfigSpec.ConfigValue<String>) value).set(CodeValues.decodeText(raw));
            }
            case BOOLEAN -> {
                Boolean b = TextSettings.parseBool(raw);
                if (b == null) {
                    return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.bool", number(), raw);
                }
                ((ModConfigSpec.BooleanValue) value).set(b);
            }
            case INT -> {
                int v;
                try {
                    v = Integer.parseInt(raw);
                } catch (NumberFormatException e) {
                    return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.number", number(), raw);
                }
                if (v < min || v > max) {
                    return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.range", number(), raw,
                            String.valueOf((int) min), String.valueOf((int) max));
                }
                ((ModConfigSpec.IntValue) value).set(v);
            }
            case DOUBLE -> {
                double v;
                try {
                    v = Double.parseDouble(raw);
                } catch (NumberFormatException e) {
                    return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.number", number(), raw);
                }
                if (v < min || v > max) {
                    return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.text.error.range", number(), raw,
                            String.valueOf(min), String.valueOf(max));
                }
                ((ModConfigSpec.DoubleValue) value).set(v);
            }
        }
        value.save();
        return null;
    }
}
