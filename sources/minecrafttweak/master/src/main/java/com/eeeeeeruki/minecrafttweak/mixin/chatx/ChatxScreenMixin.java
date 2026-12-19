//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.mixin.chatx;

import com.eeeeeeruki.minecrafttweak.chat.ChatExtras;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** チャットの追加機能: チャット画面のマウス・キー・描画を受け取る（どのローダーでも同じ書き方にするため mixin で）。 */
@Mixin(ChatScreen.class)
public abstract class ChatxScreenMixin extends Screen {
    protected ChatxScreenMixin(Component title) {
        super(title);
    }

//#if MC>=12109
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$click(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (ChatExtras.mousePressed((ChatScreen) (Object) this, event.x(), event.y(), event.button())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$key(net.minecraft.client.input.KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (ChatExtras.keyPressed((ChatScreen) (Object) this, event.key(), event.isCopy())) {
            cir.setReturnValue(true);
        }
    }
//#else
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$click(double x, double y, int button, CallbackInfoReturnable<Boolean> cir) {
        if (ChatExtras.mousePressed((ChatScreen) (Object) this, x, y, button)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$key(int key, int scancode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (ChatExtras.keyPressed((ChatScreen) (Object) this, key, Screen.isCopy(key))) {
            cir.setReturnValue(true);
        }
    }
//#endif

//#if MC>=260400
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void minecrafttweak$render(net.minecraft.client.gui.GuiGraphicsExtractor graphics, CallbackInfo ci) {
        ChatExtras.render((ChatScreen) (Object) this, graphics, graphics.mouseX(), graphics.mouseY());
    }
//#elif MC>=12000
    @Inject(method = "render", at = @At("TAIL"))
    private void minecrafttweak$render(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        ChatExtras.render((ChatScreen) (Object) this, graphics, mouseX, mouseY);
    }
//#else
    @Inject(method = "render", at = @At("TAIL"))
    private void minecrafttweak$render(com.mojang.blaze3d.vertex.PoseStack pose, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        ChatExtras.render((ChatScreen) (Object) this, new com.eeeeeeruki.minecrafttweak.compat.GuiGraphics(pose), mouseX, mouseY);
    }
//#endif

    @Inject(method = "removed", at = @At("TAIL"))
    private void minecrafttweak$closed(CallbackInfo ci) {
        ChatExtras.closed();
    }

//#if MC>=12109
    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        if (ChatExtras.mouseDragged(event.x(), event.y(), event.button())) {
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        ChatExtras.mouseReleased(event.button());
        return super.mouseReleased(event);
    }
//#else
    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (ChatExtras.mouseDragged(x, y, button)) {
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        ChatExtras.mouseReleased(button);
        return super.mouseReleased(x, y, button);
    }
//#endif
}
