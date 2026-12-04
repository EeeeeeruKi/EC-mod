//#file-if MC<11903
package com.eeeeeeruki.minecrafttweak.compat;

import net.minecraft.network.chat.Component;

/** 1.19.3 より前の版のための、1.19.3 の Tooltip と同じ使い方ができる入れ物（ボタンの説明の文字）。 */
public final class Tooltip {
    final Component text;

    private Tooltip(Component text) {
        this.text = text;
    }

    public static Tooltip create(Component text) {
        return new Tooltip(text);
    }

    public static Tooltip create(Component text, Component narration) {
        return new Tooltip(text);
    }
}
