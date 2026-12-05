package com.eeeeeeruki.minecrafttweak.client.feature;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundManager;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** 音の仕組み（OpenAL）が使える状態か（1.12.2 版: SoundManager の loaded を見る）。 */
public final class SoundReady {
    private static Field managerField;
    private static Field loadedField;
    private static boolean lookedUp;

    private SoundReady() {
    }

    public static boolean ready() {
        Minecraft mc = Minecraft.getMinecraft();
        try {
            if (!lookedUp) {
                lookedUp = true;
                for (Field f : SoundHandler.class.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType() == SoundManager.class) {
                        f.setAccessible(true);
                        managerField = f;
                        break;
                    }
                }
                for (Field f : SoundManager.class.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType() == boolean.class) {
                        f.setAccessible(true);
                        loadedField = f;
                        break;
                    }
                }
            }
            if (managerField == null || loadedField == null || mc.getSoundHandler() == null) {
                return false;
            }
            Object manager = managerField.get(mc.getSoundHandler());
            return manager != null && loadedField.getBoolean(manager);
        } catch (Throwable t) {
            return false;
        }
    }
}
