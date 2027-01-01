package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.core.FeatureSide;

/**
 * セクションの有効化。ふつうは打てない「§」を使えるようにして、文字の色（§c など）や難読化（§k）を付けられるようにする。
 * - 打てるようにする: mixin/section/SectionCharMixin（チャット・金床・看板・本）。1.12.2 はチャットだけ（client/feature/SectionTyping）。
 * - 送る: 「§」の入ったふつうのチャットを受け取ると、サーバーはその人をキックする。そのため、長いチャットと同じ
 *   このMODの通り道で送る（client/feature/LongChat → server/LongChatServer）。使えないサーバーには「§」を取って送る。
 */
public class SectionCodesFeature extends Feature {
    public static SectionCodesFeature INSTANCE;

    public SectionCodesFeature() {
        super("section_codes", FeatureCategory.CLIENT,
                "Lets you type the section sign (\u00a7) to color or obfuscate text (e.g. \u00a7c, \u00a7k) in chat, anvils, signs and books. The server needs this feature too.");
        INSTANCE = this;
    }

    @Override
    public FeatureSide side() {
        return FeatureSide.SERVER;
    }

    @Override
    public boolean hostControlled() {
        return true;
    }

    /** サーバーにこの機能がなければ使えない（「§」を送るとキックされるため）。 */
    @Override
    public boolean serverDecides() {
        return true;
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    public static boolean has(String text) {
        return text != null && text.indexOf('\u00a7') >= 0;
    }

    /** 「§」と、その次の1文字を取る。 */
    public static String strip(String text) {
        return has(text) ? text.replaceAll("\u00a7.?", "") : text;
    }
//#if LEGACY

    @Override
    public void registerClient(com.eeeeeeruki.minecrafttweak.platform.IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.SectionTyping.register();
    }
//#endif
}
