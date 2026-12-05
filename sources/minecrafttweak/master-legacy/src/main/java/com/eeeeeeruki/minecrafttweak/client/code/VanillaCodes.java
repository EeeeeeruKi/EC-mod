package com.eeeeeeruki.minecrafttweak.client.code;

import com.eeeeeeruki.minecrafttweak.core.CodeEntry;
import com.eeeeeeruki.minecrafttweak.core.CodeProvider;
import com.eeeeeeruki.minecrafttweak.legacy.Component;

import java.util.Collections;
import java.util.List;

/**
 * バニラの設定を設定コードで変える（v...）。
 * 1.12.2 の設定はつくりが新しい版と大きくちがうので、この版では使えない（ほかの版とコードをそろえるために残している）。
 */
public final class VanillaCodes implements CodeProvider {
    @Override
    public String prefix() {
        return "v";
    }

    @Override
    public Component displayName() {
        return Component.translatable("minecrafttweak.code.provider.v");
    }

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public boolean clientOnly() {
        return true;
    }

    @Override
    public List<CodeEntry> entries() {
        return Collections.emptyList();
    }

    @Override
    public void afterApply() {
    }
}
