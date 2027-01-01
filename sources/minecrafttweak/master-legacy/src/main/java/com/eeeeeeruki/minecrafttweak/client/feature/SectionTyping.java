package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.SectionCodesFeature;
import com.eeeeeeruki.minecrafttweak.legacy.Reflect;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.ChatAllowedCharacters;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.input.Keyboard;

import java.lang.reflect.Field;

/**
 * セクションの有効化（1.12.2 版）。mixin がないので、チャット欄に「§」が打たれたときと、「§」の入った文が
 * 貼り付けられたときに、入力欄の文を直接書きかえる。
 */
public final class SectionTyping {
    private static final Field INPUT = Reflect.field(GuiChat.class, "field_146415_a", "inputField");
    private static boolean registered;

    private SectionTyping() {
    }

    public static void register() {
        if (!registered) {
            registered = true;
            MinecraftForge.EVENT_BUS.register(new Handler());
        }
    }

    public static final class Handler {
        @SubscribeEvent
        public void onKey(GuiScreenEvent.KeyboardInputEvent.Pre event) {
            if (!(event.getGui() instanceof GuiChat) || !SectionCodesFeature.on()) {
                return;
            }
            int key = Keyboard.getEventKey();
            boolean pressed = Keyboard.getEventKeyState();
            String added = null;
            if (Keyboard.getEventCharacter() == '\u00a7' && (pressed || key == 0)) {
                added = "\u00a7";
            } else if (pressed && GuiScreen.isKeyComboCtrlV(key)) {
                String clip = GuiScreen.getClipboardString();
                if (SectionCodesFeature.has(clip)) {
                    added = clip;
                }
            }
            Object field = added == null ? null : Reflect.get(INPUT, event.getGui());
            if (field instanceof GuiTextField) {
                insert((GuiTextField) field, added);
                event.setCanceled(true);
            }
        }
    }

    private static void insert(GuiTextField field, String added) {
        StringBuilder clean = new StringBuilder();
        for (char c : added.toCharArray()) {
            if (c == '\u00a7' || ChatAllowedCharacters.isAllowedCharacter(c)) {
                clean.append(c);
            }
        }
        String text = field.getText();
        int start = Math.min(field.getCursorPosition(), field.getSelectionEnd());
        int end = Math.max(field.getCursorPosition(), field.getSelectionEnd());
        int room = field.getMaxStringLength() - (text.length() - (end - start));
        if (room <= 0) {
            return;
        }
        String part = clean.length() > room ? clean.substring(0, room) : clean.toString();
        field.setText(text.substring(0, start) + part + text.substring(end));
        field.setCursorPosition(start + part.length());
    }
}
