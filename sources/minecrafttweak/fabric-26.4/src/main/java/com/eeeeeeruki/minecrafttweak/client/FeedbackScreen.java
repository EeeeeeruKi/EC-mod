package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.Feedback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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
    private static Feedback.Kind kind = Feedback.Kind.BUG;
    // 画面の大きさが変わって作り直しても、書いた文章が消えないように残しておく
    private static String keptSubject = "", keptBody = "";
    private Component message = Component.empty();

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

        int half = (w - 4) / 2;
        addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.feedback.send"), b -> send())
                .bounds(left, top + 104, half, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.feedback.send.tooltip")))
                .build());
        addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.feedback.list"), b -> {
                    keep();
                    if (minecraft != null) {
                        minecraft.gui.setScreen(new FeedbackListScreen(this));
                    }
                }).bounds(left + w - half, top + 104, half, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.feedback.list.tooltip")))
                .build());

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
        if (keptSubject.trim().isEmpty() || keptBody.trim().isEmpty()) {
            message = Component.translatable("minecrafttweak.feedback.empty").withStyle(ChatFormatting.YELLOW);
            return;
        }
        long wait = Feedback.cooldownLeftMs();
        if (wait > 0) {
            message = Component.translatable("minecrafttweak.feedback.too_soon", (wait + 999) / 1000).withStyle(ChatFormatting.YELLOW);
            return;
        }
        byte[] data;
        try {
            data = Feedback.saveSent(kind, keptSubject, keptBody);
        } catch (Exception e) {
            message = Component.translatable("minecrafttweak.feedback.failed").withStyle(ChatFormatting.RED);
            return;
        }
        // ほかの人のサーバーに入っていて、そこにこのMODがあれば、サーバーのホストにも届ける
        boolean toServer = com.eeeeeeruki.minecrafttweak.core.HostSettings.active();
        if (toServer) {
            com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork.sendUpload(0, 1, Feedback.UPLOAD_CAPTION, data);
        }
        keptSubject = "";
        keptBody = "";
        subjectBox.setValue("");
        bodyBox.setValue("");
        message = Component.translatable("minecrafttweak.feedback.sending").withStyle(ChatFormatting.GRAY);
        // 作者の受け取り口にも送る（終わったらゲームのスレッドで結果を出す）
        Feedback.sendOnline(data, r -> net.minecraft.client.Minecraft.getInstance().execute(() -> {
            String key = switch (r) {
                case SENT -> "minecrafttweak.feedback.sent";
                case NOT_READY -> "minecrafttweak.feedback.saved_not_ready";
                default -> "minecrafttweak.feedback.saved_offline";
            };
            message = Component.translatable(key).withStyle(r == Feedback.Online.SENT ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
            if (toServer) {
                message = message.copy().append(Component.translatable("minecrafttweak.feedback.also_server").withStyle(ChatFormatting.GREEN));
            }
        }));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
        float partialTick = graphics.partialTicks();
        super.extractRenderState(graphics);
        int w = Math.min(300, width - 40);
        int left = (width - w) / 2;
        com.eeeeeeruki.minecrafttweak.compat.Draw.drawCenteredString(graphics, font, title, width / 2, 15, 0xFFFFFF);
        com.eeeeeeruki.minecrafttweak.compat.Draw.drawString(graphics, font, Component.translatable("minecrafttweak.feedback.subject"), left, 66, 0xAAAAAA);
        com.eeeeeeruki.minecrafttweak.compat.Draw.drawString(graphics, font, Component.translatable("minecrafttweak.feedback.body"), left, 104, 0xAAAAAA);
        com.eeeeeeruki.minecrafttweak.compat.Draw.drawCenteredString(graphics, font, message, width / 2, 172, 0xFFFFFF);
        com.eeeeeeruki.minecrafttweak.compat.Draw.drawCenteredString(graphics, font, Component.translatable("minecrafttweak.feedback.note", Feedback.environment()),
                width / 2, height - 46, 0x777777);
    }

    @Override
    public void onClose() {
        keep();
        if (minecraft != null) {
            minecraft.gui.setScreen(parent);
        }
    }
}
