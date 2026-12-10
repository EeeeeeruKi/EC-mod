package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.Feedback;
import net.minecraft.util.text.TextFormatting;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * 意見箱の一覧。「送った」（このパソコンから送ったもの）と「届いた」（このパソコンで開いたサーバーに届いたもの）を切り替えて見る。
 * 行を押すと、その報告の中身を全部出す。
 */
public class FeedbackListScreen extends Screen {
    private static final int ROW_HEIGHT = 22, LIST_TOP = 56;

    private final Screen parent;
    private static Feedback.Box box = Feedback.Box.SENT;
    private List<Feedback.Entry> entries = new ArrayList<>();
    private Feedback.Entry open;
    private List<FormattedCharSequence> lines = new ArrayList<>();
    private int page, pageCount = 1;

    public FeedbackListScreen(Screen parent) {
        super(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.feedback.list.title"));
        this.parent = parent;
    }

    private static Component kindName(Feedback.Entry e) {
        return com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.feedback.kind." + e.kind);
    }

    @Override
    protected void init() {
        int w = Math.min(320, width - 40);
        int left = (width - w) / 2;
        if (open != null) {
            // 1件の中身
            lines = new ArrayList<>();
            lines.addAll(font.split(com.eeeeeeruki.minecrafttweak.legacy.Component.literal(open.subject).withStyle(TextFormatting.WHITE), w));
            lines.addAll(font.split(com.eeeeeeruki.minecrafttweak.legacy.Component.literal(open.time + "  ").append(kindName(open))
                    .append(open.from != null ? com.eeeeeeruki.minecrafttweak.legacy.Component.literal("  " + open.from) : com.eeeeeeruki.minecrafttweak.legacy.Component.empty())
                    .withStyle(TextFormatting.GRAY), w));
            lines.addAll(font.split(com.eeeeeeruki.minecrafttweak.legacy.Component.literal(open.env).withStyle(TextFormatting.DARK_GRAY), w));
            lines.add(FormattedCharSequence.EMPTY);
            for (String para : open.body.split("\n")) {
                lines.addAll(font.split(com.eeeeeeruki.minecrafttweak.legacy.Component.literal(para), w));
            }
            addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(CommonComponents.GUI_BACK, b -> {
                open = null;
                this.init(this.minecraft, this.width, this.height);
            }).bounds(width / 2 - 100, height - 30, 200, 20).build());
            return;
        }

        int half = (w - 4) / 2;
        Button sent = addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.feedback.box.sent"), b -> {
                    box = Feedback.Box.SENT;
                    page = 0;
                    this.init(this.minecraft, this.width, this.height);
                }).bounds(left, 28, half, 20)
                .tooltip(Tooltip.create(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.feedback.box.sent.tooltip")))
                .build());
        sent.active = box != Feedback.Box.SENT;
        Button inbox = addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.feedback.box.inbox"), b -> {
                    box = Feedback.Box.INBOX;
                    page = 0;
                    this.init(this.minecraft, this.width, this.height);
                }).bounds(left + w - half, 28, half, 20)
                .tooltip(Tooltip.create(com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.feedback.box.inbox.tooltip")))
                .build());
        inbox.active = box != Feedback.Box.INBOX;

        entries = Feedback.list(box);
        int perPage = Math.max(1, (height - 64 - LIST_TOP) / ROW_HEIGHT);
        pageCount = Math.max(1, (entries.size() + perPage - 1) / perPage);
        page = Math.max(0, Math.min(page, pageCount - 1));
        int start = page * perPage, end = Math.min(entries.size(), start + perPage);
        for (int i = start; i < end; i++) {
            Feedback.Entry e = entries.get(i);
            Component label = com.eeeeeeruki.minecrafttweak.legacy.Component.literal("[").append(kindName(e)).append("] ")
                    .withStyle("bug".equals(e.kind) ? TextFormatting.RED : TextFormatting.AQUA)
                    .append(com.eeeeeeruki.minecrafttweak.legacy.Component.literal(e.subject).withStyle(TextFormatting.WHITE));
            addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(label, b -> {
                        open = e;
                        this.init(this.minecraft, this.width, this.height);
                    }).bounds(left, LIST_TOP + (i - start) * ROW_HEIGHT, w, 20)
                    .tooltip(Tooltip.create(com.eeeeeeruki.minecrafttweak.legacy.Component.literal(e.time + (e.from != null ? "  " + e.from : ""))))
                    .build());
        }
        if (pageCount > 1) {
            Button prev = addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(com.eeeeeeruki.minecrafttweak.legacy.Component.literal("<"), b -> {
                page--;
                this.init(this.minecraft, this.width, this.height);
            }).bounds(width / 2 - 60, height - 56, 20, 20).build());
            prev.active = page > 0;
            Button next = addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(com.eeeeeeruki.minecrafttweak.legacy.Component.literal(">"), b -> {
                page++;
                this.init(this.minecraft, this.width, this.height);
            }).bounds(width / 2 + 40, height - 56, 20, 20).build());
            next.active = page < pageCount - 1;
        }
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, height - 30, 200, 20).build());
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        renderBackground(graphics.pose());
        super.render(graphics.pose(), mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        int w = Math.min(320, width - 40);
        int left = (width - w) / 2;
        if (open != null) {
            int y = 30;
            for (FormattedCharSequence line : lines) {
                if (y > height - 44) {
                    break;
                }
                graphics.drawString(font, line, left, y, 0xFFFFFF);
                y += 10;
            }
            return;
        }
        if (entries.isEmpty()) {
            graphics.drawCenteredString(font, com.eeeeeeruki.minecrafttweak.legacy.Component.translatable("minecrafttweak.feedback.list.empty"), width / 2, LIST_TOP + 10, 0xAAAAAA);
        }
        if (pageCount > 1) {
            graphics.drawCenteredString(font, (page + 1) + " / " + pageCount, width / 2, height - 50, 0xFFFFFF);
        }
        graphics.drawCenteredString(font, com.eeeeeeruki.minecrafttweak.legacy.Component.literal("config/minecrafttweak/feedback/" + box.folder + "/"), width / 2, height - 42, 0x555555);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
