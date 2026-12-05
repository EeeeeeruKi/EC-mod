package com.eeeeeeruki.minecrafttweak.legacy;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;

/** リンクをブラウザで開く（1.12.2 版: LWJGL 2 の Sys.openURL を使う）。 */
public final class Links {
    private Links() {
    }

    public static void open(String url) {
        try {
            if (!org.lwjgl.Sys.openURL(url)) {
                java.awt.Desktop.getDesktop().browse(new java.net.URI(url));
            }
        } catch (Throwable t) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not open {}", url, t);
        }
    }
}
