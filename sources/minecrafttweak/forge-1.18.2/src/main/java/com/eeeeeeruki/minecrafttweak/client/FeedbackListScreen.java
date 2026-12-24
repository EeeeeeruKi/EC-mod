package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.Feedback;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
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
    private Component logMessage = net.minecraft.network.chat.TextComponent.EMPTY.copy();
    private List<FormattedCharSequence> lines = new ArrayList<>();
    private int page, pageCount = 1;

    public FeedbackListScreen(Screen parent) {
        super(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.list.title"));
        this.parent = parent;
    }

    private static Component kindName(Feedback.Entry e) {
        return new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.kind." + e.kind);
    }

    @Override
    protected void init() {
        int w = Math.min(320, width - 40);
        int left = (width - w) / 2;
        if (open != null) {
            // 1件の中身
            lines = new ArrayList<>();
            lines.addAll(font.split(new net.minecraft.network.chat.TextComponent(open.subject).withStyle(ChatFormatting.WHITE), w));
            lines.addAll(font.split(new net.minecraft.network.chat.TextComponent(open.time + "  ").append(kindName(open))
                    .append(open.from != null ? new net.minecraft.network.chat.TextComponent("  " + open.from) : net.minecraft.network.chat.TextComponent.EMPTY.copy())
                    .withStyle(ChatFormatting.GRAY), w));
            lines.addAll(font.split(new net.minecraft.network.chat.TextComponent(open.env).withStyle(ChatFormatting.DARK_GRAY), w));
            lines.add(FormattedCharSequence.EMPTY);
            for (String para : open.body.split("\n")) {
                lines.addAll(font.split(new net.minecraft.network.chat.TextComponent(para), w));
            }
            if (open.log != null) {
                // ログを見る・自分が置いたログを mclo.gs から消す
                String url = open.log;
                boolean mine = open.canDeleteLog();
                int bw = mine ? 98 : 200;
                addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.log.open"), b -> {
                            if (minecraft != null) {
                                minecraft.setScreen(new ConfirmLinkScreen(ok -> {
                                    if (ok) {
                                        Util.getPlatform().openUri(url);
                                    }
                                    minecraft.setScreen(this);
                                }, url, false));
                            }
                        }).bounds(width / 2 - 100, height - 54, bw, 20)
                        .tooltip(Tooltip.create(new net.minecraft.network.chat.TextComponent(url))).build());
                if (mine) {
                    addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.log.delete"), b -> deleteLog(b, open))
                            .bounds(width / 2 + 2, height - 54, 98, 20)
                            .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.log.delete.tooltip"))).build());
                }
            }
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(CommonComponents.GUI_BACK, b -> {
                open = null;
                logMessage = net.minecraft.network.chat.TextComponent.EMPTY.copy();
                this.init(this.minecraft, this.width, this.height);
            }).bounds(width / 2 - 100, height - 30, 200, 20).build());
            return;
        }

        int half = (w - 4) / 2;
        Button sent = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.box.sent"), b -> {
                    box = Feedback.Box.SENT;
                    page = 0;
                    this.init(this.minecraft, this.width, this.height);
                }).bounds(left, 28, half, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.box.sent.tooltip")))
                .build());
        sent.active = box != Feedback.Box.SENT;
        Button inbox = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.box.inbox"), b -> {
                    box = Feedback.Box.INBOX;
                    page = 0;
                    this.init(this.minecraft, this.width, this.height);
                }).bounds(left + w - half, 28, half, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.box.inbox.tooltip")))
                .build());
        inbox.active = box != Feedback.Box.INBOX;

        entries = Feedback.list(box);
        int perPage = Math.max(1, (height - 64 - LIST_TOP) / ROW_HEIGHT);
        pageCount = Math.max(1, (entries.size() + perPage - 1) / perPage);
        page = Math.max(0, Math.min(page, pageCount - 1));
        int start = page * perPage, end = Math.min(entries.size(), start + perPage);
        for (int i = start; i < end; i++) {
            Feedback.Entry e = entries.get(i);
            Component label = new net.minecraft.network.chat.TextComponent("[").append(kindName(e)).append("] ")
                    .withStyle("bug".equals(e.kind) ? ChatFormatting.RED : ChatFormatting.AQUA)
                    .append(new net.minecraft.network.chat.TextComponent(e.subject).withStyle(ChatFormatting.WHITE));
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(label, b -> {
                        open = e;
                        this.init(this.minecraft, this.width, this.height);
                    }).bounds(left, LIST_TOP + (i - start) * ROW_HEIGHT, w, 20)
                    .tooltip(Tooltip.create(new net.minecraft.network.chat.TextComponent(e.time + (e.from != null ? "  " + e.from : ""))))
                    .build());
        }
        if (pageCount > 1) {
            Button prev = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TextComponent("<"), b -> {
                page--;
                this.init(this.minecraft, this.width, this.height);
            }).bounds(width / 2 - 60, height - 56, 20, 20).build());
            prev.active = page > 0;
            Button next = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TextComponent(">"), b -> {
                page++;
                this.init(this.minecraft, this.width, this.height);
            }).bounds(width / 2 + 40, height - 56, 20, 20).build());
            next.active = page < pageCount - 1;
        }
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, height - 30, 200, 20).build());
    }

    private void deleteLog(Button button, Feedback.Entry entry) {
        button.active = false;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        Feedback.deleteLog(entry, ok -> mc.execute(() -> {
            logMessage = new net.minecraft.network.chat.TranslatableComponent(ok ? "minecrafttweak.feedback.log.deleted" : "minecrafttweak.feedback.log.delete_failed")
                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
            if (open == entry && ok) {
                // ログのない形で出しなおす
                open = new Feedback.Entry(entry.time, entry.kind, entry.subject, entry.body, entry.env, entry.from, null);
            }
            if (mc.screen == this) {
                this.init(this.minecraft, this.width, this.height);
            }
        }));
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
                if (y > height - (open.log != null ? 78 : 54)) {
                    break;
                }
                graphics.drawString(font, line, left, y, 0xFFFFFF);
                y += 10;
            }
            graphics.drawCenteredString(font, logMessage, width / 2, height - (open.log != null ? 66 : 42), 0xFFFFFF);
            return;
        }
        if (entries.isEmpty()) {
            graphics.drawCenteredString(font, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.list.empty"), width / 2, LIST_TOP + 10, 0xAAAAAA);
        }
        if (pageCount > 1) {
            graphics.drawCenteredString(font, (page + 1) + " / " + pageCount, width / 2, height - 50, 0xFFFFFF);
        }
        graphics.drawCenteredString(font, new net.minecraft.network.chat.TextComponent("config/minecrafttweak/feedback/" + box.folder + "/"), width / 2, height - 42, 0x555555);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
