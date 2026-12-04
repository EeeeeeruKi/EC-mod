//#file-if FORGE and MC<11900
package com.eeeeeeruki.minecrafttweak.compat;

import net.minecraftforge.network.NetworkEvent;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** 1.19 より前の Forge には consumerMainThread がないので、その代わり（メインスレッドで動かす）。 */
public final class ForgeNet {
    private ForgeNet() {
    }

    public static <T> BiConsumer<T, Supplier<NetworkEvent.Context>> mainThread(BiConsumer<T, Supplier<NetworkEvent.Context>> handler) {
        return (message, ctx) -> {
            ctx.get().enqueueWork(() -> handler.accept(message, ctx));
            ctx.get().setPacketHandled(true);
        };
    }
}
