package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.client.feature.ChatFiles;
import com.eeeeeeruki.minecrafttweak.client.feature.ChatImages;
import net.minecraft.ChatFormatting;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.File;
import java.nio.file.Path;

/** チャットの「＋」から開く、画像を添付する画面。閉じるとチャットに戻る（書きかけの文字はそのまま）。 */
public class ChatAttachScreen extends Screen {
    private final String chatText;
    private EditBox link;
    private Component message = net.minecraft.network.chat.TextComponent.EMPTY.copy();
    private int messageColor = 0xFF7070;

    public ChatAttachScreen(String chatText) {
        super(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.attach.title"));
        this.chatText = chatText == null ? "" : chatText;
    }

    @Override
    protected void init() {
        int x = width / 2 - 100;
        int y = height / 2 - 62;

        Button file = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.attach.file"), b -> pickFile())
                .bounds(x, y, ChatFiles.enabled() ? 98 : 200, 20).build();
        if (!ChatImages.serverSupportsFiles()) {
            file.active = false;
            com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(file, Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.attach.file_unavailable")));
        }
        file.active &= ChatImages.enabled();
        addRenderableWidget(file);
        if (ChatFiles.enabled()) {
            // ファイルの添付（zip など）
            Button any = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.attach"), b -> pickAny())
                    .bounds(x + 102, y, 98, 20).build();
            if (!ChatImages.serverSupportsFiles()) {
                any.active = false;
                com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(any, Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.error.unavailable")));
            }
            addRenderableWidget(any);
        }

        link = new EditBox(font, x, y + 34, 200, 20, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.attach.link_hint"));
        link.setMaxLength(256);
        
        addRenderableWidget(link);
        Button attachLink = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.attach.link"), b -> addLink())
                .bounds(x, y + 56, 200, 20).build());
        attachLink.active = ChatImages.enabled();

        Button remove = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.attach.remove"), b -> {
            ChatImages.clearPending();
            back(chatText);
        }).bounds(x, y + 88, 98, 20).build();
        remove.active = ChatImages.hasPending() || ChatFiles.pending() != null;
        addRenderableWidget(remove);
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.attach.back"), b -> back(chatText))
                .bounds(x + 102, y + 88, 98, 20).build());
    }

    private void pickFile() {
        File pictures = new File(System.getProperty("user.home"), "Pictures");
        String start = (pictures.isDirectory() ? pictures.getAbsolutePath() : System.getProperty("user.home")) + File.separator;
        FilePicker.openIn(ChatImages.FILE_PATTERNS, start, picked -> {
            Path path = Path.of(picked);
            String error = ChatImages.checkFile(path);
            if (error != null) {
                message = new net.minecraft.network.chat.TranslatableComponent(error, ChatImages.maxUploadBytes() / 1024);
                messageColor = 0xFF7070;
                return;
            }
            ChatImages.setPendingFile(path);
            if (minecraft != null && minecraft.screen == this) {
                back(chatText);
            }
        });
    }

    private void pickAny() {
        String home = System.getProperty("user.home") + File.separator;
        FilePicker.openIn(new String[0], home, picked -> {
            Path path = Path.of(picked);
            String error = ChatFiles.checkFile(path);
            if (error != null) {
                message = new net.minecraft.network.chat.TranslatableComponent(error, com.eeeeeeruki.minecrafttweak.server.ChatFileFormat.size(ChatFiles.maxBytes()));
                messageColor = 0xFF7070;
                return;
            }
            ChatFiles.setPending(path);
            if (minecraft != null && minecraft.screen == this) {
                back(chatText);
            }
        });
    }

    private void addLink() {
        String url = link.getValue().strip();
        if (!url.matches("(?i)https?://\\S+")) {
            message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.error.bad_link");
            messageColor = 0xFF7070;
            return;
        }
        if (!ChatImages.serverSupportsFiles()) {
            // サーバーにこのmodがないときは、前と同じようにリンクをチャットの文に入れる
            String text = chatText.isBlank() ? url : chatText.stripTrailing() + " " + url;
            if (text.length() > 256) {
                message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.error.too_long");
                messageColor = 0xFF7070;
                return;
            }
            back(text);
            return;
        }
        // 画像ファイルと同じように添付する（送るときに読み込んで、サーバーへ送る）
        ChatImages.setPendingUrl(url);
        back(chatText);
    }

    private void back(String text) {
        if (minecraft != null) {
            minecraft.setScreen(new ChatScreen(text));
        }
    }

    @Override
    public void onClose() {
        back(chatText);
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        renderBackground(graphics.pose());
        super.render(graphics.pose(), mouseX, mouseY, partialTick);
        int y = height / 2 - 62;
        graphics.drawCenteredString(font, title, width / 2, y - 24, 0xFFFFFF);
        graphics.drawString(font, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.attach.link_label"), width / 2 - 100, y + 24, 0xA0A0A0);
        graphics.drawCenteredString(font, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_images.attach.note"), width / 2, y + 114, 0x808080);
        if (!message.getString().isEmpty()) {
            graphics.drawCenteredString(font, message, width / 2, y + 128, messageColor);
        }
    }
}
