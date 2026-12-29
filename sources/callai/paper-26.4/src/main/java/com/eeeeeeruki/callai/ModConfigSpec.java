package com.eeeeeeruki.callai;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/**
 * NeoForge の ModConfigSpec と同じ書き方で、plugins/CallAI/config.yml を読み書きします。
 */
public final class ModConfigSpec {
    private static final List<ConfigValue<?>> VALUES = new ArrayList<>();
    private static YamlConfiguration yaml = new YamlConfiguration();
    private static File file;

    private ModConfigSpec() {}

    /** 設定ファイルを読み込み、足りない項目は最初の値とコメントを書き足します */
    public static synchronized void load(File f) {
        file = f;
        yaml = new YamlConfiguration();
        if (f.exists()) {
            try {
                yaml.load(f);
            } catch (Exception e) {
                CallAI.LOGGER.error("[Call AI] config.yml を読めませんでした。最初の設定で動かします: {}", e.toString());
                yaml = new YamlConfiguration();
                SafeFile.broken(f.toPath());
            }
        }
        boolean changed = !f.exists();
        for (ConfigValue<?> v : VALUES) {
            if (!yaml.contains(v.path)) {
                yaml.set(v.path, v.def);
                changed = true;
            }
            if (!v.comment.isEmpty()) yaml.setComments(v.path, v.comment);
        }
        if (changed) saveFile();
    }

    private static synchronized void saveFile() {
        if (file == null) return;
        try {
            file.getParentFile().mkdirs();
            SafeFile.write(file.toPath(), yaml.saveToString());
        } catch (Exception e) {
            CallAI.LOGGER.warn("[Call AI] 設定ファイルを保存できませんでした: {}", e.toString());
        }
    }

    public static final class Builder {
        private final Deque<String> path = new ArrayDeque<>();
        private List<String> comment = List.of();

        public Builder comment(String... lines) {
            List<String> out = new ArrayList<>();
            for (String l : lines) out.addAll(Arrays.asList(l.split("\n")));
            comment = out;
            return this;
        }

        public Builder push(String name) {
            path.addLast(name);
            return this;
        }

        public Builder pop() {
            path.pollLast();
            return this;
        }

        private String key(String name) {
            if (path.isEmpty()) return name;
            return String.join(".", path) + "." + name;
        }

        private <V extends ConfigValue<?>> V add(V v) {
            v.comment = comment;
            comment = List.of();
            VALUES.add(v);
            return v;
        }

        public <T> ConfigValue<T> define(String name, T def) {
            return add(new ConfigValue<>(key(name), def));
        }

        public BooleanValue define(String name, boolean def) {
            return add(new BooleanValue(key(name), def));
        }

        public IntValue defineInRange(String name, int def, int min, int max) {
            return add(new IntValue(key(name), def, min, max));
        }

        public ModConfigSpec build() {
            return new ModConfigSpec();
        }
    }

    public static class ConfigValue<T> {
        final String path;
        final T def;
        List<String> comment = List.of();

        ConfigValue(String path, T def) {
            this.path = path;
            this.def = def;
        }

        @SuppressWarnings("unchecked")
        public T get() {
            Object o;
            synchronized (ModConfigSpec.class) {
                o = yaml.get(path, def);
            }
            if (def instanceof String) return (T) (o == null ? def : String.valueOf(o));
            if (o == null || !def.getClass().isInstance(o)) return def;
            return (T) o;
        }

        public void set(T value) {
            synchronized (ModConfigSpec.class) {
                yaml.set(path, value);
            }
        }

        public void save() {
            saveFile();
        }
    }

    public static final class IntValue extends ConfigValue<Integer> {
        private final int min;
        private final int max;

        IntValue(String path, int def, int min, int max) {
            super(path, def);
            this.min = min;
            this.max = max;
        }

        @Override
        public Integer get() {
            Object o;
            synchronized (ModConfigSpec.class) {
                o = yaml.get(path, def);
            }
            int v = o instanceof Number n ? n.intValue() : def;
            if (v < min || v > max) return def;
            return v;
        }
    }

    public static final class BooleanValue extends ConfigValue<Boolean> {
        BooleanValue(String path, boolean def) {
            super(path, def);
        }

        @Override
        public Boolean get() {
            Object o;
            synchronized (ModConfigSpec.class) {
                o = yaml.get(path, def);
            }
            if (o instanceof Boolean b) return b;
            if (o instanceof String s) return Boolean.parseBoolean(s);
            return def;
        }
    }
}
