package com.eeeeeeruki.minecrafttweak.core;

import com.eeeeeeruki.minecrafttweak.feature.client.ChatImageFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.LongChatFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.DiceBotFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.McreatorFinderFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.MentionFeature;
import com.eeeeeeruki.minecrafttweak.feature.fixes.DeepAetherEotsFixFeature;
import com.eeeeeeruki.minecrafttweak.feature.fixes.RecipeViewerFtbFixFeature;
import com.eeeeeeruki.minecrafttweak.feature.tweaks.CustomCooldownFeature;
import com.eeeeeeruki.minecrafttweak.feature.world.CustomSpawnFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.HideSettingsButtonFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.MenuMusicFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.ModSafetyFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.EnglishSearchFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.PauseMusicFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.SystemLanguageFeature;
import com.eeeeeeruki.minecrafttweak.feature.tweaks.CoyoteTimeFeature;
import com.eeeeeeruki.minecrafttweak.feature.tweaks.EnergyCubeStackFeature;
import com.eeeeeeruki.minecrafttweak.feature.tweaks.XpPickupFeature;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * すべての機能の一覧。新しい機能はここの static ブロックに1行足す。
 * 足した順に番号（1, 2, 3…）が付き、テキスト設定で使う。番号がずれないよう、新しい機能は必ず一番下に足す。
 */
public final class Features {
    private static final List<Feature> ALL = new ArrayList<>();

    static {
        // 1
        add(new XpPickupFeature());
        // 2
        add(new SystemLanguageFeature());
        // 3
        add(new MenuMusicFeature());
        // 4
        add(new PauseMusicFeature());
        // 5
        add(new EnglishSearchFeature());
        // 6
        add(new CoyoteTimeFeature());
        // 7
        add(new EnergyCubeStackFeature());
        // 8
        add(new ModSafetyFeature());
        // 9
        add(new ChatImageFeature());
        // 10
        add(new LongChatFeature());
        // 11
        add(new DeepAetherEotsFixFeature());
        // 12
        add(new DiceBotFeature());
        // 13
        add(new McreatorFinderFeature());
        // 14
        add(new RecipeViewerFtbFixFeature());
        // 15
        add(new CustomCooldownFeature());
        // 16
        add(new CustomSpawnFeature());
        // 17
        add(new HideSettingsButtonFeature());
        // 18
        add(new MentionFeature());
        // 19
        add(new com.eeeeeeruki.minecrafttweak.feature.fixes.CaramelChatFixFeature());
        // 20
        add(new com.eeeeeeruki.minecrafttweak.feature.client.ChatExtrasFeature());
        // 21
        add(new com.eeeeeeruki.minecrafttweak.feature.client.StreamerModeFeature());
        // 22
        add(new com.eeeeeeruki.minecrafttweak.feature.client.VoiceReadingFeature());
        // 23
        add(new com.eeeeeeruki.minecrafttweak.feature.client.SaveScreenFeature());
        // 24
        add(new com.eeeeeeruki.minecrafttweak.feature.world.FtbBackupsFeature());
        // 25
        add(new com.eeeeeeruki.minecrafttweak.feature.client.CompactToastsFeature());
        // 26
        add(new com.eeeeeeruki.minecrafttweak.feature.world.RestartNoticeFeature());
        // 27
        add(new com.eeeeeeruki.minecrafttweak.feature.world.AfkFeature());
    }

    private Features() {
    }

    private static void add(Feature feature) {
        for (Feature f : ALL) {
            if (f.id().equals(feature.id())) {
                throw new IllegalStateException("Duplicate feature id: " + feature.id());
            }
        }
        ALL.add(feature);
    }

    public static List<Feature> all() {
        return Collections.unmodifiableList(ALL);
    }

    public static int numberOf(Feature feature) {
        return ALL.indexOf(feature) + 1;
    }

    /** 設定画面に出す機能（この版で使えない機能は出さない。番号と設定コードはそのまま） */
    public static List<Feature> visibleInCategory(FeatureCategory category) {
        List<Feature> list = new ArrayList<>();
        for (Feature f : inCategory(category)) {
            if (f.available()) {
                list.add(f);
            }
        }
        return list;
    }

    /** 設定画面のホームの「サーバー」「クライアント」に出す機能（この版で使えない機能は出さない） */
    public static List<Feature> visibleOnSide(FeatureSide side) {
        List<Feature> list = new ArrayList<>();
        for (Feature f : all()) {
            if (f.side() == side && f.available()) {
                list.add(f);
            }
        }
        return list;
    }

    public static List<Feature> inCategory(FeatureCategory category) {
        List<Feature> list = new ArrayList<>();
        for (Feature f : ALL) {
            if (f.category() == category) {
                list.add(f);
            }
        }
        return list;
    }
}
