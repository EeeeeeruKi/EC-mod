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

import com.eeeeeeruki.minecrafttweak.client.feature.ModSafety;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;

import java.util.ArrayList;
import java.util.List;

/** modの安全チェック（Modgrade）の結果の画面。問題のあるものから順に並べる。 */
public class ModSafetyScreen extends LScreen {
    private static final int ROW = 22;
    private static final int TOP = 50;

    private final GuiScreen parent;
    private int page;
    private int pageCount = 1;
    private final List<Row> rows = new ArrayList<>();

    private record Row(ModSafety.Entry entry, int y) {
    }

    public ModSafetyScreen(GuiScreen parent) {
        super(Component.translatable("minecrafttweak.mod_safety.title"));
        this.parent = parent;
    }

    private static TextFormatting color(ModSafety.Status s) {
        return switch (s) {
            case MALWARE -> TextFormatting.RED;
            case WARNING -> TextFormatting.GOLD;
            case PASSED -> TextFormatting.GREEN;
            case PARTLY, NOT_CHECKED -> TextFormatting.YELLOW;
            case UNKNOWN -> TextFormatting.GRAY;
        };
    }

    private static Component statusText(ModSafety.Status s) {
        return Component.translatable("minecrafttweak.mod_safety.status." + s.name().toLowerCase(java.util.Locale.ROOT))
                .withStyle(color(s));
    }

    @Override
    protected void init() {
        rows.clear();
        List<ModSafety.Entry> all = ModSafety.results();
        int perPage = Math.max(1, (height - TOP - 60) / ROW);
        pageCount = Math.max(1, (all.size() + perPage - 1) / perPage);
        page = Math.max(0, Math.min(page, pageCount - 1));
        int rowWidth = Math.min(420, width - 20);
        int left = (width - rowWidth) / 2;
        for (int i = page * perPage; i < Math.min(all.size(), (page + 1) * perPage); i++) {
            ModSafety.Entry e = all.get(i);
            int y = TOP + (i - page * perPage) * ROW;
            rows.add(new Row(e, y));
            if (!e.url().isEmpty()) {
                LButton b = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.mod_safety.page"), btn -> {
                            if (mc != null) {
                                pendingUrl = e.url();
                                mc.displayGuiScreen(new net.minecraft.client.gui.GuiConfirmOpenLink(this, e.url(), 0, true));
                            }
                        }).bounds(left + rowWidth - 56, y, 56, 20)
                        .tooltip(Tooltip.create(Component.literal(e.url())))
                        .build();
                addButton(b);
            }
        }
        if (pageCount > 1) {
            LButton prev = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal("<"), b -> {
                page--;
                rebuild();
            }).bounds(width / 2 - 60, height - 52, 20, 20).build();
            prev.enabled = page > 0;
            addButton(prev);
            LButton next = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal(">"), b -> {
                page++;
                rebuild();
            }).bounds(width / 2 + 40, height - 52, 20, 20).build();
            next.enabled = page < pageCount - 1;
            addButton(next);
        }
        LButton again = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.mod_safety.recheck"), b -> {
            ModSafety.checkNow();
            rebuild();
        }).bounds(width / 2 - 154, height - 26, 150, 20).build();
        again.enabled = ModSafety.state() != ModSafety.State.CHECKING;
        addButton(again);
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 + 4, height - 26, 150, 20).build());
    }

    /** 「ページを開く」で確認しているリンク。 */
    private String pendingUrl;

    @Override
    public void confirmClicked(boolean result, int id) {
        if (result && pendingUrl != null) {
            com.eeeeeeruki.minecrafttweak.legacy.Links.open(pendingUrl);
        }
        pendingUrl = null;
        mc.displayGuiScreen(this);
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        // 調べ終わったら作り直す
        if (ModSafety.state() != ModSafety.State.CHECKING && rows.isEmpty() && !ModSafety.results().isEmpty()) {
            rebuild();
        }
    }

    @Override
    protected void render(int mouseX, int mouseY, float partialTick) {
        drawCentered(title, width / 2, 10, 0xFFFFFF);
        Component summary;
        if (ModSafety.state() == ModSafety.State.CHECKING) {
            summary = Component.translatable("minecrafttweak.mod_safety.checking");
        } else if (ModSafety.state() == ModSafety.State.FAILED) {
            summary = Component.translatable("minecrafttweak.mod_safety.failed", ModSafety.error()).withStyle(TextFormatting.RED);
        } else if (ModSafety.state() == ModSafety.State.IDLE) {
            summary = Component.translatable("minecrafttweak.mod_safety.line.idle_screen");
        } else {
            summary = Component.translatable("minecrafttweak.mod_safety.summary",
                    ModSafety.count(ModSafety.Status.MALWARE), ModSafety.count(ModSafety.Status.WARNING),
                    ModSafety.count(ModSafety.Status.PASSED), ModSafety.count(ModSafety.Status.PARTLY) + ModSafety.count(ModSafety.Status.NOT_CHECKED),
                    ModSafety.count(ModSafety.Status.UNKNOWN));
        }
        drawCentered(summary, width / 2, 24, 0xFFFFFF);
        drawCentered(Component.translatable("minecrafttweak.mod_safety.notice").withStyle(TextFormatting.DARK_GRAY),
                width / 2, 36, 0xFFFFFF);
        int rowWidth = Math.min(420, width - 20);
        int left = (width - rowWidth) / 2;
        for (Row r : rows) {
            ModSafety.Entry e = r.entry();
            Component status = statusText(e.status());
            drawLeft(status, left, r.y() + 6, 0xFFFFFF);
            int x = left + 90;
            String name = e.title().isEmpty() ? e.fileName() : e.title() + "  (" + e.fileName() + ")";
            int max = rowWidth - 90 - 62;
            if (textWidth(name) > max) {
                name = fontRenderer.trimStringToWidth(name, max - textWidth("...")) + "...";
            }
            drawLeft(Component.literal(name), x, r.y() + 2, 0xFFFFFF);
            if (!e.reasons().isEmpty()) {
                drawLeft(Component.literal(String.join(", ", e.reasons())).withStyle(TextFormatting.GRAY),
                        x, r.y() + 12, 0xFFFFFF);
            }
        }
        if (pageCount > 1) {
            drawCentered((page + 1) + " / " + pageCount, width / 2, height - 46, 0xFFFFFF);
        }
    }

    @Override
    public void onClose() {
        if (mc != null) {
            mc.displayGuiScreen(parent);
        }
    }
}
