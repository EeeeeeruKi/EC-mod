package com.eeeeeeruki.minecrafttweak.core;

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
    /** 表示しない機能を #1, #2… の順に。 */
    private static final List<Feature> HIDDEN = new ArrayList<>();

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
        add(new RetiredFeature(ChatMerge.OLD_IMAGES)); // 20 にまとめた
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
        // 28
        add(new com.eeeeeeruki.minecrafttweak.feature.world.OpLevelFeature());
        // 29
        add(new com.eeeeeeruki.minecrafttweak.feature.client.ServerListRefreshFeature());
        // 30
        add(new com.eeeeeeruki.minecrafttweak.feature.world.EasySettingsFeature());
        // 31
        add(new com.eeeeeeruki.minecrafttweak.feature.client.TextraTranslateFeature());
        // 32
        add(new com.eeeeeeruki.minecrafttweak.feature.world.DyingHitboxFeature());
        // 33
        add(new com.eeeeeeruki.minecrafttweak.feature.client.InventoryPeekFeature());
        // 34
        add(new com.eeeeeeruki.minecrafttweak.feature.world.ArrowPickupFeature());
        // 35
        add(new com.eeeeeeruki.minecrafttweak.feature.client.BrightGammaFeature());
        // 36
        add(new com.eeeeeeruki.minecrafttweak.feature.client.FreecamFeature());
        // 37
        add(new com.eeeeeeruki.minecrafttweak.feature.client.SectionCodesFeature());
        // 38
        add(new com.eeeeeeruki.minecrafttweak.feature.client.QuickChatFeature());
        // 39
        add(new com.eeeeeeruki.minecrafttweak.feature.world.CommandLevelFeature());
        // 40
        add(new RetiredFeature(ChatMerge.OLD_FILES)); // 20 にまとめた
        // 41
        add(new com.eeeeeeruki.minecrafttweak.feature.world.AutoTpsFeature());
        // 42
        add(new com.eeeeeeruki.minecrafttweak.feature.world.PickupPriorityFeature());
        // 43
        add(new com.eeeeeeruki.minecrafttweak.feature.world.ServerTranslateFeature());
        // 44
        add(new com.eeeeeeruki.minecrafttweak.feature.client.RefuseServerLangFeature());

        // ここから下は表示しない機能（コンフィグだけ）。番号は #1 から別に数える。
        // #1
        addHidden(new com.eeeeeeruki.minecrafttweak.feature.client.ChristmasExtendFeature());
        // #2（もとは 11。上の add の場所はそのままにして、ほかの番号がずれないようにする）
        HIDDEN.add(byId("deep_aether_eots_fix"));
        // #3
        addHidden(new com.eeeeeeruki.minecrafttweak.feature.client.ChristmasChestsFeature());
        // #4
        addHidden(new com.eeeeeeruki.minecrafttweak.feature.fixes.StopExitFixFeature());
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

    private static void addHidden(Feature feature) {
        add(feature);
        HIDDEN.add(feature);
    }

    private static Feature byId(String id) {
        for (Feature f : ALL) {
            if (f.id().equals(id)) {
                return f;
            }
        }
        throw new IllegalStateException("Unknown feature id: " + id);
    }

    public static String numberOf(Feature feature) {
        int hidden = HIDDEN.indexOf(feature);
        if (hidden >= 0) {
            return HIDDEN_MARK + (hidden + 1);
        }
        return String.valueOf(numbered(false).indexOf(feature) + 1);
    }

    /** 表示しない機能の番号の頭に付ける記号。 */
    public static final String HIDDEN_MARK = "#";

    /**
     * 番号の順の一覧。hidden なら #1, #2… の順。
     * そうでなければ番号（1, 2…）の順で、あとから表示しないようにした機能も、番号がずれないように入っている。
     */
    public static List<Feature> numbered(boolean hidden) {
        if (hidden) {
            return Collections.unmodifiableList(HIDDEN);
        }
        List<Feature> list = new ArrayList<>(ALL);
        list.removeIf(f -> HIDDEN.contains(f) && !f.keepsNumber());
        return list;
    }

    /** 設定画面に出す機能（この版で使えない機能は出さない。番号と設定コードはそのまま） */
    public static List<Feature> visibleInCategory(FeatureCategory category) {
        List<Feature> list = new ArrayList<>();
        for (Feature f : inCategory(category)) {
            if (f.otherSection() == null && f.available() && !f.hiddenFeature()) {
                list.add(f);
            }
        }
        return list;
    }

    /** 設定画面のホームの「サーバー」「クライアント」に出す機能（この版で使えない機能は出さない） */
    public static List<Feature> visibleOnSide(FeatureSide side) {
        List<Feature> list = new ArrayList<>();
        for (Feature f : all()) {
            if (f.side() == side && f.otherSection() == null && f.available() && !f.hiddenFeature()) {
                list.add(f);
            }
        }
        return list;
    }

    /** 「その他の設定」の、それぞれの場所に出す機能（表示しない機能は、ここにも出さない） */
    public static List<Feature> visibleInOther(OtherSection section) {
        List<Feature> list = new ArrayList<>();
        for (Feature f : all()) {
            boolean here = section == OtherSection.SERVER ? f.hasServerRule() : f.otherSection() == section;
            if (here && f.available() && !f.hiddenFeature()) {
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
