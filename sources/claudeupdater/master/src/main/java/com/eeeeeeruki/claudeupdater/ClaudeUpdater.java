package com.eeeeeeruki.claudeupdater;

/** Constants shared by every loader entry point. */
public final class ClaudeUpdater {
    private ClaudeUpdater() {
    }

    public static final String MODID = "claudeupdater";
    /** Matched against "mc" in index.json. */
    public static final String MC_VERSION = "@@MC_VERSION@@";
    /** Matched against "loader" in index.json. */
//#if FABRIC
    public static final String LOADER = "fabric";
//#elif NEOFORGE
    public static final String LOADER = "neoforge";
//#else
    public static final String LOADER = "forge";
//#endif
}
