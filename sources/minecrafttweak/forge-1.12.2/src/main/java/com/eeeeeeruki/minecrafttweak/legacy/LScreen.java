package com.eeeeeeruki.minecrafttweak.legacy;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.12.2 の画面を、新しい版の Screen と同じような形で書くための土台。
 * init() でボタンや入力欄を足し、render() で文字を描く。Esc や「完了」は onClose() で前の画面に戻る。
 */
public abstract class LScreen extends GuiScreen {
    protected final Component title;
    protected final List<LTextBox> textBoxes = new ArrayList<>();

    protected LScreen(Component title) {
        this.title = title;
    }

    /** ボタンや入力欄を作る（画面を開いたとき・大きさが変わったとき・作り直すとき）。 */
    protected abstract void init();

    /** ボタンの上に文字などを描く。 */
    protected void render(int mouseX, int mouseY, float partialTicks) {
    }

    /** 作り直す（新しい版の this.init(minecraft, width, height) と同じ）。 */
    protected void rebuild() {
        initGui();
    }

    @Override
    public final void initGui() {
        Keyboard.enableRepeatEvents(true);
        buttonList.clear();
        textBoxes.clear();
        init();
    }

    public LButton button(Component message, java.util.function.Consumer<LButton> onPress, int x, int y, int w, int h) {
        return addButton(new LButton(x, y, w, h, message, onPress));
    }

    protected LTextBox addButton(LTextBox box) {
        return addBox(box);
    }

    public LTextBox addBox(LTextBox box) {
        textBoxes.add(box);
        return box;
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button instanceof LButton) {
            ((LButton) button).press();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            onClose();
            return;
        }
        if (keyPressed(typedChar, keyCode)) {
            return;
        }
        for (LTextBox box : textBoxes) {
            if (box.isFocused() && box.textboxKeyTyped(typedChar, keyCode)) {
                return;
            }
        }
    }

    /** キーが押されたとき。使ったら true。 */
    protected boolean keyPressed(char typedChar, int keyCode) {
        return false;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        for (LTextBox box : textBoxes) {
            box.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void updateScreen() {
        for (LTextBox box : textBoxes) {
            box.updateCursorCounter();
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        super.drawScreen(mouseX, mouseY, partialTicks);
        for (LTextBox box : textBoxes) {
            box.drawTextBox();
        }
        render(mouseX, mouseY, partialTicks);
        Component tip = null;
        for (GuiButton b : buttonList) {
            if (b instanceof LButton && ((LButton) b).tooltip != null && ((LButton) b).isHovered(mouseX, mouseY)) {
                tip = ((LButton) b).tooltip;
            }
        }
        for (LTextBox box : textBoxes) {
            if (box.tooltip != null && box.isHovered(mouseX, mouseY)) {
                tip = box.tooltip;
            }
        }
        if (tip != null) {
            drawTip(tip, mouseX, mouseY);
        }
    }

    protected void drawTip(Component tip, int mouseX, int mouseY) {
        List<String> lines = new ArrayList<>();
        for (String part : tip.getFormatted().split("\n")) {
            lines.addAll(fontRenderer.listFormattedStringToWidth(part, Math.max(120, width / 2)));
        }
        drawHoveringText(lines, mouseX, mouseY);
        GlStateManager.disableLighting();
    }

    public void onClose() {
        mc.displayGuiScreen(parentScreen());
    }

    /** 戻る先の画面（null ならゲームに戻る）。 */
    protected GuiScreen parentScreen() {
        return null;
    }

    // ---- 描くための小さな道具

    public void drawCentered(Component text, int x, int y, int color) {
        String s = text.getFormatted();
        fontRenderer.drawStringWithShadow(s, x - fontRenderer.getStringWidth(s) / 2f, y, color);
    }

    public void drawCentered(String s, int x, int y, int color) {
        fontRenderer.drawStringWithShadow(s, x - fontRenderer.getStringWidth(s) / 2f, y, color);
    }

    public void drawLeft(Component text, int x, int y, int color) {
        fontRenderer.drawStringWithShadow(text.getFormatted(), x, y, color);
    }

    public int textWidth(Component text) {
        return fontRenderer.getStringWidth(text.getFormatted());
    }

    public int textWidth(String text) {
        return fontRenderer.getStringWidth(text);
    }

    public List<String> wrap(Component text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        for (String part : text.getFormatted().split("\n")) {
            lines.addAll(fontRenderer.listFormattedStringToWidth(part, maxWidth));
        }
        return lines;
    }

    public void renderItem(ItemStack stack, int x, int y) {
        RenderHelper.enableGUIStandardItemLighting();
        itemRender.renderItemAndEffectIntoGUI(stack, x, y);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.enableBlend();
    }
}
