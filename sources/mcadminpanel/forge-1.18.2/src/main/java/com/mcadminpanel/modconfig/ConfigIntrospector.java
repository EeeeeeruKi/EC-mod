package com.mcadminpanel.modconfig;

import com.mcadminpanel.Txt;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.mcadminpanel.data.ConfigEntryData;
import com.mcadminpanel.data.ConfigEntryData.Kind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ConfigTracker;
import net.minecraftforge.fml.config.ModConfig;
import org.jetbrains.annotations.Nullable;

/** Walks {@link ForgeConfigSpec}s registered through Forge and turns them into editable {@link ConfigEntryData}. */
public final class ConfigIntrospector {
    private ConfigIntrospector() {
    }

    public static List<ConfigEntryData> collect(ModConfig.Type type) {
        List<ConfigEntryData> out = new ArrayList<>();
        for (ModConfig config : ConfigTracker.INSTANCE.configSets().getOrDefault(type, java.util.Set.of())) {
            out.addAll(collect(config));
        }
        return out;
    }

    public static List<ConfigEntryData> collect(ModConfig config) {
        List<ConfigEntryData> out = new ArrayList<>();
        if (!(config.getSpec() instanceof ForgeConfigSpec spec)) {
            return out;
        }
        walk(config, spec, spec.getValues(), out);
        return out;
    }

    private static void walk(ModConfig config, ForgeConfigSpec spec, UnmodifiableConfig values, List<ConfigEntryData> out) {
        for (Map.Entry<String, Object> e : values.valueMap().entrySet()) {
            if (e.getValue() instanceof ForgeConfigSpec.ConfigValue<?> cv) {
                out.add(describe(config, spec, cv));
            } else if (e.getValue() instanceof UnmodifiableConfig sub) {
                walk(config, spec, sub, out);
            }
        }
    }

    /** The spec of a value. Forge keeps these in a parallel tree keyed by the same path. */
    @Nullable
    private static ForgeConfigSpec.ValueSpec specOf(ForgeConfigSpec spec, ForgeConfigSpec.ConfigValue<?> cv) {
        Object o = spec.getSpec().get(cv.getPath());
        return o instanceof ForgeConfigSpec.ValueSpec vs ? vs : null;
    }

    private static String restartOf(@Nullable ForgeConfigSpec.ValueSpec vs) {
        return vs != null && vs.needsWorldRestart() ? "WORLD" : "NONE";
    }

    private static ConfigEntryData describe(ModConfig config, ForgeConfigSpec spec, ForgeConfigSpec.ConfigValue<?> cv) {
        ForgeConfigSpec.ValueSpec vs = specOf(spec, cv);
        Object def = defaultOf(spec, cv);
        Kind kind = kindOf(def);
        boolean loaded = spec.isLoaded();
        Object current = loaded ? safeGetRaw(cv) : def;

        String min = "";
        String max = "";
        // Range is a private class on 1.18.2; its toString is "min ~ max", "> min" or "< max"
        Object range = vs == null ? null : vs.getRange();
        if (range != null) {
            String r = range.toString().trim();
            if (r.contains(" ~ ")) {
                min = r.substring(0, r.indexOf(" ~ ")).trim();
                max = r.substring(r.indexOf(" ~ ") + 3).trim();
            } else if (r.startsWith(">")) {
                min = r.substring(1).trim();
            } else if (r.startsWith("<")) {
                max = r.substring(1).trim();
            }
        }

        List<String> enumValues = List.of();
        if (def instanceof Enum<?> en) {
            enumValues = Arrays.stream(en.getDeclaringClass().getEnumConstants()).map(c -> ((Enum<?>) c).name()).toList();
        }

        boolean editable = loaded
                && kind != Kind.OTHER
                && (kind != Kind.LIST || isSimpleList(def) && isSimpleList(current));

        return new ConfigEntryData(
                config.getModId(),
                config.getFileName(),
                config.getType().name(),
                cv.getPath(),
                kind,
                format(current),
                format(def),
                min,
                max,
                enumValues,
                vs == null ? "" : Objects.requireNonNullElse(vs.getComment(), ""),
                vs == null ? "" : Objects.requireNonNullElse(vs.getTranslationKey(), ""),
                restartOf(vs),
                editable);
    }

    @Nullable
    private static Object safeGetRaw(ForgeConfigSpec.ConfigValue<?> cv) {
        try {
            return cv.get();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** ConfigValue.getDefault does not exist on 1.18.2; the default lives in the value's spec. */
    @Nullable
    private static Object defaultOf(ForgeConfigSpec spec, ForgeConfigSpec.ConfigValue<?> cv) {
        ForgeConfigSpec.ValueSpec vs = specOf(spec, cv);
        return vs == null ? null : vs.getDefault();
    }

    private static Kind kindOf(@Nullable Object o) {
        if (o instanceof Boolean) return Kind.BOOL;
        if (o instanceof Integer) return Kind.INT;
        if (o instanceof Long) return Kind.LONG;
        if (o instanceof Double || o instanceof Float) return Kind.DOUBLE;
        if (o instanceof Enum<?>) return Kind.ENUM;
        if (o instanceof String) return Kind.STRING;
        if (o instanceof List<?>) return Kind.LIST;
        return Kind.OTHER;
    }

    /** A list can be edited as comma-separated text if every element is a string or number. */
    private static boolean isSimpleList(@Nullable Object o) {
        if (!(o instanceof List<?> list)) return false;
        for (Object el : list) {
            if (!(el instanceof String) && !(el instanceof Number) && !(el instanceof Boolean)) return false;
        }
        return true;
    }

    public static String format(@Nullable Object o) {
        if (o == null) return "";
        if (o instanceof Enum<?> en) return en.name();
        if (o instanceof List<?> list) {
            List<String> parts = new ArrayList<>();
            for (Object el : list) parts.add(String.valueOf(el));
            return String.join(", ", parts);
        }
        return String.valueOf(o);
    }

    /** Result of an attempt to change a config value. {@code message} is shown to the user. */
    public record ApplyResult(boolean ok, Component message) {
    }

    /** Parses {@code text}, validates it against the spec and saves it to disk. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static ApplyResult apply(String fileName, List<String> path, String text, @Nullable ModConfig.Type requiredType) {
        ModConfig config = ConfigTracker.INSTANCE.fileMap().get(fileName);
        if (config == null || !(config.getSpec() instanceof ForgeConfigSpec spec)) {
            return new ApplyResult(false, Txt.translatable("mcadminpanel.config.error.not_found", fileName));
        }
        if (requiredType != null && config.getType() != requiredType) {
            return new ApplyResult(false, Txt.translatable("mcadminpanel.config.error.wrong_type", fileName));
        }
        if (!spec.isLoaded()) {
            return new ApplyResult(false, Txt.translatable("mcadminpanel.config.error.not_loaded", fileName));
        }
        Object found = spec.getValues().get(path);
        if (!(found instanceof ForgeConfigSpec.ConfigValue<?> cv)) {
            return new ApplyResult(false, Txt.translatable("mcadminpanel.config.error.not_found", String.join(".", path)));
        }
        Object parsed;
        try {
            parsed = parse(defaultOf(spec, cv), safeGetRaw(cv), text);
        } catch (IllegalArgumentException e) {
            return new ApplyResult(false, Txt.translatable("mcadminpanel.config.error.parse", text));
        }
        ForgeConfigSpec.ValueSpec vs = specOf(spec, cv);
        if (vs != null && !vs.test(parsed)) {
            return new ApplyResult(false, Txt.translatable("mcadminpanel.config.error.invalid", text));
        }
        ((ForgeConfigSpec.ConfigValue) cv).set(parsed);
        spec.save();
        String key = !restartOf(vs).equals("WORLD")
                ? "mcadminpanel.config.saved"
                : "mcadminpanel.config.saved_restart";
        return new ApplyResult(true, Txt.translatable(key, String.join(".", path), format(parsed)));
    }

    private static Object parse(Object def, @Nullable Object current, String text) {
        String t = text.trim();
        if (def instanceof Boolean) {
            if (t.equalsIgnoreCase("true")) return Boolean.TRUE;
            if (t.equalsIgnoreCase("false")) return Boolean.FALSE;
            throw new IllegalArgumentException(t);
        }
        if (def instanceof Integer) return Integer.parseInt(t);
        if (def instanceof Long) return Long.parseLong(t);
        if (def instanceof Double) return Double.parseDouble(t);
        if (def instanceof Float) return Float.parseFloat(t);
        if (def instanceof Enum<?> en) {
            for (Object c : en.getDeclaringClass().getEnumConstants()) {
                if (((Enum<?>) c).name().equalsIgnoreCase(t)) return c;
            }
            throw new IllegalArgumentException(t);
        }
        if (def instanceof String) return text;
        if (def instanceof List<?> defList) {
            Object sample = firstOf(current instanceof List<?> l ? l : List.of());
            if (sample == null) sample = firstOf(defList);
            List<Object> out = new ArrayList<>();
            if (t.isEmpty()) return out;
            for (String part : t.split(",")) {
                String p = part.trim();
                if (sample instanceof Integer) out.add(Integer.parseInt(p));
                else if (sample instanceof Long) out.add(Long.parseLong(p));
                else if (sample instanceof Double) out.add(Double.parseDouble(p));
                else if (sample instanceof Boolean) out.add(Boolean.parseBoolean(p));
                else out.add(p);
            }
            return out;
        }
        throw new IllegalArgumentException(t);
    }

    @Nullable
    private static Object firstOf(List<?> list) {
        return list.isEmpty() ? null : list.get(0);
    }
}
