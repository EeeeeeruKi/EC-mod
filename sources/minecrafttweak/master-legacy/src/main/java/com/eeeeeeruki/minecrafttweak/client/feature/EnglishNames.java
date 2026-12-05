package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.translation.LanguageMap;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 全部のmodの英語（en_us.lang）を読んでおき、アイテムの英語の名前を出す（1.12.2 版）。
 * リソースを読み直したときに読み直す。
 */
public final class EnglishNames {
    private static volatile Map<String, String> english;

    private EnglishNames() {
    }

    public static void register(IEventBus modBus) {
        if (Minecraft.getMinecraft().getResourceManager() instanceof IReloadableResourceManager) {
            ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
                    .registerReloadListener(EnglishNames::reload);
        }
    }

    private static volatile boolean stale = true;

    private static void reload(IResourceManager resources) {
        english = null;
        stale = true;
        if (EnglishSearch.active()) {
            load(resources);
        }
    }

    /** 使わなくなったので捨てる（オフにしたとき）。 */
    public static void release() {
        english = null;
        stale = true;
    }

    private static void load(IResourceManager resources) {
        stale = false;
        Map<String, String> map = new HashMap<>();
        try {
            for (String domain : resources.getResourceDomains()) {
                try {
                    for (IResource res : resources.getAllResources(new ResourceLocation(domain, "lang/en_us.lang"))) {
                        try (InputStream in = res.getInputStream()) {
                            map.putAll(LanguageMap.parseLangFile(in));
                        } catch (Exception ignored) {
                        }
                    }
                } catch (java.io.IOException ignored) {
                    // その場所に英語のファイルがない
                }
            }
            english = map;
        } catch (RuntimeException e) {
            english = null;
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not load the English names", e);
        }
    }

    /** いまの言語が英語なら、足す必要はない。 */
    public static boolean currentIsEnglish() {
        String code = Minecraft.getMinecraft().gameSettings.language;
        return code == null || code.toLowerCase(Locale.ROOT).startsWith("en_");
    }

    /** 翻訳キーの英語。なければ null。 */
    public static String of(String translationKey) {
        if (!EnglishSearch.active()) {
            return null;
        }
        if (stale) {
            // 検索の一覧はリソースの読み直しより先に作られることがあるので、まだなら今読む
            load(Minecraft.getMinecraft().getResourceManager());
        }
        Map<String, String> en = english;
        if (en == null || translationKey == null) {
            return null;
        }
        return en.get(translationKey);
    }

    /** アイテムの英語の名前。いまの名前と同じか、分からなければ null。 */
    public static String of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        String en = of(stack.getTranslationKey() + ".name");
        if (en == null) {
            return null;
        }
        String now = stack.getDisplayName();
        return en.equalsIgnoreCase(now) ? null : en;
    }
}
