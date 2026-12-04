package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.EnglishSearchFeature;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
//#if NEO21
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
//#elif FORGELIKE
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
//#else
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;

import java.util.List;
//#endif

/**
 * 「英語でも検索」。
 * アイテムの説明（ツールチップ）の最後に、英語の名前を1行こっそり足す。
 * クリエイティブのインベントリやレシピ本の検索は説明の文字も探すので、英語でも見つかる。
 * 足した行は、画面に説明を出すときには消すので見えない。
 */
public final class EnglishSearch {
    /** 足した行の目印（文字のスタイルの insertion に入れる）。 */
    public static final String MARK = "minecrafttweak:english_name";

    private EnglishSearch() {
    }

    public static boolean active() {
        EnglishSearchFeature f = EnglishSearchFeature.INSTANCE;
        return f != null && f.isEnabled() && !EnglishNames.currentIsEnglish();
    }

    public static void register() {
//#if NEO21
        NeoForge.EVENT_BUS.addListener(EnglishSearch::onTooltip);
        NeoForge.EVENT_BUS.addListener(EnglishSearch::onGatherTooltip);
//#elif FORGELIKE
        MinecraftForge.EVENT_BUS.addListener(EnglishSearch::onTooltip);
        MinecraftForge.EVENT_BUS.addListener(EnglishSearch::onGatherTooltip);
//#elif FABRIC and MC>=12005
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> onTooltip(stack, lines));
//#else
        ItemTooltipCallback.EVENT.register((stack, flag, lines) -> onTooltip(stack, lines));
//#endif
    }

//#if not FABRIC
    private static void onTooltip(ItemTooltipEvent event) {
//#else
    private static void onTooltip(net.minecraft.world.item.ItemStack stack, List<Component> lines) {
//#endif
        if (!active()) {
            return;
        }
//#if not FABRIC
        String en = EnglishNames.of(event.getItemStack());
//#else
        String en = EnglishNames.of(stack);
//#endif
        if (en != null) {
//#if not FABRIC
            event.getToolTip().add(Component.literal(en)
//#else
            lines.add(Component.literal(en)
//#endif
                    .withStyle(ChatFormatting.DARK_GRAY)
                    .withStyle(s -> s.withInsertion(MARK)));
        }
    }

//#if FORGE and MC<11700
    // 1.16 の Forge には GatherComponents がないので、描く直前（Pre）の行から消す
    private static void onGatherTooltip(RenderTooltipEvent.Pre event) {
        try {
            event.getLines().removeIf(EnglishSearch::isMarked);
        } catch (UnsupportedOperationException ignored) {
        }
//#elif not FABRIC
    private static void onGatherTooltip(RenderTooltipEvent.GatherComponents event) {
        event.getTooltipElements().removeIf(e -> e.left().map(EnglishSearch::isMarked).orElse(false));
//#else
    /** 画面に説明を出すときは、足した行を消す（TooltipMixin から呼ぶ）。 */
    public static List<Component> hideMarked(List<Component> lines) {
        if (lines == null || lines.stream().noneMatch(EnglishSearch::isMarked)) {
            return lines;
        }
        List<Component> copy = new java.util.ArrayList<>(lines);
        copy.removeIf(EnglishSearch::isMarked);
        return copy;
//#endif
    }

//#if not FABRIC
    private static boolean isMarked(FormattedText text) {
//#else
    public static boolean isMarked(FormattedText text) {
//#endif
        return text instanceof Component c && MARK.equals(c.getStyle().getInsertion());
    }
}
