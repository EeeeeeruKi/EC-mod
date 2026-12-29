//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** VOICEVOX CORE と声を入れる・消す画面。入れる前に、必ず利用規約の画面を通る。 */
public class VoxCoreScreen extends Screen {
    private static final int ROW = 22;
    private final Screen parent;
    private final Set<String> chosen = new HashSet<>();
    private int scroll;
    private boolean wasRunning;

    public VoxCoreScreen(Screen parent) {
        super(Component.translatable("minecrafttweak.voice.core.title"));
        this.parent = parent;
        if (VoxCore.installedVoices().isEmpty()) {
            chosen.add("0.vvm"); // ずんだもん・四国めたん など
        }
    }

    private int listTop() {
        return 44;
    }

    private int listBottom() {
        return height - 62;
    }

    private int visibleRows() {
        return Math.max(1, (listBottom() - listTop()) / ROW);
    }

    private List<VoxCore.Voice> selected() {
        List<VoxCore.Voice> list = new ArrayList<>();
        for (VoxCore.Voice v : VoxCore.catalog()) {
            if (chosen.contains(v.file()) || Files.isRegularFile(VoxCore.voiceFile(v))) {
                list.add(v);
            }
        }
        return list;
    }

    private static String mb(double mb) {
        return mb >= 1000 ? String.format(Locale.ROOT, "%.1f GB", mb / 1024) : Math.round(mb) + " MB";
    }

    @Override
    protected void init() {
        int w = Math.min(420, width - 20);
        int left = (width - w) / 2;
        boolean busy = VoxCoreInstaller.running();
        List<VoxCore.Voice> voices = VoxCore.catalog();
        int rows = visibleRows();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, voices.size() - rows)));
        for (int i = 0; i < rows && scroll + i < voices.size(); i++) {
            VoxCore.Voice v = voices.get(scroll + i);
            boolean installed = Files.isRegularFile(VoxCore.voiceFile(v));
            boolean on = chosen.contains(v.file());
            Component text = installed ? Component.translatable("minecrafttweak.voice.core.delete")
                    : on ? Component.translatable("minecrafttweak.voice.core.chosen").withStyle(ChatFormatting.GREEN)
                    : Component.translatable("minecrafttweak.voice.core.choose");
            Button b = addRenderableWidget(Button.builder(text, x -> {
                if (installed) {
                    VoxCoreInstaller.delete(v);
                } else if (!chosen.remove(v.file())) {
                    chosen.add(v.file());
                }
                rebuildWidgets();
            }).bounds(left + w - 70, listTop() + i * ROW, 70, 20).build());
            StringBuilder all = new StringBuilder();
            v.speakers().forEach((name, styles) -> all.append(all.isEmpty() ? "" : "\n").append(name).append(": ")
                    .append(String.join("・", styles.keySet())));
            b.setTooltip(Tooltip.create(Component.literal(all.toString())));
            b.active = !busy;
        }

        int y = height - 28;
        int bw = (w - 8) / 3;
        if (busy) {
            Button cancel = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.voice.core.cancel"), b -> VoxCoreInstaller.cancel())
                    .bounds(left, y, bw, 20).build());
            cancel.active = !VoxCoreInstaller.deleting();
        } else {
            double mb = VoxCoreInstaller.downloadMb(selected());
            Button install = addRenderableWidget(Button.builder(mb > 0 ? Component.translatable("minecrafttweak.voice.core.install", mb(mb))
                    : Component.translatable("minecrafttweak.voice.core.installed_all"), b -> {
                if (minecraft != null) {
                    minecraft.setScreen(new Terms(this, selected()));
                }
            }).bounds(left, y, bw, 20).build());
            install.active = mb > 0 && !selected().isEmpty() && VoxCoreInstaller.supported();
        }
        Button remove = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.voice.core.delete_all"), b -> {
            if (minecraft != null) {
                minecraft.setScreen(new ConfirmScreen(yes -> {
                    if (yes) {
                        VoxCoreInstaller.deleteAll();
                    }
                    minecraft.setScreen(this);
                }, Component.translatable("minecrafttweak.voice.core.delete_all"),
                        Component.translatable("minecrafttweak.voice.core.delete_all.confirm")));
            }
        }).bounds(left + bw + 4, y, bw, 20).build());
        remove.active = !busy && Files.isDirectory(VoxCore.dir());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + (bw + 4) * 2, y, bw, 20).build());
        wasRunning = busy;
    }

    @Override
    public void tick() {
        super.tick();
        if (wasRunning != VoxCoreInstaller.running()) {
            if (wasRunning && !VoxCoreInstaller.failed()) {
                chosen.clear();
                if (VoxCore.installedVoices().isEmpty()) {
                    chosen.add("0.vvm");
                }
            }
            rebuildWidgets();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int next = Math.max(0, Math.min(Math.max(0, VoxCore.catalog().size() - visibleRows()), scroll - (int) Math.signum(scrollY)));
        if (next != scroll) {
            scroll = next;
            rebuildWidgets();
        }
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int w = Math.min(420, width - 20);
        int left = (width - w) / 2;
        g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable(VoxCoreInstaller.supported() ? "minecrafttweak.voice.core.help"
                : "minecrafttweak.voice.core.unsupported"), width / 2, 26, VoxCoreInstaller.supported() ? 0xD0D0D0 : 0xFF6060);
        List<VoxCore.Voice> voices = VoxCore.catalog();
        for (int i = 0; i < visibleRows() && scroll + i < voices.size(); i++) {
            VoxCore.Voice v = voices.get(scroll + i);
            int y = listTop() + i * ROW + 6;
            boolean installed = Files.isRegularFile(VoxCore.voiceFile(v));
            String size = mb(v.mb());
            int sizeW = font.width(size);
            g.drawString(font, size, left + w - 76 - sizeW, y, 0xC0C0C0);
            g.drawString(font, font.plainSubstrByWidth(v.names(), w - 84 - sizeW), left + 2, y, installed ? 0x80FF80 : 0xFFFFFF);
        }
        bar(g, left + w + 3, listTop(), visibleRows() * ROW - 2, scroll, visibleRows(), voices.size());
        int y = height - 56;
        if (VoxCoreInstaller.running()) {
            double p = VoxCoreInstaller.progress();
            Component text = VoxCoreInstaller.deleting() ? Component.translatable("minecrafttweak.voice.core.deleting")
                    : Component.translatable("minecrafttweak.voice.core.downloading", VoxCoreInstaller.step(),
                    p < 0 ? "…" : Math.round(p * 100) + "%");
            g.drawCenteredString(font, font.plainSubstrByWidth(text.getString(), w), width / 2, y, 0xFFFF80);
            if (!VoxCoreInstaller.deleting()) {
                g.fill(left, y + 12, left + w, y + 16, 0xFF404040);
                g.fill(left, y + 12, left + (int) (w * Math.max(0, p)), y + 16, 0xFF60C060);
            }
        } else {
            Component r = VoxCoreInstaller.result();
            if (r != null) {
                g.drawCenteredString(font, r, width / 2, y, VoxCoreInstaller.failed() ? 0xFF6060 : 0x80FF80);
            }
            g.drawCenteredString(font, Component.translatable("minecrafttweak.voice.core.credit"), width / 2, y + 12, 0xC0C0C0);
        }
    }

    /** 続きがあるときだけ、右にスクロールの目印を出す。 */
    private static void bar(GuiGraphics g, int x, int top, int track, int scroll, int visible, int size) {
        if (size <= visible) {
            return;
        }
        int bar = Math.max(10, track * visible / size);
        int at = top + (track - bar) * scroll / (size - visible);
        g.fill(x, top, x + 3, top + track, 0x60000000);
        g.fill(x, at, x + 3, at + bar, 0xFFC0C0C0);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    /** 利用規約の全文を見せて、同意した時だけ入れる。 */
    private static final class Terms extends Screen {
        private final Screen parent;
        private final List<VoxCore.Voice> voices;
        private volatile String text;
        private volatile boolean error;
        private List<FormattedCharSequence> lines = List.of();
        private int scroll;
        private Button agree;

        private Terms(Screen parent, List<VoxCore.Voice> voices) {
            super(Component.translatable("minecrafttweak.voice.core.terms"));
            this.parent = parent;
            this.voices = voices;
            CompletableFuture.runAsync(() -> {
                try {
                    text = VoxCoreInstaller.terms();
                } catch (Exception e) {
                    error = true;
                }
            });
        }

        private int visible() {
            return Math.max(1, (height - 56 - 40) / 10);
        }

        @Override
        protected void init() {
            int w = Math.min(420, width - 20);
            int left = (width - w) / 2;
            int bw = (w - 4) / 2;
            lines = text == null ? List.of() : font.split(Component.literal(text), w - 12);
            agree = addRenderableWidget(Button.builder(Component.translatable("minecrafttweak.voice.core.agree"), b -> {
                VoxCoreInstaller.install(voices);
                onClose();
            }).bounds(left, height - 28, bw, 20).build());
            agree.active = text != null;
            addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                    .bounds(left + bw + 4, height - 28, bw, 20).build());
        }

        @Override
        public void tick() {
            super.tick();
            if (text != null && !agree.active) {
                rebuildWidgets();
            }
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            move((int) Math.round(-scrollY * 5));
            return true;
        }

        private void move(int by) {
            scroll = Math.max(0, Math.min(Math.max(0, lines.size() - visible()), scroll + by));
        }

        /** 長いので、PageUp・PageDown と上下キーでも動かせる。 */
        @Override
        public boolean keyPressed(int key, int scan, int modifiers) {
            int by = key == 266 ? -visible() : key == 267 ? visible() : key == 265 ? -1 : key == 264 ? 1 : 0;
            if (by != 0) {
                move(by);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            super.render(g, mouseX, mouseY, partialTick);
            int w = Math.min(420, width - 20);
            int left = (width - w) / 2;
            g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
            g.drawCenteredString(font, Component.translatable("minecrafttweak.voice.core.terms.help",
                    mb(VoxCoreInstaller.downloadMb(voices))), width / 2, 24, 0xD0D0D0);
            g.fill(left, 38, left + w, height - 36, 0x80000000);
            if (text == null) {
                g.drawCenteredString(font, Component.translatable(error ? "minecrafttweak.voice.core.terms.failed"
                        : "minecrafttweak.voice.core.terms.loading"), width / 2, height / 2, error ? 0xFF6060 : 0xFFFFFF);
                return;
            }
            for (int i = 0; i < visible() && scroll + i < lines.size(); i++) {
                g.drawString(font, lines.get(scroll + i), left + 6, 42 + i * 10, 0xE0E0E0);
            }
            bar(g, left + w - 3, 38, height - 36 - 38, scroll, visible(), lines.size());
        }

        @Override
        public void onClose() {
            if (minecraft != null) {
                minecraft.setScreen(parent);
            }
        }
    }
}
