package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.client.feature.QuickChatList;
import net.minecraft.ChatFormatting;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * クイックチャットの編集画面。文を足す・直す・消す・上へ動かす。
 * 送るのは QuickChatWheelScreen（ホイール）。
 */
public class QuickChatScreen extends Screen {
    private static final int ROW = 22;

    private List<String> entries = new ArrayList<>();
    private final boolean readable;
    private final Screen parent;
    private int page;
    private int pageCount = 1;
    /** 直している文の番号。新しく足すときは -1。 */
    private int target = -1;
    private String draft = "";
    private String draftName = "";
    private EditBox box;
    private EditBox nameBox;
    private Component message = net.minecraft.network.chat.TextComponent.EMPTY.copy();

    public QuickChatScreen(Screen parent) {
        super(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.quick_chat.title"));
        this.parent = parent;
        List<String> loaded = QuickChatList.load();
        readable = loaded != null; // 読めなかったファイルは、上書きしないように編集させない
        if (readable) {
            entries = loaded;
        } else {
            message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.quick_chat.read_error").withStyle(ChatFormatting.RED);
        }
    }

    private static final int TOP = 66;

    private int perPage() {
        return Math.max(1, (height - 46 - TOP) / ROW);
    }

    @Override
    protected void init() {
        int w = Math.min(360, width - 20);
        int left = (width - w) / 2;
        box = null;
        nameBox = null;
        if (readable) {
            int nameW = Math.min(100, w / 4);
            nameBox = new EditBox(font, left, 34, nameW, 20, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.quick_chat.name"));
            nameBox.setMaxLength(QuickChatList.MAX_LABEL);
            nameBox.setValue(draftName);
            
            addRenderableWidget(nameBox);
            box = new EditBox(font, left + nameW + 4, 34, w - nameW - 68, 20, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.quick_chat.input"));
            box.setMaxLength(QuickChatList.MAX_LENGTH);
            box.setValue(draft);
            
            addRenderableWidget(box);
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent(target < 0 ? "minecrafttweak.quick_chat.add" : "minecrafttweak.quick_chat.replace"), b -> submit())
                    .bounds(left + w - 60, 34, 60, 20).build());
        }
        int rows = perPage();
        pageCount = Math.max(1, (entries.size() + rows - 1) / rows);
        page = Math.max(0, Math.min(page, pageCount - 1));
        for (int i = 0; i < rows && page * rows + i < entries.size(); i++) {
            int index = page * rows + i;
            int y = TOP + i * ROW;
            String text = entries.get(index);
            Button up = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TextComponent("\u2191"), b -> moveUp(index)).bounds(left + w - 112, y, 20, 20).build();
            up.active = index > 0;
            addRenderableWidget(up);
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.quick_chat.edit"), b -> {
                target = index;
                draft = QuickChatList.message(text);
                String name = QuickChatList.label(text);
                draftName = text.indexOf('\t') < 0 ? "" : name;
                refresh();
            }).bounds(left + w - 90, y, 44, 20).build());
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.quick_chat.delete"), b -> delete(index))
                    .bounds(left + w - 44, y, 44, 20).build());
        }
        int bottom = height - 26;
        if (pageCount > 1) {
            Button prev = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TextComponent("<"), b -> turn(-1)).bounds(width / 2 - 76, bottom, 20, 20).build();
            prev.active = page > 0;
            addRenderableWidget(prev);
            Button next = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TextComponent(">"), b -> turn(1)).bounds(width / 2 + 56, bottom, 20, 20).build();
            next.active = page < pageCount - 1;
            addRenderableWidget(next);
        }
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("gui.done"), b -> onClose()).bounds(width / 2 - 51, bottom, 102, 20).build());
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    private void refresh() {
        this.init(this.minecraft, this.width, this.height);
    }

    private static String row(String entry) {
        return entry.indexOf('\t') < 0 ? entry : "[" + QuickChatList.label(entry) + "] " + QuickChatList.message(entry);
    }

    private String fit(String text, int max) {
        return font.width(text) <= max ? text : font.plainSubstrByWidth(text, max - font.width("...")) + "...";
    }

    private void turn(int by) {
        keepDraft();
        page += by;
        refresh();
    }

    private void keepDraft() {
        if (box != null) {
            draft = box.getValue();
        }
        if (nameBox != null) {
            draftName = nameBox.getValue();
        }
    }

    private void submit() {
        keepDraft();
        String text = QuickChatList.clean(draft);
        String problem = QuickChatList.problem(text);
        if (problem == null && target < 0 && entries.size() >= QuickChatList.MAX_ENTRIES) {
            problem = "minecrafttweak.quick_chat.full";
        }
        if (problem != null) {
            message = new net.minecraft.network.chat.TranslatableComponent(problem).withStyle(ChatFormatting.RED);
            return;
        }
        if (target >= 0 && target < entries.size()) {
            entries.set(target, QuickChatList.entry(draftName, text));
        } else {
            entries.add(QuickChatList.entry(draftName, text));
            page = Integer.MAX_VALUE; // 足した文が見えるように、最後のページへ
        }
        target = -1;
        draft = "";
        draftName = "";
        store();
    }

    private void delete(int index) {
        keepDraft();
        entries.remove(index);
        if (target == index) {
            target = -1;
            draft = "";
            draftName = "";
        } else if (target > index) {
            target--;
        }
        store();
    }

    private void moveUp(int index) {
        keepDraft();
        entries.add(index - 1, entries.remove(index));
        if (target == index) {
            target--;
        } else if (target == index - 1) {
            target++;
        }
        store();
    }

    private void store() {
        message = QuickChatList.save(entries) ? net.minecraft.network.chat.TextComponent.EMPTY.copy()
                : new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.quick_chat.save_error").withStyle(ChatFormatting.RED);
        refresh();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean enter = keyCode == 257 || keyCode == 335;
        if (enter && (box != null && box.isFocused() || nameBox != null && nameBox.isFocused())) {
            submit();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        renderBackground(graphics.pose());
        super.render(graphics.pose(), mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 14, 0xFFFFFF);
        int w = Math.min(360, width - 20);
        int left = (width - w) / 2;
        int rows = perPage();
        for (int i = 0; i < rows && page * rows + i < entries.size(); i++) {
            graphics.drawString(font, fit(row(entries.get(page * rows + i)), w - 118), left + 2, TOP + i * ROW + 6, 0xFFFFFF);
        }
        Component line = !message.getString().isEmpty() ? message : entries.isEmpty() && readable
                ? new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.quick_chat.none")
                : new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.quick_chat.edit_help");
        graphics.drawCenteredString(font, line, width / 2, height - 38, 0xAAAAAA);
    }

    /** シングルでも時間を止めない（送ったチャットがすぐ流れるように）。 */
    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
