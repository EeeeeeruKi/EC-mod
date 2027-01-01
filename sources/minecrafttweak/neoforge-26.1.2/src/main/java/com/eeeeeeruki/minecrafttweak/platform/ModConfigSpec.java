package com.eeeeeeruki.minecrafttweak.platform;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 設定ファイル（config/minecrafttweak.toml）の読み書き。全部の版・ローダーでこれを使う。
 * NeoForge の ModConfigSpec と同じ使い方（Builder / define / defineInRange / get / set / save）ができる小さな作り。
 * ファイルの形は NeoForge / Forge の設定と同じ TOML なので、前の版の設定もそのまま読める。
 * 古い版（Java 8）でも使えるように、新しい Java の書き方は使わない。
 */
public final class ModConfigSpec {
    private final List<ConfigValue<?>> values;
    private final Map<String, String> sectionComments;
    private Path file;
    private boolean loaded;
    private java.util.function.Consumer<Map<String, String>> upgrade;

    private ModConfigSpec(List<ConfigValue<?>> values, Map<String, String> sectionComments) {
        this.values = values;
        this.sectionComments = sectionComments;
        for (ConfigValue<?> v : values) {
            v.spec = this;
        }
    }

    public boolean isLoaded() {
        return loaded;
    }

    /** 前の版の形の設定を、読み込むときに新しい形に直す処理。 */
    public void upgrade(java.util.function.Consumer<Map<String, String>> upgrade) {
        this.upgrade = upgrade;
    }

    /** ファイルを読む（なければ初期値で作る）。足りない値は初期値で書き足す。 */
    public synchronized void load(Path file) {
        this.file = file;
        Map<String, String> raw = new LinkedHashMap<>();
        List<String> old = null;
        if (Files.isRegularFile(file)) {
            try {
                old = Files.readAllLines(file, StandardCharsets.UTF_8);
                parse(old, raw);
            } catch (IOException e) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read {}", file, e);
                backup(file);
            }
        }
        if (upgrade != null) {
            upgrade.accept(raw);
        }
        boolean missing = false;
        for (ConfigValue<?> v : values) {
            String text = raw.get(v.path);
            if (text == null || !v.parse(text)) {
                v.reset();
                missing = true;
            }
        }
        loaded = true;
        // 値がそろっていても、説明（コメント）が古い・ないときは書き直す
        if (missing || old == null || !old.equals(java.util.Arrays.asList(render().split("\n")))) {
            save();
        }
    }

    /** 読めなかったファイル（UTF-8 でないなど）は、初期値で上書きする前に写しを残す。 */
    private static void backup(Path file) {
        Path copy = file.resolveSibling(file.getFileName() + ".bak");
        try {
            Files.copy(file, copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: the old settings were kept as {}", copy);
        } catch (IOException e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not copy {}", file, e);
        }
    }

    public synchronized void save() {
        if (file == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, render().getBytes(StandardCharsets.UTF_8));
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not save {}", file, e);
        }
    }

    /** ファイルに書く文字（説明つき）。 */
    private String render() {
        StringBuilder sb = new StringBuilder();
        String table = "";
        for (ConfigValue<?> v : values) {
            String parent = v.path.contains(".") ? v.path.substring(0, v.path.lastIndexOf('.')) : "";
            if (!parent.equals(table)) {
                // 途中の節（[tweaks] など）の説明と見出しも出す
                String[] parts = parent.split("\\.");
                String prefix = "";
                for (int i = 0; i < parts.length; i++) {
                    prefix = prefix.isEmpty() ? parts[i] : prefix + "." + parts[i];
                    if (table.equals(prefix) || table.startsWith(prefix + ".")) {
                        continue;
                    }
                    String indent = tabs(i);
                    sb.append('\n');
                    appendComment(sb, indent, sectionComments.get(prefix));
                    sb.append(indent).append('[').append(prefix).append("]\n");
                }
                table = parent;
            }
            String indent = tabs(table.isEmpty() ? 0 : table.split("\\.").length);
            appendComment(sb, indent, v.comment);
            String range = v.rangeText();
            if (range != null) {
                sb.append(indent).append("#Range: ").append(range).append('\n');
            }
            sb.append(indent).append(v.key()).append(" = ").append(v.format()).append('\n');
        }
        return sb.toString().replaceFirst("^\\s+", "");
    }

    private static String tabs(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append('\t');
        }
        return sb.toString();
    }

    private static void appendComment(StringBuilder sb, String indent, String comment) {
        if (comment == null || comment.isEmpty()) {
            return;
        }
        for (String line : comment.split("\n")) {
            sb.append(indent).append('#').append(line).append('\n');
        }
    }

    // ===== TOML のかんたんな読み取り（このmodが書く形だけ） =====

    private static void parse(List<String> lines, Map<String, String> out) {
        String table = "";
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                table = line.substring(1, line.length() - 1).trim();
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = line.substring(0, eq).trim();
            if (key.length() >= 2 && key.startsWith("\"") && key.endsWith("\"")) {
                key = key.substring(1, key.length() - 1);
            }
            String value = stripComment(line.substring(eq + 1).trim());
            out.put(table.isEmpty() ? key : table + "." + key, value);
        }
    }

    private static String stripComment(String value) {
        if (value.startsWith("\"")) {
            boolean esc = false;
            for (int i = 1; i < value.length(); i++) {
                char c = value.charAt(i);
                if (esc) {
                    esc = false;
                } else if (c == '\\') {
                    esc = true;
                } else if (c == '"') {
                    return value.substring(0, i + 1);
                }
            }
            return value;
        }
        int hash = value.indexOf('#');
        return hash >= 0 ? value.substring(0, hash).trim() : value;
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') {
                sb.append("\\\"");
            } else if (c == '\\') {
                sb.append("\\\\");
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\r') {
                sb.append("\\r");
            } else if (c == '\t') {
                sb.append("\\t");
            } else if (c < 0x20) {
                sb.append(String.format("\\u%04X", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    static String unquote(String s) {
        if (s.startsWith("'") && s.endsWith("'") && s.length() >= 2) {
            return s.substring(1, s.length() - 1);
        }
        if (!s.startsWith("\"") || !s.endsWith("\"") || s.length() < 2) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < s.length() - 1; i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length() - 1) {
                char n = s.charAt(++i);
                if (n == 'n') {
                    sb.append('\n');
                } else if (n == 'r') {
                    sb.append('\r');
                } else if (n == 't') {
                    sb.append('\t');
                } else if (n == 'b') {
                    sb.append('\b');
                } else if (n == 'f') {
                    sb.append('\f');
                } else if (n == 'u') {
                    if (i + 4 < s.length()) {
                        sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                        i += 4;
                    }
                } else {
                    sb.append(n);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    // ===== 作り方 =====

    public static final class Builder {
        private final List<String> path = new ArrayList<>();
        private final List<ConfigValue<?>> values = new ArrayList<>();
        private final Map<String, String> sectionComments = new LinkedHashMap<>();
        private String comment;

        public Builder comment(String comment) {
            this.comment = comment;
            return this;
        }

        public Builder push(String name) {
            path.add(name);
            if (comment != null) {
                sectionComments.put(String.join(".", path), comment);
                comment = null;
            }
            return this;
        }

        public Builder pop() {
            if (!path.isEmpty()) {
                path.remove(path.size() - 1);
            }
            return this;
        }

        private <V extends ConfigValue<?>> V add(V v) {
            v.comment = comment;
            comment = null;
            values.add(v);
            return v;
        }

        private String key(String name) {
            return path.isEmpty() ? name : String.join(".", path) + "." + name;
        }

        public BooleanValue define(String name, boolean def) {
            return add(new BooleanValue(key(name), def));
        }

        public ConfigValue<String> define(String name, String def) {
            return add(new StringValue(key(name), def));
        }

        public IntValue defineInRange(String name, int def, int min, int max) {
            return add(new IntValue(key(name), def, min, max));
        }

        public DoubleValue defineInRange(String name, double def, double min, double max) {
            return add(new DoubleValue(key(name), def, min, max));
        }

        public ModConfigSpec build() {
            return new ModConfigSpec(new ArrayList<>(values), new LinkedHashMap<>(sectionComments));
        }
    }

    // ===== 値 =====

    public abstract static class ConfigValue<T> {
        final String path;
        final T def;
        String comment;
        ModConfigSpec spec;
        volatile T value;

        ConfigValue(String path, T def) {
            this.path = path;
            this.def = def;
            this.value = def;
        }

        public T get() {
            return value;
        }

        public void set(T v) {
            this.value = v == null ? def : clamp(v);
        }

        public void save() {
            if (spec != null) {
                spec.save();
            }
        }

        public T getDefault() {
            return def;
        }

        String key() {
            return path.substring(path.lastIndexOf('.') + 1);
        }

        void reset() {
            value = def;
        }

        T clamp(T v) {
            return v;
        }

        String rangeText() {
            return null;
        }

        abstract boolean parse(String text);

        abstract String format();
    }

    public static final class BooleanValue extends ConfigValue<Boolean> {
        BooleanValue(String path, boolean def) {
            super(path, def);
        }

        @Override
        boolean parse(String text) {
            String t = text.toLowerCase(Locale.ROOT);
            if (t.equals("true") || t.equals("false")) {
                value = t.equals("true");
                return true;
            }
            return false;
        }

        @Override
        String format() {
            return String.valueOf(value);
        }
    }

    static final class StringValue extends ConfigValue<String> {
        StringValue(String path, String def) {
            super(path, def);
        }

        @Override
        boolean parse(String text) {
            String s = unquote(text);
            if (s == null) {
                return false;
            }
            value = s;
            return true;
        }

        @Override
        String format() {
            return quote(value == null ? "" : value);
        }
    }

    public static final class IntValue extends ConfigValue<Integer> {
        private final int min, max;

        IntValue(String path, int def, int min, int max) {
            super(path, def);
            this.min = min;
            this.max = max;
        }

        @Override
        Integer clamp(Integer v) {
            return Math.max(min, Math.min(max, v));
        }

        @Override
        String rangeText() {
            return min + " ~ " + max;
        }

        @Override
        boolean parse(String text) {
            try {
                int v = Integer.parseInt(text.replace("_", ""));
                if (v < min || v > max) {
                    return false;
                }
                value = v;
                return true;
            } catch (NumberFormatException e) {
                return false;
            }
        }

        @Override
        String format() {
            return String.valueOf(value);
        }
    }

    public static final class DoubleValue extends ConfigValue<Double> {
        private final double min, max;

        DoubleValue(String path, double def, double min, double max) {
            super(path, def);
            this.min = min;
            this.max = max;
        }

        @Override
        Double clamp(Double v) {
            return Math.max(min, Math.min(max, v));
        }

        @Override
        String rangeText() {
            return min + " ~ " + max;
        }

        @Override
        boolean parse(String text) {
            try {
                double v = Double.parseDouble(text.replace("_", ""));
                if (Double.isNaN(v) || v < min || v > max) {
                    return false;
                }
                value = v;
                return true;
            } catch (NumberFormatException e) {
                return false;
            }
        }

        @Override
        String format() {
            return String.valueOf(value);
        }
    }
}
