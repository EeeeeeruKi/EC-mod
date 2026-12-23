//#file-if TOAST
package com.eeeeeeruki.minecrafttweak.client.toast;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.ToastComponent;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Minecraft が持っている ToastComponent を CompactToastComponent に差し替える。
 * Toast Control などほかのMODがあとから差し替え直した場合も、毎ティック確認して戻す。
 */
public final class ToastInstaller {
    private static final int MAX_REINSTALLS = 20;

    private static Field toastField;
    private static boolean searched;
    private static boolean gaveUp;
    private static int installs;

    private ToastInstaller() {}

    public static void tick() {
        install();
    }

    static void install() {
        if (gaveUp || !com.eeeeeeruki.minecrafttweak.feature.client.CompactToastsFeature.on()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        try {
            Field f = findField();
            if (f == null) return;
            Object current = f.get(mc);
            if (current instanceof CompactToastComponent) return;
            // 単体の Compact Toasts MOD が入っているときは、そちらに任せる
            if (current != null && current.getClass().getName().startsWith("com.eeeeeeruki.compacttoasts.")) return;

            if (installs >= MAX_REINSTALLS) {
                gaveUp = true;
                com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.warn("twEEk compact toasts: another mod keeps replacing the toast display ({}), giving up",
                        current == null ? "null" : current.getClass().getName());
                return;
            }
            installs++;

            CompactToastComponent replacement = new CompactToastComponent(mc);
            if (current instanceof ToastComponent oldToasts) replacement.adopt(oldToasts);
            f.set(mc, replacement);
            if (mc.getToasts() == replacement) {
                if (current != null && current.getClass() != ToastComponent.class) {
                    com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.info("twEEk compact toasts: toast display replaced (was {})", current.getClass().getName());
                } else {
                    com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.info("twEEk compact toasts: toast display replaced");
                }
            } else {
                gaveUp = true;
                com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.warn("twEEk compact toasts: could not replace the toast display");
            }
        } catch (Throwable t) {
            gaveUp = true;
            com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.error("twEEk compact toasts: failed to replace the toast display", t);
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
        com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.warn("twEEk compact toasts: toast field not found");
        return null;
    }
}
