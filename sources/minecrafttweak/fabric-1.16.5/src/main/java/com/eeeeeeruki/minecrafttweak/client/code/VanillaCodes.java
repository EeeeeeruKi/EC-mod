package com.eeeeeeruki.minecrafttweak.client.code;

import com.eeeeeeruki.minecrafttweak.core.CodeEntry;
import com.eeeeeeruki.minecrafttweak.core.CodeProvider;
import net.minecraft.network.chat.Component;

import java.util.Collections;
import java.util.List;

/** バニラの設定（頭文字 v）。1.19 より前の版は設定の作りがちがうので、この版では使えない（空）。 */
public final class VanillaCodes implements CodeProvider {
    @Override
    public String prefix() {
        return "v";
    }

    @Override
    public Component displayName() {
        return new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.code.provider.v");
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
