package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;

import java.util.List;
import java.util.Locale;

/**
 * 英語の名前を引くための辞書。言語を変えても英語（en_us）の言葉を別に読み込んでおく。
 * リソースを読み直すたびに作り直す。
 */
public final class EnglishNames {
    private static volatile Language english;
    /** メモリの方針: 英語の名前は「英語でも検索」を使うときだけ読む。読み直しが要るか。 */
    private static volatile boolean stale = true;

    private EnglishNames() {
    }

    public static void register(IEventBus modBus) {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "english_names");
            }

            @Override
            public void onResourceManagerReload(ResourceManager resources) {
                EnglishNames.reload(resources);
            }
        });
    }

    private static void reload(ResourceManager resources) {
        english = null;
        stale = true;
        if (EnglishSearch.active()) {
            load(resources);
        }
    }

    private static void load(ResourceManager resources) {
        stale = false;
        try {
            english = ClientLanguage.loadFrom(resources, List.of("en_us"), false);
        } catch (RuntimeException e) {
            english = null;
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not load the English names", e);
        }
    }

    /** 使わなくなったので捨てる（オフにしたとき）。 */
    public static void release() {
        english = null;
        stale = true;
    }

    /** いまの言語が英語なら、足す必要はない。 */
    public static boolean currentIsEnglish() {
        String code = Minecraft.getInstance().options.languageCode;
        return code == null || code.toLowerCase(Locale.ROOT).startsWith("en_");
    }

    /** 翻訳キーの英語。なければ null。 */
    public static String of(String translationKey) {
        if (!EnglishSearch.active()) {
            return null;
        }
        if (stale) {
            load(Minecraft.getInstance().getResourceManager());
        }
        Language en = english;
        if (en == null || translationKey == null || !en.has(translationKey)) {
            return null;
        }
        return en.getOrDefault(translationKey);
    }

    /** アイテムの英語の名前。いまの名前と同じか、分からなければ null。 */
    public static String of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        // 1.21.2 からは、名前は部品（コンポーネント）で持っている
        String key = stack.getItemName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                ? tc.getKey() : stack.getItem().getDescriptionId();
        String en = of(key);
        if (en == null) {
            return null;
        }
        String now = stack.getHoverName().getString();
        return en.equalsIgnoreCase(now) ? null : en;
    }
}
