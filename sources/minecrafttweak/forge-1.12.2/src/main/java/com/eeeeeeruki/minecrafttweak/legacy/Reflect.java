package com.eeeeeeruki.minecrafttweak.legacy;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * 1.12.2 で mixin の代わりに使う、フィールドやメソッドの取り出し。
 * 遊ぶときの名前（SRG: field_xxx）と、開発のときの名前（MCP）の両方を試す。
 */
public final class Reflect {
    private Reflect() {
    }

    public static Field field(Class<?> owner, String srg, String mcp) {
        for (String name : new String[]{srg, mcp}) {
            try {
                Field f = owner.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable t) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not open {}.{}", owner.getName(), name, t);
                return null;
            }
        }
        MinecraftTweak.LOGGER.warn("minEcraft twEEk: no field {} / {} in {}", srg, mcp, owner.getName());
        return null;
    }

    public static Method method(Class<?> owner, String srg, String mcp, Class<?>... params) {
        for (String name : new String[]{srg, mcp}) {
            try {
                Method m = owner.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    public static Object get(Field f, Object owner) {
        try {
            return f == null ? null : f.get(owner);
        } catch (IllegalAccessException e) {
            return null;
        }
    }

    public static int getInt(Field f, Object owner, int fallback) {
        try {
            return f == null ? fallback : f.getInt(owner);
        } catch (IllegalAccessException e) {
            return fallback;
        }
    }

    public static boolean setInt(Field f, Object owner, int value) {
        try {
            if (f == null) {
                return false;
            }
            f.setInt(owner, value);
            return true;
        } catch (IllegalAccessException e) {
            return false;
        }
    }
}
