package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.Feedback;
import net.minecraft.ChatFormatting;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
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
    private Component message = net.minecraft.network.chat.TextComponent.EMPTY.copy();

    public FeedbackScreen(Screen parent) {
        super(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.title"));
        this.parent = parent;
    }

    private static Component kindText() {
        return new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.kind")
                .append(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.kind." + kind.id));
    }

    @Override
    protected void init() {
        int w = Math.min(300, width - 40);
        int left = (width - w) / 2;
        int top = 40;
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(kindText(), b -> {
                    keep();
                    kind = kind == Feedback.Kind.BUG ? Feedback.Kind.IDEA : Feedback.Kind.BUG;
                    b.setMessage(kindText());
                }).bounds(left, top, w, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.kind.tooltip")))
                .build());

        subjectBox = new EditBox(font, left, top + 38, w, 20, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.subject"));
        subjectBox.setMaxLength(Feedback.MAX_SUBJECT);
        
        subjectBox.setValue(keptSubject);
        addRenderableWidget(subjectBox);

        bodyBox = new EditBox(font, left, top + 76, w, 20, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.body"));
        bodyBox.setMaxLength(Feedback.MAX_BODY);
        
        bodyBox.setValue(keptBody);
        addRenderableWidget(bodyBox);

        int half = (w - 4) / 2;
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.send"), b -> send())
                .bounds(left, top + 104, half, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.send.tooltip")))
                .build());
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.list"), b -> {
                    keep();
                    if (minecraft != null) {
                        minecraft.setScreen(new FeedbackListScreen(this));
                    }
                }).bounds(left + w - half, top + 104, half, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.list.tooltip")))
                .build());

        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(CommonComponents.GUI_DONE, b -> onClose())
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
            message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.empty").withStyle(ChatFormatting.YELLOW);
            return;
        }
        long wait = Feedback.cooldownLeftMs();
        if (wait > 0) {
            message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.too_soon", (wait + 999) / 1000).withStyle(ChatFormatting.YELLOW);
            return;
        }
        byte[] data;
        try {
            data = Feedback.saveSent(kind, keptSubject, keptBody);
        } catch (Exception e) {
            message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.failed").withStyle(ChatFormatting.RED);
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
        message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.sending").withStyle(ChatFormatting.GRAY);
        // 作者の受け取り口にも送る（終わったらゲームのスレッドで結果を出す）
        Feedback.sendOnline(data, r -> net.minecraft.client.Minecraft.getInstance().execute(() -> {
            String key = switch (r) {
                case SENT -> "minecrafttweak.feedback.sent";
                case NOT_READY -> "minecrafttweak.feedback.saved_not_ready";
                default -> "minecrafttweak.feedback.saved_offline";
            };
            message = new net.minecraft.network.chat.TranslatableComponent(key).withStyle(r == Feedback.Online.SENT ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
            if (toServer) {
                message = message.copy().append(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.also_server").withStyle(ChatFormatting.GREEN));
            }
        }));
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        renderBackground(graphics.pose());
        super.render(graphics.pose(), mouseX, mouseY, partialTick);
        int w = Math.min(300, width - 40);
        int left = (width - w) / 2;
        graphics.drawCenteredString(font, title, width / 2, 15, 0xFFFFFF);
        graphics.drawString(font, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.subject"), left, 66, 0xAAAAAA);
        graphics.drawString(font, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.body"), left, 104, 0xAAAAAA);
        graphics.drawCenteredString(font, message, width / 2, 172, 0xFFFFFF);
        graphics.drawCenteredString(font, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.note", Feedback.environment()),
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
