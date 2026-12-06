package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.Feedback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * 意見箱の画面（設定のホームの左下の小さいボタンから開く）。
 * 「バグ報告」か「意見」を選んで、件名と内容を書いて送る。
 */
public class FeedbackScreen extends Screen {
    private final Screen parent;
    private EditBox subjectBox, bodyBox;
    private Button sendButton;
    private static Feedback.Kind kind = Feedback.Kind.BUG;
    // 画面の大きさが変わって作り直しても、書いた文章が消えないように残しておく
    private static String keptSubject = "", keptBody = "";
    private Component message = Component.empty();
    private boolean sending;

    public FeedbackScreen(Screen parent) {
        super(Component.translatable("minecrafttweak.feedback.title"));
        this.parent = parent;
    }

    private static Component kindText() {
        return Component.translatable("minecrafttweak.feedback.kind")
                .append(Component.translatable("minecrafttweak.feedback.kind." + kind.id));
    }

    @Override
    protected void init() {
        int w = Math.min(300, width - 40);
        int left = (width - w) / 2;
        int top = 40;
        addRenderableWidget(Button.builder(kindText(), b -> {
                    keep();
                    kind = kind == Feedback.Kind.BUG ? Feedback.Kind.IDEA : Feedback.Kind.BUG;
                    b.setMessage(kindText());
                }).bounds(left, top, w, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.feedback.kind.tooltip")))
                .build());

        subjectBox = new EditBox(font, left, top + 38, w, 20, Component.translatable("minecrafttweak.feedback.subject"));
        subjectBox.setMaxLength(Feedback.MAX_SUBJECT);
        subjectBox.setHint(Component.translatable("minecrafttweak.feedback.subject.hint").withStyle(ChatFormatting.DARK_GRAY));
        subjectBox.setValue(keptSubject);
        addRenderableWidget(subjectBox);

        bodyBox = new EditBox(font, left, top + 76, w, 20, Component.translatable("minecrafttweak.feedback.body"));
        bodyBox.setMaxLength(Feedback.MAX_BODY);
        bodyBox.setHint(Component.translatable("minecrafttweak.feedback.body.hint").withStyle(ChatFormatting.DARK_GRAY));
        bodyBox.setValue(keptBody);
        addRenderableWidget(bodyBox);

        sendButton = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.feedback.send"), b -> send())
                .bounds(left, top + 104, w, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.feedback.send.tooltip")))
                .build());
        sendButton.active = !sending;

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, height - 30, 200, 20).build());
    }

    private void keep() {
        if (subjectBox != null) {
            keptSubject = subjectBox.getValue();
            keptBody = bodyBox.getValue();
        }
    }

    private void send() {
        keep();
        sending = true;
        sendButton.active = false;
        message = Component.translatable("minecrafttweak.feedback.sending").withStyle(ChatFormatting.GRAY);
        Feedback.send(kind, keptSubject, keptBody, result -> Minecraft.getInstance().execute(() -> done(result)));
    }

    private void done(Feedback.Result result) {
        sending = false;
        if (sendButton != null) {
            sendButton.active = true;
        }
        switch (result) {
            case SENT -> {
                keptSubject = "";
                keptBody = "";
                if (subjectBox != null) {
                    subjectBox.setValue("");
                    bodyBox.setValue("");
                }
                message = Component.translatable("minecrafttweak.feedback.sent").withStyle(ChatFormatting.GREEN);
            }
            case EMPTY -> message = Component.translatable("minecrafttweak.feedback.empty").withStyle(ChatFormatting.YELLOW);
            case TOO_SOON -> message = Component.translatable("minecrafttweak.feedback.too_soon",
                    (Feedback.cooldownLeftMs() + 999) / 1000).withStyle(ChatFormatting.YELLOW);
            case NOT_READY -> message = Component.translatable("minecrafttweak.feedback.not_ready").withStyle(ChatFormatting.YELLOW);
            default -> message = Component.translatable("minecrafttweak.feedback.failed").withStyle(ChatFormatting.RED);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
//#if MC<12002
        renderBackground(graphics);
//#endif
        super.render(graphics, mouseX, mouseY, partialTick);
        int w = Math.min(300, width - 40);
        int left = (width - w) / 2;
        graphics.drawCenteredString(font, title, width / 2, 15, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("minecrafttweak.feedback.subject"), left, 66, 0xAAAAAA);
        graphics.drawString(font, Component.translatable("minecrafttweak.feedback.body"), left, 104, 0xAAAAAA);
        graphics.drawCenteredString(font, message, width / 2, 172, 0xFFFFFF);
        graphics.drawCenteredString(font, Component.translatable("minecrafttweak.feedback.note", Feedback.environment()),
                width / 2, height - 46, 0x777777);
    }

    @Override
    public void onClose() {
        keep();
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
