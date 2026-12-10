//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.mixin.chatx;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** チャットの追加機能: チャット画面の入力欄。 */
@Mixin(ChatScreen.class)
public interface ChatxScreenAccess {
    @Accessor("input")
    EditBox minecrafttweak$input();
}
