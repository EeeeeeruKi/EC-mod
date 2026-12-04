//#file-if FABRIC and MODMENU
package com.eeeeeeruki.minecrafttweak.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Mod Menu の「設定」ボタンから、このmodの設定画面を開く。 */
public final class ModMenuEntry implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return TweakConfigScreen::new;
    }
}
