package com.eeeeeeruki.minecrafttweak.legacy;

import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.Style;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;

/**
 * 1.12.2 版のための、新しい版の Component に近い形の入れ物。
 * 全部の版で同じソース（core の設定コードなど）を使うために、中身は 1.12.2 の ITextComponent。
 */
public final class Component {
    private final ITextComponent text;

    public Component(ITextComponent text) {
        this.text = text;
    }

    public static Component literal(String text) {
        return new Component(new TextComponentString(text == null ? "" : text));
    }

    public static Component empty() {
        return literal("");
    }

    public static Component translatable(String key, Object... args) {
        Object[] converted = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            converted[i] = args[i] instanceof Component ? ((Component) args[i]).text : args[i];
        }
        return new Component(new TextComponentTranslation(key, converted));
    }

    public static Component of(ITextComponent text) {
        return new Component(text);
    }

    /** 色や太字などをつける（新しい版の withStyle(ChatFormatting...) と同じ）。 */
    public Component withStyle(TextFormatting... formats) {
        Style style = text.getStyle();
        for (TextFormatting f : formats) {
            apply(style, f);
        }
        return this;
    }

    static void apply(Style style, TextFormatting f) {
        switch (f) {
            case BOLD -> style.setBold(true);
            case ITALIC -> style.setItalic(true);
            case UNDERLINE -> style.setUnderlined(true);
            case STRIKETHROUGH -> style.setStrikethrough(true);
            case OBFUSCATED -> style.setObfuscated(true);
            case RESET -> {
                style.setColor(null);
                style.setBold(false);
                style.setItalic(false);
                style.setUnderlined(false);
                style.setStrikethrough(false);
                style.setObfuscated(false);
            }
            default -> style.setColor(f);
        }
    }

    public Component append(Component other) {
        text.appendSibling(other.text);
        return this;
    }

    public Component append(String other) {
        text.appendText(other);
        return this;
    }

    public Component copy() {
        return new Component(text.createCopy());
    }

    public String getString() {
        return text.getUnformattedText();
    }

    /** 色などの記号（§）つきの文字。画面に描くときに使う。 */
    public String getFormatted() {
        return text.getFormattedText();
    }

    public Style getStyle() {
        return text.getStyle();
    }

    public ITextComponent toVanilla() {
        return text;
    }

    @Override
    public String toString() {
        return getString();
    }
}
