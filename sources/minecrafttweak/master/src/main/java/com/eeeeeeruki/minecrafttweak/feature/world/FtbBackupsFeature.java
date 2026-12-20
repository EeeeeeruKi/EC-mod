package com.eeeeeeruki.minecrafttweak.feature.world;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * FTB Backups 2 のバックアップを使う。
 * - /minecrafttweak backups: バックアップのメニュー（チャットの一覧）。選んだバックアップにワールドを戻して、開きなおす（サーバーは止める）。
 * - 読み込めなかったチャンクを、FTB Backups 2 のバックアップ（新しい順）から読み込む（mixin/backup）。
 * 対応する保存形式は zip とフォルダ（tar.zst は読まない）。
 */
public class FtbBackupsFeature extends Feature {
    public static FtbBackupsFeature INSTANCE;
    public ModConfigSpec.BooleanValue chunkRecovery;

    public FtbBackupsFeature() {
        super("ftb_backups", FeatureCategory.WORLD,
                "Uses FTB Backups 2 backups: restore the world from a backup with /minecrafttweak backups, and load chunks that could not be read from the newest backup.");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if FTBB
        return true;
//#else
        return false;
//#endif
    }

    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public boolean serverDecides() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        chunkRecovery = boolOption(builder, "chunk_recovery", "Load chunks that could not be read from the newest FTB Backups 2 backup.", true);
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabled();
    }

    public static boolean chunkRecoveryOn() {
        try {
            return on() && INSTANCE.chunkRecovery.get();
        } catch (Exception e) {
            return false;
        }
    }
}
