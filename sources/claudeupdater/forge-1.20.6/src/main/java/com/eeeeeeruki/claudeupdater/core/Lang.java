package com.eeeeeeruki.claudeupdater.core;

/**
 * Japanese or English for the log and the console. A server console often cannot show Japanese (it turns into
 * garbage there), so a dedicated server logs in English. The game client logs in Japanese as before.
 */
public final class Lang {
    private Lang() {
    }

    /** Set at startup on a dedicated server. */
    public static volatile boolean english;

    public static String t(String ja, String en) {
        return english ? en : ja;
    }
}
