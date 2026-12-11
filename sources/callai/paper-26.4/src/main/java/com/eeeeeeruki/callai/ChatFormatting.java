package com.eeeeeeruki.callai;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

/** バニラの ChatFormatting の代わり（Adventure の色・飾りに直します） */
public enum ChatFormatting {
    BLACK(NamedTextColor.BLACK), DARK_BLUE(NamedTextColor.DARK_BLUE), DARK_GREEN(NamedTextColor.DARK_GREEN),
    DARK_AQUA(NamedTextColor.DARK_AQUA), DARK_RED(NamedTextColor.DARK_RED), DARK_PURPLE(NamedTextColor.DARK_PURPLE),
    GOLD(NamedTextColor.GOLD), GRAY(NamedTextColor.GRAY), DARK_GRAY(NamedTextColor.DARK_GRAY), BLUE(NamedTextColor.BLUE),
    GREEN(NamedTextColor.GREEN), AQUA(NamedTextColor.AQUA), RED(NamedTextColor.RED), LIGHT_PURPLE(NamedTextColor.LIGHT_PURPLE),
    YELLOW(NamedTextColor.YELLOW), WHITE(NamedTextColor.WHITE),
    OBFUSCATED(TextDecoration.OBFUSCATED), BOLD(TextDecoration.BOLD), STRIKETHROUGH(TextDecoration.STRIKETHROUGH),
    UNDERLINE(TextDecoration.UNDERLINED), ITALIC(TextDecoration.ITALIC), RESET((NamedTextColor) null);

    final NamedTextColor color;
    final TextDecoration decoration;

    ChatFormatting(NamedTextColor color) {
        this.color = color;
        this.decoration = null;
    }

    ChatFormatting(TextDecoration decoration) {
        this.color = null;
        this.decoration = decoration;
    }
}
