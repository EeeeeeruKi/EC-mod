package com.eeeeeeruki.minecrafttweak.core;

/**
 * 設定画面の「サーバー」の右下にある「その他の設定」の中の分け方。
 * - FIXES: ほかのmodの不具合の修正。
 * - FEATURES: ゑるきが「その他に入れる」と指定した機能。
 * - SERVER: クライアントが有利になるかもしれない設定を、サーバーが許可するか・どこまで許すか。
 */
public enum OtherSection {
    FIXES("fixes"),
    FEATURES("features"),
    SERVER("server");

    private final String id;

    OtherSection(String id) {
        this.id = id;
    }

    public String translationKey() {
        return "minecrafttweak.other." + id;
    }
}
