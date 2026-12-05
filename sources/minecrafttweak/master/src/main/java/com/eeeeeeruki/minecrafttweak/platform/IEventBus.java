//#file-if FABRIC or LEGACY
package com.eeeeeeruki.minecrafttweak.platform;

/**
 * Fabric には MOD ごとのイベントバスがないので、Forge / NeoForge 版と機能のクラスの形をそろえるためだけの入れ物。
 * 機能の register(IEventBus) / registerClient(IEventBus) にはこれが渡る（中身は使わない）。
 */
public final class IEventBus {
    public static final IEventBus INSTANCE = new IEventBus();

    private IEventBus() {
    }
}
