package com.eeeeeeruki.minecrafttweak.core;

/**
 * 設定画面のホームでの分け方。
 * - SERVER: サーバーで動く機能（プレイヤーとサーバーのどちらにも要る機能もここ）。
 * - CLIENT: 自分の画面（クライアント）だけで動く機能。
 * 設定ファイルの節（FeatureCategory）とは別。節は変えないので、今までの設定はそのまま使える。
 */
public enum FeatureSide {
    SERVER("server"),
    CLIENT("client");

    private final String id;

    FeatureSide(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "minecrafttweak.side." + id;
    }
}
