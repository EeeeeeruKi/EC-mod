//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import com.eeeeeeruki.minecrafttweak.client.FilePicker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** 読み上げの辞書の画面（/voicevox dict）。登録・編集・削除と、ずんだもんβ・KuronekoServer の辞書の読み込み。 */
public class VoiceDictScreen extends Screen {
    private static final int ROW = 22;
    private final Screen parent;
    private EditBox wordBox;
    private EditBox readingBox;
    private int scroll;
    private String keepWord = "";
    private String keepReading = "";
    private Component status;
    private boolean statusError;
    /** 標準はサーバーの辞書（サーバーにこのmodの読み上げがあるとき）。もう1つは自分だけの辞書。 */
    private boolean serverTab = VoiceRelay.active();
    private int lastHash;

    public VoiceDictScreen(Screen parent) {
        super(Component.translatable("minecrafttweak.voice.dict.title"));
        this.parent = parent;
    }

    private List<Map.Entry<String, String>> entries() {
        return serverTab ? VoiceDictionary.serverEntries() : VoiceDictionary.entries();
    }

    /** サーバーの辞書を見ている間、変える・消す・足す・読み込むはサーバーの OP（レベル3以上）だけ。 */
    private boolean editable() {
        return !serverTab || VoiceRelay.canEditDict();
    }

    @Override
    public void tick() {
        super.tick();
        if (serverTab) {
            int hash = VoiceDictionary.serverEntries().hashCode() * 31 + (VoiceRelay.canEditDict() ? 1 : 0);
            if (hash != lastHash) {
                lastHash = hash;
                rebuildWidgets();
            }
        }
    }

    private int listTop() {
        return 64;
    }

    private int listBottom() {
        return height - 36;
    }

    private int visibleRows() {
        return Math.max(1, (listBottom() - listTop()) / ROW);
    }

    @Override
    protected void init() {
        int w = Math.min(420, width - 20);
        int left = (width - w) / 2;
        int boxW = (w - 74) / 2;
        wordBox = addRenderableWidget(new EditBox(font, left, 30, boxW, 20, Component.translatable("minecrafttweak.voice.dict.word")));
        wordBox.setMaxLength(200);
        wordBox.setHint(Component.translatable("minecrafttweak.voice.dict.word").withStyle(ChatFormatting.DARK_GRAY));
        wordBox.setValue(keepWord);
        wordBox.setResponder(s -> keepWord = s);
        readingBox = addRenderableWidget(new EditBox(font, left + boxW + 4, 30, boxW, 20, Component.translatable("minecrafttweak.voice.dict.reading")));
        readingBox.setMaxLength(200);
        readingBox.setHint(Component.translatable("minecrafttweak.voice.dict.reading").withStyle(ChatFormatting.DARK_GRAY));
        readingBox.setValue(keepReading);
        readingBox.setResponder(s -> keepReading = s);
        if (VoiceRelay.active()) {
            Button server = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.voice.dict.tab_server"), b -> {
                serverTab = true;
                scroll = 0;
                rebuildWidgets();
            }).bounds(left, 4, 90, 18).build());
            server.active = !serverTab;
            Button user = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.voice.dict.tab_user"), b -> {
                serverTab = false;
                scroll = 0;
                rebuildWidgets();
            }).bounds(left + 94, 4, 90, 18).build());
            user.active = serverTab;
        }
        Button add = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.voice.dict.add"), b -> add())
                .bounds(left + w - 66, 30, 66, 20).build());
        add.setTooltip(Tooltip.create(Component.translatable("minecrafttweak.voice.dict.add.desc")));
        add.active = editable();
        wordBox.setEditable(editable());
        readingBox.setEditable(editable());

        List<Map.Entry<String, String>> entries = entries();
        int rows = visibleRows();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, entries.size() - rows)));
        for (int i = 0; i < rows && scroll + i < entries.size(); i++) {
            Map.Entry<String, String> e = entries.get(scroll + i);
            int y = listTop() + i * ROW;
            Button editButton = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.voice.dict.edit"), b -> {
                keepWord = e.getKey();
                keepReading = e.getValue();
                rebuildWidgets();
                setFocused(readingBox);
            }).bounds(left + w - 92, y, 44, 20).build());
            editButton.active = editable();
            Button deleteButton = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.voice.dict.delete"), b -> {
                if (serverTab) {
                    VoiceRelay.sendDictEdit(1, e.getKey());
                } else {
                    VoiceDictionary.remove(e.getKey());
                }
                setStatus(Component.translatable("minecrafttweak.voice.dict.deleted", e.getKey()), false);
                rebuildWidgets();
            }).bounds(left + w - 44, y, 44, 20).build());
            deleteButton.active = editable();
        }

        int bottom = height - 28;
        Button importButton = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.voice.dict.import"), b -> importFile())
                .bounds(width / 2 - 154, bottom, 150, 20).build());
        importButton.setTooltip(Tooltip.create(Component.translatable("minecrafttweak.voice.dict.import.desc")));
        importButton.active = editable();
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 + 4, bottom, 150, 20).build());
    }

    private void add() {
        if (serverTab) {
            if (!VoiceRelay.canEditDict() || keepWord.isBlank()) {
                setStatus(Component.translatable(keepWord.isBlank() ? "minecrafttweak.voice.dict.empty" : "minecrafttweak.voice.dict.server_readonly"), true);
                return;
            }
            VoiceRelay.sendDictEdit(0, keepWord.replace("\n", " ").trim() + "=" + keepReading.replace("\n", " ").trim());
            setStatus(Component.translatable("minecrafttweak.voice.dict.added", keepWord.trim(), keepReading.trim()), false);
            keepWord = "";
            keepReading = "";
            rebuildWidgets();
            setFocused(wordBox);
            return;
        }
        String error = VoiceDictionary.put(keepWord, keepReading);
        if (error != null) {
            setStatus(Component.translatable(error), true);
            return;
        }
        setStatus(Component.translatable("minecrafttweak.voice.dict.added", keepWord.trim(), keepReading.trim()), false);
        keepWord = "";
        keepReading = "";
        rebuildWidgets();
        setFocused(wordBox);
    }

    private void importFile() {
        FilePicker.openIn(new String[]{"*.json"}, System.getProperty("user.home") + java.io.File.separator, picked -> {
            if (serverTab) {
                VoiceDictionary.ParseResult pr = VoiceDictionary.parseJson(Path.of(picked));
                if (pr.error() != null) {
                    setStatus(Component.translatable(pr.error()), true);
                } else {
                    VoiceRelay.sendDictBulk(pr.entries());
                    setStatus(Component.translatable("minecrafttweak.voice.dict.imported", pr.entries().size(), Component.translatable(pr.format())), false);
                }
                rebuildWidgets();
                return;
            }
            VoiceDictionary.ImportResult r = VoiceDictionary.importJson(Path.of(picked));
            if (r.error() != null) {
                setStatus(Component.translatable(r.error()), true);
            } else {
                setStatus(Component.translatable("minecrafttweak.voice.dict.imported", r.count(), Component.translatable(r.format())), false);
            }
            rebuildWidgets();
        });
    }

    private void setStatus(Component text, boolean error) {
        status = text;
        statusError = error;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int max = Math.max(0, entries().size() - visibleRows());
        int next = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
        if (next != scroll) {
            scroll = next;
            rebuildWidgets();
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == 257 || keyCode == 335) && (wordBox.isFocused() || readingBox.isFocused())) {
            add();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        int w = Math.min(420, width - 20);
        int left = (width - w) / 2;
        List<Map.Entry<String, String>> entries = entries();
        if (entries.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("minecrafttweak.voice.dict.none"), width / 2, listTop() + 6, 0xA0A0A0);
        }
        int rows = visibleRows();
        int textW = w - 100;
        for (int i = 0; i < rows && scroll + i < entries.size(); i++) {
            Map.Entry<String, String> e = entries.get(scroll + i);
            int y = listTop() + i * ROW + 6;
            String line = e.getKey() + "  →  " + e.getValue();
            g.drawString(font, font.plainSubstrByWidth(line, textW), left + 2, y, 0xFFFFFF);
        }
        String count = Component.translatable("minecrafttweak.voice.dict.count", entries.size(),
                entries.isEmpty() ? 0 : scroll + 1, Math.min(entries.size(), scroll + rows)).getString();
        g.drawString(font, count, left, 54, 0x808080);
        if (status != null) {
            g.drawCenteredString(font, status, width / 2, height - 40, statusError ? 0xFF6060 : 0x80FF80);
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
