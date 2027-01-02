//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.client.feature.HeldKeys;
import com.eeeeeeruki.minecrafttweak.client.feature.LongChat;
import com.eeeeeeruki.minecrafttweak.client.feature.QuickChat;
import com.eeeeeeruki.minecrafttweak.client.feature.QuickChatList;
import com.eeeeeeruki.minecrafttweak.feature.client.QuickChatFeature;
//#if MC>=260300
import com.mojang.blaze3d.platform.InputConstants;
//#endif
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * クイックチャットの円形ホイール。キーを押している間だけ出て、文にカーソルを合わせて離すと送る。
 * 下の「設定」にカーソルを重ねたままにすると、ゲージがたまって編集画面が開く。
 */
public class QuickChatWheelScreen extends Screen {
    private static final int SLOTS = 8;
    private static final int BUTTON_W = 130;
    private static final int BUTTON_H = 20;

    private final List<String> entries;
    private int page;
    private int hovered = -1;
    private boolean onSettings;
    private Button settings;
    private long settingsSince;
    private int mouseAtX;
    private int mouseAtY;
    private int radius;
    private int inner;
    private int cx;
    private int cy;
    /** 輪を塗る横線（y, x1, x2, 区切りの番号）。画面の大きさとページが変わったら作り直す。 */
    private List<int[]> spans;

    public QuickChatWheelScreen() {
        super(Component.translatable("minecrafttweak.quick_chat.title"));
        List<String> loaded = QuickChatList.load();
        entries = loaded == null ? new ArrayList<>() : loaded;
    }

    @Override
    protected void init() {
        radius = Math.max(50, Math.min(110, Math.min(height / 2 - 26, width / 2 - 10)));
        inner = radius * 2 / 5;
        cx = width / 2;
        cy = height / 2 - 14;
        spans = null;
        // 見た目はマイクラのボタン。描くのは render で自分でする（押すとすぐ開く）
        settings = addWidget(Button.builder(Component.translatable("minecrafttweak.quick_chat.settings"), b -> openSettings())
                .bounds(cx - BUTTON_W / 2, buttonTop(), BUTTON_W, BUTTON_H).build());
    }

    private int count() {
        return Math.max(0, Math.min(SLOTS, entries.size() - page * SLOTS));
    }

    private int pages() {
        return Math.max(1, (entries.size() + SLOTS - 1) / SLOTS);
    }

    private static int sectorAt(double x, double y, int n) {
        double step = Math.PI * 2 / n;
        double angle = (Math.atan2(x, -y) + Math.PI * 2 + step / 2) % (Math.PI * 2);
        return Math.min(n - 1, (int) (angle / step));
    }

    private void build() {
        spans = new ArrayList<>();
        int n = Math.max(1, count());
        double step = Math.PI * 2 / n;
        for (int y = -radius; y <= radius; y++) {
            int start = 0;
            int current = -1;
            for (int x = -radius; x <= radius + 1; x++) {
                int sector = -1;
                double r = Math.sqrt((double) x * x + (double) y * y);
                if (x <= radius && r <= radius && r >= inner) {
                    sector = sectorAt(x, y, n);
                    // 区切りの線のすき間
                    double angle = (Math.atan2(x, -y) + Math.PI * 2 + step / 2) % step;
                    if (n > 1 && Math.min(angle, step - angle) * r < 1.0) {
                        sector = -1;
                    }
                }
                if (sector != current) {
                    if (current >= 0) {
                        spans.add(new int[] {y, start, x, current});
                    }
                    current = sector;
                    start = x;
                }
            }
        }
    }

    private int buttonTop() {
        return Math.min(height - BUTTON_H - 2, cy + radius + 6);
    }

    private void update(int mouseX, int mouseY) {
        mouseAtX = mouseX;
        mouseAtY = mouseY;
        boolean over = mouseX >= cx - BUTTON_W / 2 && mouseX < cx + BUTTON_W / 2
                && mouseY >= buttonTop() && mouseY < buttonTop() + BUTTON_H;
        if (over && !onSettings) {
            settingsSince = System.nanoTime();
        }
        onSettings = over;
        double dx = mouseX - cx;
        double dy = mouseY - cy;
        hovered = over || count() == 0 || Math.sqrt(dx * dx + dy * dy) < inner ? -1 : sectorAt(dx, dy, count());
    }

    private float progress() {
        if (!onSettings) {
            return 0;
        }
        double seconds = QuickChatFeature.INSTANCE.settingsDelay.get();
        return (float) Math.min(1.0, (System.nanoTime() - settingsSince) / (seconds * 1.0e9));
    }

    private void openSettings() {
        if (minecraft != null) {
            minecraft.setScreen(new QuickChatScreen(null));
        }
    }

    private void send(int slot) {
        String text = QuickChatList.message(entries.get(page * SLOTS + slot));
        onClose();
        LongChat.sendLines(QuickChatList.lines(text));
    }

    @Override
    public void tick() {
        super.tick();
        if (progress() >= 1) {
            openSettings();
        } else if (!HeldKeys.held(QuickChat.KEY)) {
            if (hovered >= 0 && hovered < count()) {
                send(hovered);
            } else {
                onClose();
            }
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
//#if MC>=260300
        int digit = keyCode - InputConstants.KEY_1 + 1;
//#else
        int digit = keyCode - 48;
//#endif
        if (digit >= 1 && digit <= count()) {
            send(digit - 1);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void turn(double scroll) {
        if (pages() > 1 && scroll != 0) {
            page = (page + (scroll < 0 ? 1 : pages() - 1)) % pages();
            hovered = -1;
            spans = null;
        }
    }

//#if MC>=12002
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        turn(scrollY);
        return true;
    }
//#else
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scroll) {
        turn(scroll);
        return true;
    }
//#endif

    private String fit(String text, int max) {
        return font.width(text) <= max ? text : font.plainSubstrByWidth(text, max - font.width("...")) + "...";
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // 背景はぼかさず、少しだけ暗くする（super.render は呼ばない）
        graphics.fill(0, 0, width, height, 0x40000000);
        update(mouseX, mouseY);
        if (spans == null) {
            build();
        }
        int n = count();
        for (int[] s : spans) {
            int color = n > 0 && s[3] == hovered ? 0xE03A7BD5 : 0xB0202020;
            graphics.fill(cx + s[1], cy + s[0], cx + s[2], cy + s[0] + 1, color);
        }
        int middle = (radius + inner) / 2;
        int labelWidth = n <= 2 ? radius : radius * 3 / 4;
        for (int i = 0; i < n; i++) {
            double angle = Math.PI * 2 * i / n;
            int x = cx + (int) Math.round(Math.sin(angle) * middle);
            int y = cy - (int) Math.round(Math.cos(angle) * middle);
            List<String> parts = QuickChatList.lines(QuickChatList.label(entries.get(page * SLOTS + i)));
            int rows = Math.min(3, parts.size());
            for (int r = 0; r < rows; r++) {
                String part = r == 0 ? (i + 1) + ". " + parts.get(r) : parts.get(r);
                graphics.drawCenteredString(font, fit(part, labelWidth), x, y - rows * 5 + r * 10 + 1, 0xFFFFFF);
            }
        }
        Component center = entries.isEmpty() ? Component.translatable("minecrafttweak.quick_chat.none")
                : hovered >= 0 && hovered < n ? Component.literal(String.join("\n", QuickChatList.lines(QuickChatList.message(entries.get(page * SLOTS + hovered)))))
                : Component.translatable("minecrafttweak.quick_chat.cancel");
        List<FormattedCharSequence> lines = font.split(center, inner * 2 - 8);
        int shown = Math.min(4, lines.size());
        for (int i = 0; i < shown; i++) {
            FormattedCharSequence line = lines.get(i);
            graphics.drawString(font, line, cx - font.width(line) / 2, cy - shown * 5 + i * 10 + 1, 0xFFFFFF);
        }
        if (pages() > 1) {
            graphics.drawString(font, (page + 1) + " / " + pages(), cx + radius + 4, cy - 4, 0xAAAAAA);
        }
//#if MC>=260400
        // 26.4 からは、マウスの位置は graphics が持っている
        settings.extractRenderState(graphics);
//#elif MC>=260100
        settings.extractRenderState(graphics, mouseX, mouseY, partialTick);
//#elif MC>=12000
        settings.render(graphics, mouseX, mouseY, partialTick);
//#else
        settings.render(graphics.pose(), mouseX, mouseY, partialTick);
//#endif
        if (onSettings) {
            gauge(graphics, Math.min(width - 9, mouseAtX + 12), Math.max(9, mouseAtY - 12), progress());
        }
    }

    /** 小さな円のゲージ。上から時計回りにたまる。 */
    private void gauge(GuiGraphics graphics, int x, int y, float done) {
        for (int dy = -8; dy <= 8; dy++) {
            for (int dx = -8; dx <= 8; dx++) {
                double r = Math.sqrt(dx * dx + dy * dy);
                if (r > 7.5 || r < 4.5) {
                    continue;
                }
                double angle = (Math.atan2(dx, -dy) + Math.PI * 2) % (Math.PI * 2);
                graphics.fill(x + dx, y + dy, x + dx + 1, y + dy + 1, angle <= done * Math.PI * 2 ? 0xFFFFFFFF : 0x80404040);
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
