package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.EnglishSearchFeature;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;

import java.util.List;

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
        ItemTooltipCallback.EVENT.register((stack, flag, lines) -> onTooltip(stack, lines));
    }

    private static void onTooltip(net.minecraft.world.item.ItemStack stack, List<Component> lines) {
        if (!active()) {
            return;
        }
        String en = EnglishNames.of(stack);
        if (en != null) {
            lines.add(new net.minecraft.network.chat.TextComponent(en)
                    .withStyle(ChatFormatting.DARK_GRAY)
                    .withStyle(s -> s.withInsertion(MARK)));
        }
    }

    /** 画面に説明を出すときは、足した行を消す（TooltipMixin から呼ぶ）。 */
    public static List<Component> hideMarked(List<Component> lines) {
        if (lines == null || lines.stream().noneMatch(EnglishSearch::isMarked)) {
            return lines;
        }
        List<Component> copy = new java.util.ArrayList<>(lines);
        copy.removeIf(EnglishSearch::isMarked);
        return copy;
    }

    public static boolean isMarked(FormattedText text) {
        return text instanceof Component c && MARK.equals(c.getStyle().getInsertion());
    }
}
