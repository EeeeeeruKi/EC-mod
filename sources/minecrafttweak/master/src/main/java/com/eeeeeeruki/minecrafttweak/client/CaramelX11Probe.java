//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.feature.fixes.CaramelChatFixFeature;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * caramelChat の修正の中身。caramelChat が X11 用のネイティブ部品を読み込むとき（Native.load）に呼ばれる。
 * XIM（日本語入力などの仕組み）が開けないときは、何もしない部品を返して、libX11 の中で落ちるのを防ぐ。
 */
public final class CaramelX11Probe {
    private CaramelX11Probe() {
    }

    private static final int LC_CTYPE = 0; // glibc

    public interface X11 extends Library {
        Pointer XOpenDisplay(String name);

        int XCloseDisplay(Pointer display);

        Pointer XSetLocaleModifiers(String modifiers);

        Pointer XOpenIM(Pointer display, Pointer db, Pointer resName, Pointer resClass);

        int XCloseIM(Pointer im);
    }

    public interface LibC extends Library {
        String setlocale(int category, String locale);
    }

    @SuppressWarnings("unchecked")
    public static <T extends Library> T load(String path, Class<T> type) {
        if (CaramelChatFixFeature.active() && !ximAvailable()) {
            com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.warn(
                    "minEcraft twEEk: XIM (input method) is not available, so caramelChat's X11 driver was replaced with a no-op one to avoid a crash.");
            return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> noop(proxy, method, args));
        }
        return Native.load(path, type);
    }

    private static Object noop(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "toString":
                return "minEcraft twEEk no-op caramelChat X11 driver";
            case "hashCode":
                return System.identityHashCode(proxy);
            case "equals":
                return args != null && args.length == 1 && args[0] == proxy;
            default:
                break;
        }
        Class<?> r = method.getReturnType();
        if (r == boolean.class) {
            return false;
        }
        if (r == int.class || r == short.class || r == byte.class || r == char.class) {
            return r == char.class ? (Object) (char) 0 : r == short.class ? (Object) (short) 0 : r == byte.class ? (Object) (byte) 0 : (Object) 0;
        }
        if (r == long.class) {
            return 0L;
        }
        if (r == float.class) {
            return 0f;
        }
        if (r == double.class) {
            return 0d;
        }
        return null;
    }

    /**
     * caramelChat のネイティブ部品と同じ手順（ロケールを環境に合わせる → XIM を開く）で、XIM が開けるか確かめる。
     * 確かめられなかったとき（ライブラリが無いなど）は、今までどおり caramelChat に任せる。
     */
    static boolean ximAvailable() {
        X11 x11;
        LibC libc;
        try {
            x11 = Native.load("X11", X11.class);
            libc = Native.load("c", LibC.class);
        } catch (Throwable t) {
            return true;
        }
        String oldLocale = null;
        Pointer display = null;
        boolean ok = true;
        try {
            oldLocale = libc.setlocale(LC_CTYPE, null);
            libc.setlocale(LC_CTYPE, "");
            x11.XSetLocaleModifiers("");
            display = x11.XOpenDisplay(null);
            if (display == null) {
                return true; // 画面につながらないときは何もしない
            }
            Pointer im = x11.XOpenIM(display, null, null, null);
            if (im == null) {
                ok = false;
            } else {
                x11.XCloseIM(im);
            }
            return ok;
        } catch (Throwable t) {
            return true;
        } finally {
            if (display != null) {
                try {
                    x11.XCloseDisplay(display);
                } catch (Throwable ignored) {
                }
            }
            if (!ok && oldLocale != null) {
                try {
                    libc.setlocale(LC_CTYPE, oldLocale); // caramelChat を動かさないので、ロケールを元に戻す
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
