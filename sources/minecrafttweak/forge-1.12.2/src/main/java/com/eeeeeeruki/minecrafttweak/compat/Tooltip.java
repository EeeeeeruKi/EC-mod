package com.eeeeeeruki.minecrafttweak.compat;

import com.eeeeeeruki.minecrafttweak.legacy.Component;

/** 新しい版の Tooltip.create と同じ書き方のための入れ物（1.12.2 版では文をそのまま持つ）。 */
public final class Tooltip {
    private Tooltip() {
    }

    public static Component create(Component text) {
        return text;
    }
}
