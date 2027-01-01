package com.eeeeeeruki.minecrafttweak.core;

/**
 * ほかの機能にまとめて、なくした機能。後ろの機能の番号がずれないように、番号の場所だけを空けておく。
 * 設定ファイル・画面・一覧・設定コードには出ない。
 */
public final class RetiredFeature extends Feature {
    RetiredFeature(String id) {
        super(id, FeatureCategory.CLIENT, "");
    }

    @Override
    public boolean retired() {
        return true;
    }

    @Override
    public boolean available() {
        return false;
    }
}
