package com.mcadminpanel.data;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps config lists small enough to send. A single string longer than {@code FriendlyByteBuf}'s limit makes the
 * packet fail to encode (and the player gets disconnected), and a whole packet over 1 MiB is rejected on Forge.
 */
public final class PayloadLimits {
    /** Longest value or comment sent as-is; longer ones are cut and shown read-only. */
    public static final int MAX_TEXT = 8192;
    /** Rough upper bound for the entries of one packet, in bytes. */
    public static final int BUDGET = 700_000;
    /** Most entries sent for a single config file. */
    public static final int MAX_ENTRIES_PER_FILE = 500;

    private PayloadLimits() {
    }

    public static String clip(String s) {
        return s.length() <= MAX_TEXT ? s : s.substring(0, MAX_TEXT);
    }

    private static int bytes(String s) {
        return Math.min(s.length(), MAX_TEXT) * (s.chars().allMatch(c -> c < 0x80) ? 1 : 3) + 3;
    }

    /** Approximate encoded size of an entry. */
    public static int size(ConfigEntryData e) {
        int n = 16 + bytes(e.modId()) + bytes(e.fileName()) + bytes(e.type()) + bytes(e.value()) + bytes(e.defaultValue())
                + bytes(e.min()) + bytes(e.max()) + bytes(e.comment()) + bytes(e.translationKey()) + bytes(e.restart());
        for (String p : e.path()) n += bytes(p);
        for (String v : e.enumValues()) n += bytes(v);
        return n;
    }

    public static int size(List<ConfigEntryData> entries) {
        int n = 0;
        for (ConfigEntryData e : entries) n += size(e);
        return n;
    }

    /**
     * Fits {@code entries} into {@code budget} bytes: first drops comments (they are only shown in tooltips), then
     * leaves out the entries that no longer fit.
     */
    public static List<ConfigEntryData> fit(List<ConfigEntryData> entries, int budget) {
        if (size(entries) <= budget) return entries;
        List<ConfigEntryData> out = new ArrayList<>(entries.size());
        int used = 0;
        for (ConfigEntryData e : entries) {
            ConfigEntryData small = e.withoutComment();
            int n = size(small);
            if (used + n > budget) break;
            out.add(small);
            used += n;
        }
        return out;
    }
}
