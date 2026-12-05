package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.legacy.LButton;
import com.eeeeeeruki.minecrafttweak.legacy.LScreen;
import com.eeeeeeruki.minecrafttweak.legacy.LTextBox;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.init.Items;
import net.minecraft.init.Blocks;
import net.minecraft.util.text.TextFormatting;
import org.lwjgl.input.Keyboard;

import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;


/**
 * 設定コードの画面（ホームの「設定コード」から開く）。
 * 下の欄に設定コード（例: 1-t,1a-0,v1-12,s3-f）を貼って「インポート」を押すと、まとめて変更できる。
 * 「MODのコード」「描画のコード」で、初期値と違う設定だけをコードにしてクリップボードに写す。
 */
public class CodeScreen extends LScreen {

    private final GuiScreen parent;
    private LTextBox textBox;
    private String pendingText;
    private Component resultMessage = Component.empty();

    public CodeScreen(GuiScreen parent) {
        super(Component.translatable("minecrafttweak.config.code_screen"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        // 設定コード欄
        int boxWidth = Math.min(250, width - 90);
        int boxLeft = (width - boxWidth - 68) / 2;
        textBox = new LTextBox(fontRenderer, boxLeft, height / 2 - 20, boxWidth, 20);
        textBox.setMaxLength(32000);
        
        textBox.setValue(pendingText != null ? pendingText : "");
        pendingText = null;
        addButton(textBox);
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.config.import"), b -> applyText())
                .bounds(boxLeft + boxWidth + 4, height / 2 - 20, 64, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.config.import.tooltip")))
                .build());

        // コピーと切り替え
        int w = Math.min(78, (width - 20) / 4);
        int left = width / 2 - w * 2;
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.config.copy_mod"), b -> copy(TextSettings.Group.MOD))
                .bounds(left, height / 2 + 20, w - 2, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.config.copy_mod.tooltip")))
                .build());
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.config.copy_client"), b -> copy(TextSettings.Group.CLIENT))
                .bounds(left + w, height / 2 + 20, w - 2, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.config.copy_client.tooltip")))
                .build());
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(toggleText("minecrafttweak.config.compress", compress), b -> {
                    compress = !compress;
                    b.setMessage(toggleText("minecrafttweak.config.compress", compress));
                }).bounds(left + w * 2, height / 2 + 20, w - 2, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.config.compress.tooltip")))
                .build());
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(toggleText("minecrafttweak.config.reset_first", resetFirst), b -> {
                    resetFirst = !resetFirst;
                    b.setMessage(toggleText("minecrafttweak.config.reset_first", resetFirst));
                }).bounds(left + w * 3, height / 2 + 20, w - 2, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.config.reset_first.tooltip")))
                .build());

        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.config.codes"), b -> {
            if (mc != null) {
                mc.displayGuiScreen(new CodeListScreen(this));
            }
        }).bounds(width / 2 - 100, height - 56, 200, 20).build());
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 - 100, height - 30, 200, 20).build());
    }

    /** 圧縮するか / インポートの前に初期値に戻すか（ゲームを閉じるまで覚えておく）。 */
    private static boolean compress = false;
    private static boolean resetFirst = false;

    private static Component toggleText(String key, boolean value) {
        return Component.translatable(key).append(": ").append(TextSettings.onOff(value));
    }

    private void copy(TextSettings.Group group) {
        if (mc == null) {
            return;
        }
        String code = TextSettings.currentText(group, true);
        if (code.isEmpty()) {
            resultMessage = Component.translatable("minecrafttweak.config.copied_empty").withStyle(TextFormatting.YELLOW);
            return;
        }
        boolean shorterRaw = false;
        if (compress) {
            String packed = com.eeeeeeruki.minecrafttweak.core.CodeCompression.encode(code);
            if (packed.length() < code.length()) {
                code = packed;
            } else {
                shorterRaw = true; // 短いコードは圧縮すると逆に長くなるので、そのまま
            }
        }
        GuiScreen.setClipboardString(code);
        resultMessage = Component.translatable(group == TextSettings.Group.MOD
                        ? "minecrafttweak.config.copied_mod" : "minecrafttweak.config.copied_client", code.length())
                .withStyle(TextFormatting.GREEN);
        if (shorterRaw) {
            resultMessage = resultMessage.copy().append(Component.translatable("minecrafttweak.config.copied_raw"));
        }
    }

    private void keepTextAndRebuild() {
        pendingText = textBox != null ? textBox.getValue() : null;
        rebuild();
    }

    private void applyText() {
        TextSettings.Result result = TextSettings.apply(textBox.getValue(), true, resetFirst);
        if (!result.errors().isEmpty()) {
            resultMessage = result.errors().get(0).copy().withStyle(TextFormatting.RED);
        } else {
            resultMessage = Component.translatable("minecrafttweak.config.applied", result.changed())
                    .withStyle(TextFormatting.GREEN);
        }
        // 成功したときは入力欄を空にする。エラーのときは入力をそのまま残す。
        pendingText = result.errors().isEmpty() ? null : textBox.getValue();
        String keep = pendingText;
        rebuild();
        if (keep != null) {
            textBox.setValue(keep);
        }
    }

    @Override
    protected boolean keyPressed(char typedChar, int keyCode) {
        if (textBox != null && textBox.isFocused() && (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER)) {
            applyText();
            return true;
        }
        return false;
    }

    @Override
    protected void render(int mouseX, int mouseY, float partialTick) {
        drawCentered(title, width / 2, 12, 0xFFFFFF);

        drawCentered(Component.translatable("minecrafttweak.config.text_help"),
                width / 2, height / 2 - 34, 0xAAAAAA);
        drawCentered(resultMessage, width / 2, height / 2 + 6, 0xFFFFFF);
    }

    @Override
    public void onClose() {
        if (mc != null) {
            mc.displayGuiScreen(parent);
        }
    }
}
