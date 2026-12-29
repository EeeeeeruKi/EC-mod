package com.mcadminpanel.data;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * A single value of a {@code ModConfigSpec}, flattened so it can be shown in the UI and sent over the network.
 * Values are carried as strings; {@link #kind} says how to parse them.
 */
public record ConfigEntryData(
        String modId,
        String fileName,
        String type,
        List<String> path,
        Kind kind,
        String value,
        String defaultValue,
        String min,
        String max,
        List<String> enumValues,
        String comment,
        String translationKey,
        String restart,
        boolean editable) {

    public enum Kind {
        BOOL, INT, LONG, DOUBLE, ENUM, STRING, LIST, OTHER
    }

    public String dottedPath() {
        return String.join(".", path);
    }

    public boolean isModified() {
        return !value.equals(defaultValue);
    }

    public ConfigEntryData withValue(String newValue) {
        return new ConfigEntryData(modId, fileName, type, path, kind, newValue, defaultValue, min, max, enumValues,
                comment, translationKey, restart, editable);
    }

    public ConfigEntryData readOnly() {
        return new ConfigEntryData(modId, fileName, type, path, kind, value, defaultValue, min, max, enumValues,
                comment, translationKey, restart, false);
    }

    public ConfigEntryData withoutComment() {
        return comment.isEmpty() ? this : new ConfigEntryData(modId, fileName, type, path, kind, value, defaultValue,
                min, max, enumValues, "", translationKey, restart, editable);
    }

    public static final StreamCodec<FriendlyByteBuf, ConfigEntryData> STREAM_CODEC = StreamCodec.of(
            (buf, e) -> {
                // very long values (e.g. huge lists) would not fit in a packet string: send them cut and read-only
                String value = PayloadLimits.clip(e.value);
                String def = PayloadLimits.clip(e.defaultValue);
                boolean cut = value.length() != e.value.length() || def.length() != e.defaultValue.length();
                buf.writeUtf(PayloadLimits.clip(e.modId));
                buf.writeUtf(PayloadLimits.clip(e.fileName));
                buf.writeUtf(e.type);
                writeList(buf, e.path);
                buf.writeEnum(e.kind);
                buf.writeUtf(value, Short.MAX_VALUE);
                buf.writeUtf(def, Short.MAX_VALUE);
                buf.writeUtf(PayloadLimits.clip(e.min));
                buf.writeUtf(PayloadLimits.clip(e.max));
                writeList(buf, e.enumValues);
                buf.writeUtf(PayloadLimits.clip(e.comment), Short.MAX_VALUE);
                buf.writeUtf(PayloadLimits.clip(e.translationKey));
                buf.writeUtf(e.restart);
                buf.writeBoolean(e.editable && !cut);
            },
            buf -> new ConfigEntryData(
                    buf.readUtf(), buf.readUtf(), buf.readUtf(), readList(buf), buf.readEnum(Kind.class),
                    buf.readUtf(Short.MAX_VALUE), buf.readUtf(Short.MAX_VALUE), buf.readUtf(), buf.readUtf(),
                    readList(buf), buf.readUtf(Short.MAX_VALUE), buf.readUtf(), buf.readUtf(), buf.readBoolean()));

    private static void writeList(FriendlyByteBuf buf, List<String> list) {
        buf.writeVarInt(list.size());
        for (String s : list) buf.writeUtf(PayloadLimits.clip(s));
    }

    private static List<String> readList(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<String> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(buf.readUtf());
        }
        return out;
    }
}
