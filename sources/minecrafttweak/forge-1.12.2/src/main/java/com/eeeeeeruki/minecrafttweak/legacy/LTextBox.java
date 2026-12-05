package com.eeeeeeruki.minecrafttweak.legacy;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiTextField;

/** 1.12.2 の入力欄に、新しい版の EditBox と同じ名前の操作とツールチップを足したもの。 */
public class LTextBox extends GuiTextField {
    private static int nextId = 5000;
    public Component tooltip;

    public LTextBox(FontRenderer font, int x, int y, int width, int height) {
        super(nextId++, font, x, y, width, height);
    }

    public String getValue() {
        return getText();
    }

    public void setValue(String value) {
        setText(value == null ? "" : value);
        setCursorPositionZero();
    }

    public void setMaxLength(int length) {
        setMaxStringLength(length);
    }

    public boolean isHovered(int mouseX, int mouseY) {
        return getVisible() && mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
    }
}
