package com.eeeeeeruki.callai;

import java.util.concurrent.CompletableFuture;

/** Paper 版では使えません */
public final class ScreenshotService {
    private ScreenshotService() {}

    public static CompletableFuture<byte[]> request(ServerPlayer player) {
        return CompletableFuture.completedFuture(null);
    }
}
