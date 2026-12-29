package com.eeeeeeruki.minecrafttweak.core;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;

/**
 * チャットのリンクなど、ほかの人が書いた URL を読みに行く前の確認。
 * このパソコンの中（localhost）や、家の中のネットワーク（ルーターなど）には要求を送らない。
 * 転送（リダイレクト）で中へ飛ばされることもあるので、転送のたびに呼ぶ。
 */
public final class NetGuard {
    public static final class BlockedException extends IOException {
        BlockedException(String message) {
            super(message);
        }
    }

    private NetGuard() {
    }

    /** 読みに行ってよい URL でなければ BlockedException。名前を引くので、メインスレッドでは呼ばない。 */
    public static void check(URI uri) throws IOException {
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw new BlockedException("scheme " + scheme);
        }
        String host = uri.getHost();
        if (host == null || host.isEmpty()) {
            throw new BlockedException("no host");
        }
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        // 1つでも中のアドレスがあれば止める（どれにつながるか分からないため）
        for (InetAddress address : InetAddress.getAllByName(host)) {
            if (!isPublic(address)) {
                throw new BlockedException("private address");
            }
        }
    }

    /** インターネットの普通のアドレスか。 */
    static boolean isPublic(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress()) {
            return false;
        }
        byte[] b = a.getAddress();
        if (b.length == 4) {
            return publicV4(b, 0);
        }
        int first = u(b, 0) << 8 | u(b, 1);
        int second = u(b, 2) << 8 | u(b, 3);
        if ((first & 0xFE00) == 0xFC00) {
            return false; // fc00::/7 家の中の IPv6
        }
        if (first == 0x2002) {
            return publicV4(b, 2); // 6to4: 中に IPv4 が入っている
        }
        if (first == 0x2001 && second == 0) {
            return false; // Teredo
        }
        if (first == 0x0064 && second == 0xFF9B) {
            return zero(b, 4, 12) && publicV4(b, 12); // NAT64
        }
        if (zero(b, 0, 10)) {
            return publicV4(b, 12); // ::a.b.c.d や ::ffff:a.b.c.d
        }
        return true;
    }

    private static boolean publicV4(byte[] b, int at) {
        int x = u(b, at);
        int y = u(b, at + 1);
        int z = u(b, at + 2);
        return !(x == 0 || x == 10 || x == 127 || x >= 224
                || x == 100 && y >= 64 && y < 128
                || x == 169 && y == 254
                || x == 172 && y >= 16 && y < 32
                || x == 192 && y == 168
                || x == 192 && y == 0 && z == 0);
    }

    private static boolean zero(byte[] b, int from, int to) {
        for (int i = from; i < to; i++) {
            if (b[i] != 0) {
                return false;
            }
        }
        return true;
    }

    private static int u(byte[] b, int i) {
        return b[i] & 0xFF;
    }
}
