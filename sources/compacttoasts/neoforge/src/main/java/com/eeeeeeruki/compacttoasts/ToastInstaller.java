package com.eeeeeeruki.compacttoasts;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.ToastComponent;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Minecraft が持っている ToastComponent を CompactToastComponent に差し替える。
 * Toast Control などほかのMODがあとから差し替え直した場合も、毎ティック確認して戻す。
 */
final class ToastInstaller {
    private static final int MAX_REINSTALLS = 20;

    private static Field toastField;
    private static boolean searched;
    private static boolean gaveUp;
    private static int installs;

    private ToastInstaller() {}

    static void install() {
        if (gaveUp) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        try {
            Field f = findField();
            if (f == null) return;
            Object current = f.get(mc);
            if (current instanceof CompactToastComponent) return;

            if (installs >= MAX_REINSTALLS) {
                gaveUp = true;
                CompactToasts.LOGGER.warn("Compact Toasts: another mod keeps replacing the toast display ({}), giving up",
                        current == null ? "null" : current.getClass().getName());
                return;
            }
            installs++;

            CompactToastComponent replacement = new CompactToastComponent(mc);
            if (current instanceof ToastComponent oldToasts) replacement.adopt(oldToasts);
            f.set(mc, replacement);
            if (mc.getToasts() == replacement) {
                if (current != null && current.getClass() != ToastComponent.class) {
                    CompactToasts.LOGGER.info("Compact Toasts: toast display replaced (was {})", current.getClass().getName());
                } else {
                    CompactToasts.LOGGER.info("Compact Toasts: toast display replaced");
                }
            } else {
                gaveUp = true;
                CompactToasts.LOGGER.warn("Compact Toasts: could not replace the toast display");
            }
        } catch (Throwable t) {
            gaveUp = true;
            CompactToasts.LOGGER.error("Compact Toasts: failed to replace the toast display", t);
        }
    }

    private static Field findField() {
        if (searched) return toastField;
        searched = true;
        for (Field f : Minecraft.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            if (f.getType() != ToastComponent.class) continue;
            f.setAccessible(true);
            toastField = f;
            return f;
        }
        gaveUp = true;
        CompactToasts.LOGGER.warn("Compact Toasts: toast field not found");
        return null;
    }
}
