//#file-if LISTREFRESH
package com.eeeeeeruki.minecrafttweak.mixin.serverlist;

import com.eeeeeeruki.minecrafttweak.client.serverlist.ServerRefresh;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** マルチプレイの一覧の1行。見えている間だけ、決めた間隔で問い合わせなおす。 */
@Mixin(ServerSelectionList.OnlineServerEntry.class)
public abstract class ServerEntryMixin {
    @Shadow
    @Final
    private JoinMultiplayerScreen screen;
    @Shadow
    @Final
    private ServerData serverData;
    @Unique
    private final ServerRefresh.Slot minecrafttweak$slot = new ServerRefresh.Slot();

    @Shadow
    private void refreshStatus() {
    }

    @Shadow
    public abstract void updateServerList();

    @Inject(method = "render", at = @At("HEAD"))
    private void minecrafttweak$autoRefresh(GuiGraphics graphics, int index, int top, int left, int width, int height,
                                            int mouseX, int mouseY, boolean hovering, float partialTick, CallbackInfo ci) {
        ServerRefresh.onRender(minecrafttweak$slot, screen, serverData, this::refreshStatus, this::updateServerList);
    }
}
