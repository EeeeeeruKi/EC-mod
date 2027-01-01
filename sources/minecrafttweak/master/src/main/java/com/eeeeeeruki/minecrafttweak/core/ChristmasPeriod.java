//#file-if XMAS
package com.eeeeeeruki.minecrafttweak.core;

import com.eeeeeeruki.minecrafttweak.feature.client.ChristmasChestsFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.ChristmasExtendFeature;

import java.time.LocalDate;
import java.time.Month;

/** のばしたクリスマスの期間（12/24〜12/31）の中かどうか。毎フレーム呼ばれるので、日付は1秒おきに見る。 */
public final class ChristmasPeriod {
    private static long checkedAt;
    private static boolean inPeriod;

    private ChristmasPeriod() {
    }

    public static boolean active() {
        return enabled(ChristmasExtendFeature.ID) && inPeriod();
    }

    /** 1/1〜1/3（Mekanism のお正月のあいさつと、クリスマスの機械の音をのばす期間）。 */
    public static boolean newYear() {
        LocalDate date = LocalDate.now();
        return enabled(ChristmasExtendFeature.ID) && date.getMonth() == Month.JANUARY && date.getDayOfMonth() <= 3;
    }

    /** ほかのMODのチェストをクリスマスの見た目にするか。 */
    public static boolean chests() {
        return enabled(ChristmasChestsFeature.ID) && inPeriod();
    }

    private static boolean enabled(String id) {
        for (Feature feature : Features.all()) {
            if (feature.id().equals(id)) {
                return feature.isEnabledLocally();
            }
        }
        return false;
    }

    private static boolean inPeriod() {
        long now = System.currentTimeMillis();
        if (now - checkedAt >= 1000L) {
            LocalDate date = LocalDate.now();
            inPeriod = date.getMonth() == Month.DECEMBER && date.getDayOfMonth() >= 24;
            checkedAt = now;
        }
        return inPeriod;
    }
}
