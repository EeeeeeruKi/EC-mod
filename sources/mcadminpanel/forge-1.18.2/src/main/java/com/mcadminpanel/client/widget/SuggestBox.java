package com.mcadminpanel.client.widget;

import com.mcadminpanel.client.compat.HintEditBox;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * An edit box that completes from a list of candidates: the best match is shown as grey ghost text,
 * Tab accepts it and Up/Down cycle through the other matches. Namespaced ids match on their path too,
 * so typing "speed" finds "minecraft:speed".
 */
public class SuggestBox extends HintEditBox {
    private static final int MAX_MATCHES = 100;
    private final Supplier<? extends Collection<String>> source;
    private final Consumer<String> onChange;
    private List<String> matches = List.of();
    private int index;

    public SuggestBox(Font font, int width, Component name, Supplier<? extends Collection<String>> source,
                      Consumer<String> onChange) {
        super(font, 0, 0, width, 18, name);
        this.source = source;
        this.onChange = onChange;
        setMaxLength(32767);
        setResponder(v -> {
            updateMatches();
            this.onChange.accept(v);
        });
    }

    private void updateMatches() {
        String t = getValue().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        List<String> pathMatches = new ArrayList<>();
        for (String s : source.get()) {
            String l = s.toLowerCase(Locale.ROOT);
            if (l.startsWith(t)) out.add(s);
            else if (!t.isEmpty() && l.contains(":") && l.substring(l.indexOf(':') + 1).startsWith(t)) pathMatches.add(s);
            else if (t.length() >= 3 && l.contains(t)) pathMatches.add(s);
            if (out.size() >= MAX_MATCHES) break;
        }
        out.sort(String::compareTo);
        pathMatches.sort(String::compareTo);
        out.addAll(pathMatches);
        matches = out.size() > MAX_MATCHES ? out.subList(0, MAX_MATCHES) : out;
        index = 0;
        showSuggestion();
    }

    private void showSuggestion() {
        if (matches.isEmpty() || !isFocused()) {
            setSuggestion(null);
            return;
        }
        String value = getValue();
        String m = matches.get(index);
        String hint = matches.size() > 1 ? "  (" + (index + 1) + "/" + matches.size() + ")" : "";
        if (m.toLowerCase(Locale.ROOT).startsWith(value.toLowerCase(Locale.ROOT))) {
            setSuggestion(m.substring(value.length()) + hint);
        } else {
            setSuggestion(" → " + m + hint);
        }
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (focused && matches.isEmpty()) updateMatches();
        showSuggestion();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (isFocused() && !matches.isEmpty()) {
            if (keyCode == GLFW.GLFW_KEY_TAB) {
                String m = matches.get(index);
                if (!m.equals(getValue())) {
                    setValue(m);
                    moveCursorToEnd();
                    return true;
                }
                return false;
            }
            if (keyCode == GLFW.GLFW_KEY_DOWN || keyCode == GLFW.GLFW_KEY_UP) {
                int d = keyCode == GLFW.GLFW_KEY_DOWN ? 1 : -1;
                index = Math.floorMod(index + d, matches.size());
                showSuggestion();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
