package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.feature.fixes.CaramelChatFixFeature;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.PointerByReference;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * caramelChat の修正の中身。caramelChat が X11 用のネイティブ部品を読み込むとき（Native.load）に呼ばれる。
 * XIM（日本語入力などの仕組み）が開けないときや、caramelChat が使う形の入力欄に対応していないとき
 * （日本語入力のソフトが動いていないとき）は、何もしない部品を返して、libX11 の中で落ちるのを防ぐ。
 */
public final class CaramelX11Probe {
    private CaramelX11Probe() {
    }

    private static final int LC_CTYPE = 0; // glibc
    /** 調べた中身（ログに出して、日本語入力が使えない理由を探せるようにする） */
    private static final StringBuilder DIAG = new StringBuilder();
    /** caramelChat（CocoaInput）が使う入力欄の形: 日本語入力の欄 XIMPreeditCallbacks|XIMStatusNone と、ふだんの欄 XIMPreeditNone|XIMStatusNone */
    private static final long ACTIVE_STYLE = 0x0802L, INACTIVE_STYLE = 0x0810L;
    /** IBus などは StatusNone に対応していないので、代わりに StatusNothing の形を使う（XIMPreeditCallbacks|XIMStatusNothing と XIMPreeditNothing|XIMStatusNothing） */
    private static final long ACTIVE_ALT = 0x0402L, INACTIVE_ALT = 0x0408L;
    /** XIM が対応している形（分からなければ null） */
    private static long[] styles;

    public interface X11 extends Library {
        Pointer XOpenDisplay(String name);

        int XCloseDisplay(Pointer display);

        Pointer XSetLocaleModifiers(String modifiers);

        Pointer XOpenIM(Pointer display, Pointer db, Pointer resName, Pointer resClass);

        int XCloseIM(Pointer im);

        /** XGetIMValues(im, "queryInputStyle", &styles, NULL)。うまくいくと null を返す。 */
        Pointer XGetIMValues(Pointer im, Object... args);

        int XFree(Pointer data);
    }

    public interface LibC extends Library {
        String setlocale(int category, String locale);
    }

    @SuppressWarnings("unchecked")
    public static <T extends Library> T load(String path, Class<T> type) {
        boolean usable = !CaramelChatFixFeature.active() || ximAvailable();
        com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.info("minEcraft twEEk: caramelChat fix checked the input method (usable: {}). {}", usable, DIAG);
        if (!usable && has(ACTIVE_ALT) && has(INACTIVE_ALT)) {
            // IBus など: caramelChat の部品の中の「入力欄の形」だけを、この XIM が対応している形に書きかえた写しを使う
            String patched = patchStyles(path);
            if (patched != null) {
                com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.info(
                        "minEcraft twEEk: caramelChat's X11 driver was adjusted to the input method's styles (StatusNothing): {}", patched);
                return Native.loadLibrary(patched, type);
            }
        }
        if (!usable) {
            com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.warn(
                    "minEcraft twEEk: no usable input method (XIM with preedit callbacks), so caramelChat's X11 driver was replaced with a no-op one to avoid a crash.");
            return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> noop(proxy, method, args));
        }
        return Native.loadLibrary(path, type);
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

    private static boolean has(long style) {
        long[] list = styles;
        if (list == null) {
            return false;
        }
        for (long s : list) {
            if (s == style) {
                return true;
            }
        }
        return false;
    }

    /**
     * caramelChat の X11 部品（libx11cocoainput.so）の XCreateIC に渡す形（push 0x810 / push 0x802）を、
     * StatusNothing の形（0x408 / 0x402）に書きかえた写しを、同じフォルダに作る。どちらも1か所だけ見つかったときだけ。
     */
    static String patchStyles(String path) {
        try {
            java.nio.file.Path src = java.nio.file.Paths.get(path);
            byte[] b = java.nio.file.Files.readAllBytes(src);
            int inactive = findOnce(b, new byte[]{0x68, 0x10, 0x08, 0x00, 0x00});
            int active = findOnce(b, new byte[]{0x68, 0x02, 0x08, 0x00, 0x00});
            if (inactive < 0 || active < 0) {
                DIAG.append(" patch=not-found");
                return null;
            }
            b[inactive + 1] = 0x08;
            b[inactive + 2] = 0x04;
            b[active + 1] = 0x02;
            b[active + 2] = 0x04;
            java.nio.file.Path out = src.resolveSibling("libx11cocoainput-twEEk.so");
            java.nio.file.Files.write(out, b);
            return out.toAbsolutePath().toString();
        } catch (Throwable t) {
            DIAG.append(" patch=").append(t);
            return null;
        }
    }

    /** ちょうど1か所だけ見つかったら、その場所。なければ・2か所以上なら -1。 */
    private static int findOnce(byte[] data, byte[] pattern) {
        int found = -1;
        outer:
        for (int i = 0; i + pattern.length <= data.length; i++) {
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    continue outer;
                }
            }
            if (found >= 0) {
                return -1;
            }
            found = i;
        }
        return found;
    }

    /** libX11（開発用の libX11.so が無い環境もあるので、libX11.so.6 も試す） */
    private static X11 loadX11() {
        try {
            return Native.loadLibrary("X11", X11.class);
        } catch (Throwable t) {
            return Native.loadLibrary("libX11.so.6", X11.class);
        }
    }

    /**
     * 日本語入力のソフトが動いていないと、Xlib の中の簡単な XIM だけが開き、caramelChat が使う形の入力欄が作れない
     * （作れないまま使って落ちる）。その形に対応しているかを XIM にたずねる。たずねられなかったときは true。
     */
    private static boolean supportsNeededStyle(X11 x11, Pointer im) {
        PointerByReference ref = new PointerByReference();
        Pointer failed = x11.XGetIMValues(im, "queryInputStyle", ref, null);
        Pointer styles = ref.getValue();
        if (failed != null || styles == null) {
            DIAG.append(" styles=unknown");
            return true;
        }
        try {
            int count = styles.getShort(0) & 0xFFFF;
            Pointer list = styles.getPointer(Native.POINTER_SIZE); // unsigned short のあとの XIMStyle* （ポインタの大きさにそろう）
            if (list == null) {
                return true;
            }
            DIAG.append(" styles=[");
            for (int i = 0; i < count; i++) {
                DIAG.append(i == 0 ? "" : ",").append("0x").append(Long.toHexString(list.getNativeLong((long) i * NativeLong.SIZE).longValue()));
            }
            DIAG.append(']');
            long[] found = new long[count];
            for (int i = 0; i < count; i++) {
                found[i] = list.getNativeLong((long) i * NativeLong.SIZE).longValue();
            }
            CaramelX11Probe.styles = found;
            return has(ACTIVE_STYLE) && has(INACTIVE_STYLE);
        } finally {
            x11.XFree(styles);
        }
    }

    /**
     * caramelChat のネイティブ部品と同じ手順（ロケールを環境に合わせる → XIM を開く）で、XIM が開けるか確かめる。
     * 確かめられなかったとき（ライブラリが無いなど）は、今までどおり caramelChat に任せる。
     */
    static boolean ximAvailable() {
        X11 x11;
        LibC libc;
        try {
            x11 = loadX11();
            libc = Native.loadLibrary(com.sun.jna.Platform.C_LIBRARY_NAME, LibC.class);
        } catch (Throwable t) {
            DIAG.append(" libs=").append(t);
            return true;
        }
        DIAG.append("env: XMODIFIERS=").append(System.getenv("XMODIFIERS"))
                .append(" LANG=").append(System.getenv("LANG"))
                .append(" LC_ALL=").append(System.getenv("LC_ALL"))
                .append(" session=").append(System.getenv("XDG_SESSION_TYPE"))
                .append(" wayland=").append(System.getenv("WAYLAND_DISPLAY") != null)
                .append(" flatpak=").append(System.getenv("FLATPAK_ID") != null)
                .append(" GTK_IM=").append(System.getenv("GTK_IM_MODULE"));
        String oldLocale = null;
        Pointer display = null;
        boolean ok = true;
        try {
            oldLocale = libc.setlocale(LC_CTYPE, null);
            DIAG.append(" oldLocale=").append(oldLocale);
            DIAG.append(" locale=").append(libc.setlocale(LC_CTYPE, ""));
            x11.XSetLocaleModifiers("");
            display = x11.XOpenDisplay(null);
            if (display == null) {
                return true; // 画面につながらないときは何もしない
            }
            Pointer im = x11.XOpenIM(display, null, null, null);
            DIAG.append(" im=").append(im != null);
            if (im == null) {
                ok = false;
            } else {
                try {
                    ok = supportsNeededStyle(x11, im);
                } finally {
                    x11.XCloseIM(im);
                }
            }
            return ok;
        } catch (Throwable t) {
            DIAG.append(" error=").append(t);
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
