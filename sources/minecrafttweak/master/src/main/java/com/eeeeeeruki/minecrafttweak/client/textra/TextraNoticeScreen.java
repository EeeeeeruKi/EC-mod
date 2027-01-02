//#file-if TEXTRA
package com.eeeeeeruki.minecrafttweak.client.textra;

import com.eeeeeeruki.minecrafttweak.textra.TextraClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** TexTra を使う前の警告。利用規約で表示と承諾が決められている事項（別紙1・別紙2）も出す。 */
public class TextraNoticeScreen extends Screen {
    private static final int LINE = 11;
    private static final String JAPANESE = "[\\u3000-\\u9fff\\uff00-\\uffef]";
    private final Screen parent;
    private List<FormattedCharSequence> lines = List.of();
    private int scroll;
    private int top;
    private int bottom;

    public TextraNoticeScreen(Screen parent) {
        super(Component.translatable("minecrafttweak.textra.notice.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int textWidth = Math.min(340, width - 30);
        List<FormattedCharSequence> all = new ArrayList<>();
        for (int i = 1; i <= 14; i++) {
            // 半角スペースがあると、日本語の途中でもそこで改行されてしまうので、日本語のとなりのスペースは詰める
            String text = Component.translatable("minecrafttweak.textra.notice." + i).getString()
                    .replaceAll(" (?=(?:§.)*" + JAPANESE + ")|(?<=" + JAPANESE + ") ", "");
            all.addAll(font.split(Component.literal(text), textWidth));
        }
        lines = all;
        top = 28;
        bottom = height - 58;
        addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.textra.notice.terms"),
                        b -> ConfirmLinkScreen.confirmLinkNow(this, TextraClient.BASE + "/content/policy/"))
                .bounds(width / 2 - 154, height - 50, 150, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.feature.textra_translate.screen"),
                        b -> ConfirmLinkScreen.confirmLinkNow(this, TextraClient.BASE))
                .bounds(width / 2 + 4, height - 50, 150, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.textra.notice.accept"), b -> {
            TextraTranslator.accept();
            leave();
        }).bounds(width / 2 - 154, height - 26, 150, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.textra.notice.decline"),
                b -> onClose()).bounds(width / 2 + 4, height - 26, 150, 20).build());
    }

    private void leave() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    /** Esc で閉じたときも、同意しなかったことにする。 */
    @Override
    public void onClose() {
        TextraTranslator.decline();
        leave();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        int max = Math.max(0, lines.size() - (bottom - top) / LINE);
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(sy) * 2));
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 10, 0xFFFF55);
        int left = (width - Math.min(340, width - 30)) / 2;
        int y = top;
        for (int i = scroll; i < lines.size() && y + LINE <= bottom; i++, y += LINE) {
            graphics.drawString(font, lines.get(i), left, y, 0xFFFFFF);
        }
    }
}
