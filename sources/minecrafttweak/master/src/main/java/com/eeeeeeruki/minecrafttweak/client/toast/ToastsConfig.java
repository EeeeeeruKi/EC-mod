//#file-if TOAST
package com.eeeeeeruki.minecrafttweak.client.toast;

import com.eeeeeeruki.minecrafttweak.feature.client.CompactToastsFeature;

/** 機能「コンパクトなトースト」の設定を読む。 */
final class ToastsConfig {
    private ToastsConfig() {}

    static int maxToasts() {
        CompactToastsFeature f = CompactToastsFeature.INSTANCE;
        return f == null || !CompactToastsFeature.on() ? 5 : f.maxToasts.get();
    }

    static int compactThreshold() {
        CompactToastsFeature f = CompactToastsFeature.INSTANCE;
        return f == null || !CompactToastsFeature.on() ? 1000 : f.compactThreshold.get();
    }

    static HeaderMode headerMode() {
        CompactToastsFeature f = CompactToastsFeature.INSTANCE;
        return f == null ? HeaderMode.EXCEPT_ADVANCEMENTS : HeaderMode.of(f.headerMode.get());
    }
}
