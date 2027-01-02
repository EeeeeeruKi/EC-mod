package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.client.feature.LongChat;
import com.eeeeeeruki.minecrafttweak.client.feature.QuickChatList;
import com.eeeeeeruki.minecrafttweak.compat.Buttons;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.legacy.LButton;
import com.eeeeeeruki.minecrafttweak.legacy.LScreen;
import com.eeeeeeruki.minecrafttweak.legacy.LTextBox;
import net.minecraft.util.text.TextFormatting;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.List;

/**
 * クイックチャットの画面。登録した文をクリックするか、数字キー（1〜9）で選ぶと、すぐチャットに送って閉じる。
 * 「編集」で、足す・直す・消す・上へ動かす。
 */
public class QuickChatScreen extends LScreen {
    private static final int ROW = 22;
    private static final int KEYS = 9;

    private List<String> entries = new ArrayList<>();
    private final boolean readable;
    private boolean editing;
    private int page;
    private int pageCount = 1;
    /** 直している文の番号。新しく足すときは -1。 */
    private int target = -1;
    private String draft = "";
    private LTextBox box;
    private boolean focusBox;
    private Component message = Component.empty();

    public QuickChatScreen() {
        super(Component.translatable("minecrafttweak.quick_chat.title"));
        List<String> loaded = QuickChatList.load();
        readable = loaded != null; // 読めなかったファイルは、上書きしないように編集させない
        if (readable) {
            entries = loaded;
        } else {
            message = Component.translatable("minecrafttweak.quick_chat.read_error").withStyle(TextFormatting.RED);
        }
    }

    private int listTop() {
        return editing ? 66 : 34;
    }

    private int perPage() {
        int rows = Math.max(1, (height - 46 - listTop()) / ROW);
        return editing ? rows : Math.min(KEYS, rows);
    }

    @Override
    protected void init() {
        int w = Math.min(360, width - 20);
        int left = (width - w) / 2;
        box = null;
        if (editing) {
            box = new LTextBox(fontRenderer, left, 34, w - 64, 20);
            box.setMaxLength(QuickChatList.MAX_LENGTH);
            box.setValue(draft);
            addButton(box);
            focusBox = true;
            addButton(Buttons.builder(Component.translatable(target < 0 ? "minecrafttweak.quick_chat.add" : "minecrafttweak.quick_chat.replace"), b -> submit())
                    .bounds(left + w - 60, 34, 60, 20).build());
        }
        int rows = perPage();
        pageCount = Math.max(1, (entries.size() + rows - 1) / rows);
        page = Math.max(0, Math.min(page, pageCount - 1));
        for (int i = 0; i < rows && page * rows + i < entries.size(); i++) {
            int index = page * rows + i;
            int y = listTop() + i * ROW;
            String text = entries.get(index);
            if (editing) {
                LButton up = Buttons.builder(Component.literal("\u2191"), b -> moveUp(index)).bounds(left + w - 112, y, 20, 20).build();
                up.enabled = index > 0;
                addButton(up);
                addButton(Buttons.builder(Component.translatable("minecrafttweak.quick_chat.edit"), b -> {
                    target = index;
                    draft = QuickChatList.message(text);
                    refresh();
                }).bounds(left + w - 90, y, 44, 20).build());
                addButton(Buttons.builder(Component.translatable("minecrafttweak.quick_chat.delete"), b -> delete(index))
                        .bounds(left + w - 44, y, 44, 20).build());
            } else {
                addButton(Buttons.builder(Component.literal(fit((i + 1) + ".  " + shown(text), w - 12)), b -> send(text))
                        .bounds(left, y, w, 20).build());
            }
        }
        int bottom = height - 26;
        if (pageCount > 1) {
            LButton prev = Buttons.builder(Component.literal("<"), b -> turn(-1)).bounds(width / 2 - 128, bottom, 20, 20).build();
            prev.enabled = page > 0;
            addButton(prev);
            LButton next = Buttons.builder(Component.literal(">"), b -> turn(1)).bounds(width / 2 + 108, bottom, 20, 20).build();
            next.enabled = page < pageCount - 1;
            addButton(next);
        }
        if (readable) {
            addButton(Buttons.builder(Component.translatable(editing ? "minecrafttweak.quick_chat.back" : "minecrafttweak.quick_chat.edit_list"), b -> {
                editing = !editing;
                page = 0;
                target = -1;
                draft = "";
                message = Component.empty();
                refresh();
            }).bounds(width / 2 - 104, bottom, 102, 20).build());
        }
        addButton(Buttons.builder(Component.translatable("gui.done"), b -> onClose()).bounds(width / 2 + 2, bottom, 102, 20).build());
    }

    private void refresh() {
        rebuild();
    }

    private String fit(String text, int max) {
        return fontRenderer.getStringWidth(text) <= max ? text : fontRenderer.trimStringToWidth(text, max - fontRenderer.getStringWidth("...")) + "...";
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
    }

    /** 一覧に出す名前（表示名の改行は空白にする）。 */
    private static String shown(String entry) {
        return String.join(" ", QuickChatList.lines(QuickChatList.label(entry)));
    }

    /** 編集の一覧の1行。表示名があれば前に出す。 */
    private static String row(String entry) {
        return entry.indexOf('\t') < 0 ? entry : "[" + QuickChatList.label(entry) + "] " + QuickChatList.message(entry);
    }

    private void send(String entry) {
        onClose();
        LongChat.sendLines(QuickChatList.lines(QuickChatList.message(entry)));
    }

    private void submit() {
        keepDraft();
        String text = QuickChatList.clean(draft);
        String problem = QuickChatList.problem(text);
        if (problem == null && target < 0 && entries.size() >= QuickChatList.MAX_ENTRIES) {
            problem = "minecrafttweak.quick_chat.full";
        }
        if (problem != null) {
            message = Component.translatable(problem).withStyle(TextFormatting.RED);
            return;
        }
        if (target >= 0 && target < entries.size()) {
            String old = entries.get(target);
            entries.set(target, QuickChatList.entry(old.indexOf('\t') < 0 ? "" : QuickChatList.label(old), text));
        } else {
            entries.add(text);
            page = Integer.MAX_VALUE; // 足した文が見えるように、最後のページへ
        }
        target = -1;
        draft = "";
        store();
    }

    private void delete(int index) {
        keepDraft();
        entries.remove(index);
        if (target == index) {
            target = -1;
            draft = "";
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
        message = QuickChatList.save(entries) ? Component.empty()
                : Component.translatable("minecrafttweak.quick_chat.save_error").withStyle(TextFormatting.RED);
        refresh();
    }

    /** 数字キー（1〜9）で、見えているページの文を送る。 */
    private boolean number(int digit) {
        int index = page * perPage() + digit - 1;
        if (editing || digit < 1 || digit > perPage() || index >= entries.size()) {
            return false;
        }
        send(entries.get(index));
        return true;
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (focusBox && box != null) {
            focusBox = false;
            box.setFocused(true);
            box.setCursorPositionEnd();
        }
    }

    @Override
    protected boolean keyPressed(char typedChar, int keyCode) {
        if (box != null && box.isFocused() && (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER)) {
            submit();
            return true;
        }
        return number(typedChar - '0');
    }

    @Override
    protected void render(int mouseX, int mouseY, float partialTicks) {
        drawCentered(title, width / 2, 14, 0xFFFFFF);
        if (editing) {
            int w = Math.min(360, width - 20);
            int left = (width - w) / 2;
            int rows = perPage();
            for (int i = 0; i < rows && page * rows + i < entries.size(); i++) {
                drawLeft(Component.literal(fit(row(entries.get(page * rows + i)), w - 118)), left + 2, listTop() + i * ROW + 6, 0xFFFFFF);
            }
        }
        Component line = !message.getString().isEmpty() ? message : entries.isEmpty() && readable
                ? Component.translatable("minecrafttweak.quick_chat.none")
                : Component.translatable(editing ? "minecrafttweak.quick_chat.edit_help" : "minecrafttweak.quick_chat.help");
        drawCentered(line, width / 2, height - 38, 0xAAAAAA);
    }

    /** シングルでも時間を止めない（送ったチャットがすぐ流れるように）。 */
    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
