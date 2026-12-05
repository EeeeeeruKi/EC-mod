package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.EnglishSearchFeature;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * 英語の名前でもアイテムを探せるようにする（1.12.2 版）。
 * クリエイティブの検索の一覧は、プレイヤーなし（null）でツールチップを作って中の文字で探すので、
 * そのときだけ英語の名前の行を足す。画面に出すツールチップには足さない。
 */
public final class EnglishSearch {
    private static boolean registered;
    private static Boolean lastActive;

    private EnglishSearch() {
    }

    public static boolean active() {
        EnglishSearchFeature f = EnglishSearchFeature.INSTANCE;
        return f != null && f.isEnabled() && !EnglishNames.currentIsEnglish();
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        MinecraftForge.EVENT_BUS.register(new Handler());
    }

    public static final class Handler {
        /** オン/オフや言語が変わったら、検索の一覧を作り直す。 */
        @SubscribeEvent
        public void onClientTick(net.minecraftforge.fml.common.gameevent.TickEvent.ClientTickEvent event) {
            if (event.phase != net.minecraftforge.fml.common.gameevent.TickEvent.Phase.END) {
                return;
            }
            boolean now = active();
            if (lastActive == null) {
                lastActive = now;
                return;
            }
            if (lastActive != now) {
                lastActive = now;
                try {
                    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
                    // クリエイティブとレシピ本の検索の一覧を、全部作り直す
                    mc.getSearchTreeManager().onResourceManagerReload(mc.getResourceManager());
                } catch (Throwable t) {
                    com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.debug("minEcraft twEEk: could not rebuild the search", t);
                }
            }
        }

        @SubscribeEvent
        public void onTooltip(ItemTooltipEvent event) {
            if (event.getEntityPlayer() != null || !active()) {
                return;
            }
            String en = EnglishNames.of(event.getItemStack());
            if (en != null) {
                event.getToolTip().add(TextFormatting.DARK_GRAY + en);
            }
        }
    }
}
