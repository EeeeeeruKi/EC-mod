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

import com.eeeeeeruki.minecrafttweak.client.feature.ChatFiles;
import com.eeeeeeruki.minecrafttweak.client.feature.ChatImages;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;

import java.io.File;
import java.nio.file.Path;

/** チャットの「＋」から開く、画像を添付する画面。閉じるとチャットに戻る（書きかけの文字はそのまま）。 */
public class ChatAttachScreen extends LScreen {
    private final String chatText;
    private LTextBox link;
    private Component message = Component.empty();
    private int messageColor = 0xFF7070;

    public ChatAttachScreen(String chatText) {
        super(Component.translatable("minecrafttweak.chat_images.attach.title"));
        this.chatText = chatText == null ? "" : chatText;
    }

    @Override
    protected void init() {
        int x = width / 2 - 100;
        int y = height / 2 - 62;

        LButton file = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.chat_images.attach.file"), b -> pickFile())
                .bounds(x, y, ChatFiles.enabled() ? 98 : 200, 20).build();
        if (!ChatImages.serverSupportsFiles()) {
            file.enabled = false;
            com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(file, Tooltip.create(Component.translatable("minecrafttweak.chat_images.attach.file_unavailable")));
        }
        file.enabled &= ChatImages.enabled();
        addButton(file);
        if (ChatFiles.enabled()) {
            // ファイルの添付（zip など）
            LButton any = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.chat_files.attach"), b -> pickAny())
                    .bounds(x + 102, y, 98, 20).build();
            if (!ChatImages.serverSupportsFiles()) {
                any.enabled = false;
                com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(any, Tooltip.create(Component.translatable("minecrafttweak.chat_files.error.unavailable")));
            }
            addButton(any);
        }

        link = new LTextBox(fontRenderer, x, y + 34, 200, 20);
        link.setMaxLength(256);
        
        addButton(link);
        LButton attachLink = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.chat_images.attach.link"), b -> addLink())
                .bounds(x, y + 56, 200, 20).build();
        attachLink.enabled = ChatImages.enabled();
        addButton(attachLink);

        LButton remove = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.chat_images.attach.remove"), b -> {
            ChatImages.clearPending();
            back(chatText);
        }).bounds(x, y + 88, 98, 20).build();
        remove.enabled = ChatImages.hasPending() || ChatFiles.pending() != null;
        addButton(remove);
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.chat_images.attach.back"), b -> back(chatText))
                .bounds(x + 102, y + 88, 98, 20).build());
    }

    private void pickFile() {
        File pictures = new File(System.getProperty("user.home"), "Pictures");
        String start = (pictures.isDirectory() ? pictures.getAbsolutePath() : System.getProperty("user.home")) + File.separator;
        FilePicker.openIn(ChatImages.FILE_PATTERNS, start, picked -> {
            Path path = java.nio.file.Paths.get(picked);
            String error = ChatImages.checkFile(path);
            if (error != null) {
                message = Component.translatable(error, ChatImages.maxUploadBytes() / 1024);
                messageColor = 0xFF7070;
                return;
            }
            ChatImages.setPendingFile(path);
            if (mc != null && mc.currentScreen == this) {
                back(chatText);
            }
        });
    }

    private void pickAny() {
        String home = System.getProperty("user.home") + File.separator;
        FilePicker.openIn(new String[0], home, picked -> {
            Path path = java.nio.file.Paths.get(picked);
            String error = ChatFiles.checkFile(path);
            if (error != null) {
                message = Component.translatable(error, com.eeeeeeruki.minecrafttweak.server.ChatFileFormat.size(ChatFiles.maxBytes()));
                messageColor = 0xFF7070;
                return;
            }
            ChatFiles.setPending(path);
            if (mc != null && mc.currentScreen == this) {
                back(chatText);
            }
        });
    }

    private void addLink() {
        String url = link.getValue().strip();
        if (!url.matches("(?i)https?://\\S+")) {
            message = Component.translatable("minecrafttweak.chat_images.error.bad_link");
            messageColor = 0xFF7070;
            return;
        }
        if (!ChatImages.serverSupportsFiles()) {
            // サーバーにこのmodがないときは、前と同じようにリンクをチャットの文に入れる
            String text = chatText.isBlank() ? url : chatText.stripTrailing() + " " + url;
            if (text.length() > 256) {
                message = Component.translatable("minecrafttweak.chat_images.error.too_long");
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
        if (mc != null) {
            mc.displayGuiScreen(new net.minecraft.client.gui.GuiChat(text));
        }
    }

    @Override
    public void onClose() {
        back(chatText);
    }

    @Override
    protected void render(int mouseX, int mouseY, float partialTick) {
        int y = height / 2 - 62;
        drawCentered(title, width / 2, y - 24, 0xFFFFFF);
        drawLeft(Component.translatable("minecrafttweak.chat_images.attach.link_label"), width / 2 - 100, y + 24, 0xA0A0A0);
        drawCentered(Component.translatable("minecrafttweak.chat_images.attach.note"), width / 2, y + 114, 0x808080);
        if (!message.getString().isEmpty()) {
            drawCentered(message, width / 2, y + 128, messageColor);
        }
    }
}
