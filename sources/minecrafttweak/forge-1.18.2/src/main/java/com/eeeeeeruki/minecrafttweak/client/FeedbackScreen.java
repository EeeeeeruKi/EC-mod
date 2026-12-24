package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.AuthorMods;
import com.eeeeeeruki.minecrafttweak.core.Feedback;
import com.eeeeeeruki.minecrafttweak.core.LogShare;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 意見箱の画面（設定のホームの左下の小さいボタンから開く）。
 * 「バグ報告」か「意見」と、どのMODのことかを選んで、件名と内容を書いて送る。選べばログも付けられる。
 */
public class FeedbackScreen extends Screen {
    private static final int TOP = 30;

    private final Screen parent;
    private final List<AuthorMods.Mod> mods = AuthorMods.installed();
    private EditBox subjectBox, bodyBox;
    private Button sendButton;
    private static Feedback.Kind kind = Feedback.Kind.BUG;
    private static String modId = "minecrafttweak";
    /** ログは毎回選ぶ（前に付けたからといって、次も付けない） */
    private LogShare.Source log = LogShare.Source.NONE;
    // 画面の大きさが変わって作り直しても、書いた文章が消えないように残しておく
    private static String keptSubject = "", keptBody = "";
    private Component message = net.minecraft.network.chat.TextComponent.EMPTY.copy();
    private boolean sending;

    public FeedbackScreen(Screen parent) {
        super(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.title"));
        this.parent = parent;
    }

    private static Component kindText() {
        return new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.kind")
                .append(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.kind." + kind.id));
    }

    private AuthorMods.Mod mod() {
        for (AuthorMods.Mod m : mods) {
            if (m.id.equals(modId)) {
                return m;
            }
        }
        return mods.get(0);
    }

    private Component modText() {
        return new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.mod", mod().name);
    }

    private Component logText() {
        String detail = "";
        Path file = LogShare.find(log);
        if (log == LogShare.Source.CRASH && file != null) {
            try {
                detail = " (" + new SimpleDateFormat("M/d HH:mm").format(new Date(Files.getLastModifiedTime(file).toMillis())) + ")";
            } catch (Exception ignored) {
                // 日時が分からないだけ
            }
        }
        return new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.log",
                new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.log." + log.name().toLowerCase(java.util.Locale.ROOT)).append(detail));
    }

    @Override
    protected void init() {
        int w = Math.min(300, width - 40);
        int left = (width - w) / 2;
        int half = (w - 4) / 2;
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(kindText(), b -> {
                    keep();
                    kind = kind == Feedback.Kind.BUG ? Feedback.Kind.IDEA : Feedback.Kind.BUG;
                    b.setMessage(kindText());
                }).bounds(left, TOP, half, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.kind.tooltip")))
                .build());
        Button modButton = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(modText(), b -> {
                    modId = mods.get((mods.indexOf(mod()) + 1) % mods.size()).id;
                    b.setMessage(modText());
                }).bounds(left + w - half, TOP, half, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.mod.tooltip")))
                .build());
        modButton.active = mods.size() > 1;

        subjectBox = new EditBox(font, left, TOP + 34, w, 20, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.subject"));
        subjectBox.setMaxLength(Feedback.MAX_SUBJECT);
        
        subjectBox.setValue(keptSubject);
        addRenderableWidget(subjectBox);

        bodyBox = new EditBox(font, left, TOP + 68, w, 20, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.body"));
        bodyBox.setMaxLength(Feedback.MAX_BODY);
        
        bodyBox.setValue(keptBody);
        addRenderableWidget(bodyBox);

        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(logText(), b -> {
                    log = next(log);
                    b.setMessage(logText());
                }).bounds(left, TOP + 92, w, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.log.tooltip")))
                .build());

        int third = (w - 8) / 3;
        sendButton = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.send"), b -> send())
                .bounds(left, TOP + 116, third, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.send.tooltip")))
                .build());
        sendButton.active = !sending;
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.site"), b -> openSite())
                .bounds(left + third + 4, TOP + 116, w - third * 2 - 8, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.site.tooltip")))
                .build());
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.list"), b -> {
                    keep();
                    if (minecraft != null) {
                        minecraft.setScreen(new FeedbackListScreen(this));
                    }
                }).bounds(left + w - third, TOP + 116, third, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.list.tooltip")))
                .build());

        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, height - 26, 200, 20).build());
    }

    /** 付けない → 今のログ → 最新のクラッシュレポート（あるものだけ） */
    private static LogShare.Source next(LogShare.Source now) {
        LogShare.Source[] all = LogShare.Source.values();
        for (int i = 1; i < all.length; i++) {
            LogShare.Source s = all[(now.ordinal() + i) % all.length];
            if (s == LogShare.Source.NONE || LogShare.find(s) != null) {
                return s;
            }
        }
        return LogShare.Source.NONE;
    }

    private void keep() {
        if (subjectBox != null) {
            keptSubject = subjectBox.getValue();
            keptBody = bodyBox.getValue();
        }
    }

    private void setSending(boolean value) {
        sending = value;
        if (sendButton != null) {
            sendButton.active = !value;
        }
    }

    /** ログから消すための、本人と今いる人の名前 */
    private static List<String> playerNames() {
        Minecraft mc = Minecraft.getInstance();
        List<String> names = new ArrayList<>();
        names.add(mc.getUser().getName());
        if (mc.getConnection() != null) {
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                names.add(info.getProfile().getName());
            }
        }
        return names;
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
        setSending(true);
        message = new net.minecraft.network.chat.TranslatableComponent(log == LogShare.Source.NONE ? "minecrafttweak.feedback.sending" : "minecrafttweak.feedback.sending_log")
                .withStyle(ChatFormatting.GRAY);
        String subject = keptSubject, body = keptBody;
        Minecraft mc = Minecraft.getInstance();
        Feedback.submit(kind, mod(), subject, body, log, playerNames(), new Feedback.Progress() {
            private volatile boolean toServer, noLog;

            @Override
            public void saved(byte[] json, boolean logFailed) {
                noLog = logFailed;
                mc.execute(() -> {
                    // ほかの人のサーバーに入っていて、そこにこのMODがあれば、サーバーのホストにも届ける
                    toServer = com.eeeeeeruki.minecrafttweak.core.HostSettings.active();
                    if (toServer) {
                        com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork.sendUpload(0, 1, Feedback.UPLOAD_CAPTION, json);
                    }
                    if (keptSubject.equals(subject) && keptBody.equals(body)) {
                        keptSubject = "";
                        keptBody = "";
                        if (subjectBox != null) {
                            subjectBox.setValue("");
                            bodyBox.setValue("");
                        }
                    }
                });
            }

            @Override
            public void saveFailed() {
                mc.execute(() -> {
                    setSending(false);
                    message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.failed").withStyle(ChatFormatting.RED);
                });
            }

            @Override
            public void online(Feedback.Online r) {
                mc.execute(() -> {
                    setSending(false);
                    String key = switch (r) {
                        case SENT -> "minecrafttweak.feedback.sent";
                        case NOT_READY -> "minecrafttweak.feedback.saved_not_ready";
                        default -> "minecrafttweak.feedback.saved_offline";
                    };
                    message = new net.minecraft.network.chat.TranslatableComponent(key).withStyle(r == Feedback.Online.SENT ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
                    if (toServer) {
                        message = message.copy().append(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.also_server").withStyle(ChatFormatting.GREEN));
                    }
                    if (noLog) {
                        message = message.copy().append(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.log_failed").withStyle(ChatFormatting.YELLOW));
                    }
                });
            }
        });
    }

    /** 書いた中身を入れた報告フォームを、ブラウザーで開く（開く前に確認の画面を出す） */
    private void openSite() {
        keep();
        String body = keptBody;
        Minecraft mc = Minecraft.getInstance();
        Feedback.siteUrl(kind, mod(), keptSubject, body, (url, cut) -> mc.execute(() -> {
            if (mc.screen != this) {
                return;
            }
            if (url == null) {
                message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.site.failed").withStyle(ChatFormatting.YELLOW);
                return;
            }
            if (cut) {
                mc.keyboardHandler.setClipboard(body);
                message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.site.copied").withStyle(ChatFormatting.YELLOW);
            }
            mc.setScreen(new ConfirmScreen(open -> {
                if (open) {
                    Util.getPlatform().openUri(url);
                }
                mc.setScreen(this);
            }, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.site.confirm"), new net.minecraft.network.chat.TextComponent("docs.google.com")));
        }));
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        renderBackground(graphics.pose());
        super.render(graphics.pose(), mouseX, mouseY, partialTick);
        int w = Math.min(300, width - 40);
        int left = (width - w) / 2;
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        graphics.drawString(font, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.subject"), left, TOP + 24, 0xAAAAAA);
        graphics.drawString(font, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.body"), left, TOP + 58, 0xAAAAAA);
        int y = TOP + 140;
        for (FormattedCharSequence line : font.split(message, Math.min(width - 20, 420))) {
            if (y > height - 50) {
                break;
            }
            graphics.drawCenteredString(font, line, width / 2, y, 0xFFFFFF);
            y += 10;
        }
        graphics.drawCenteredString(font, font.plainSubstrByWidth(
                new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feedback.note", Feedback.environment(mod())).getString(), width - 20),
                width / 2, height - 38, 0x777777);
    }

    @Override
    public void onClose() {
        keep();
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
