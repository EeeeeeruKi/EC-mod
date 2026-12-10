//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.mixin.chatx;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** チャットの追加機能: チャットの中身（メッセージ・行・スクロール）を読む。 */
@Mixin(ChatComponent.class)
public interface ChatxComponentAccess {
    @Accessor("allMessages")
    List<GuiMessage> minecrafttweak$all();

    @Accessor("trimmedMessages")
    List<GuiMessage.Line> minecrafttweak$trimmed();

    @Accessor("chatScrollbarPos")
    int minecrafttweak$scroll();

//#if MC>=12005
    @Invoker("refreshTrimmedMessages")
    void minecrafttweak$refresh();
//#else
    @Invoker("refreshTrimmedMessage")
    void minecrafttweak$refresh();
//#endif
}
