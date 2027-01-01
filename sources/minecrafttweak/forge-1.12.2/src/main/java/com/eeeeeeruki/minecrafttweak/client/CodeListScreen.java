package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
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

import com.eeeeeeruki.minecrafttweak.core.CodeEntry;
import com.eeeeeeruki.minecrafttweak.core.CodeProvider;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureOption;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;

import java.util.ArrayList;
import java.util.List;

/** 設定コードで使える項目番号の一覧。タブで「このMOD / バニラ / Sodium / Sodium Extra」を切り替える。 */
public class CodeListScreen extends LScreen {
    private static final int LINE_HEIGHT = 12;
    private static final int TOP = 56;

    private final GuiScreen parent;
    private int tab;
    private int page;
    private int pageCount = 1;
    private final List<Component[]> lines = new ArrayList<>(); // {番号と名前, 値}
    private Component note = Component.empty();

    public CodeListScreen(GuiScreen parent) {
        super(Component.translatable("minecrafttweak.codes.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        List<CodeProvider> providers = TextSettings.providers();
        int tabCount = providers.size() + 1;
        int tabWidth = Math.min(110, (width - 20) / tabCount);
        int tabLeft = (width - tabWidth * tabCount) / 2;
        for (int i = 0; i < tabCount; i++) {
            int index = i;
            Component label = i == 0 ? Component.translatable("minecrafttweak.codes.tab.mod") : providers.get(i - 1).displayName();
            LButton b = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(label, btn -> {
                tab = index;
                page = 0;
                rebuild();
            }).bounds(tabLeft + i * tabWidth, 28, tabWidth - 2, 20).build();
            b.enabled = i != tab;
            addButton(b);
        }

        List<Component[]> all = new ArrayList<>();
        note = Component.empty();
        if (tab == 0) {
            for (Feature feature : Features.all()) {
                if (feature.hiddenFeature()) {
                    continue;
                }
                if (!feature.available()) {
                    continue; // この版で使えない機能は出さない
                }
                all.add(new Component[]{
                        Component.literal(feature.number() + " ").withStyle(TextFormatting.YELLOW)
                                .append(Component.translatable(feature.nameKey()).withStyle(TextFormatting.WHITE)),
                        TextSettings.onOff(feature.isEnabled())});
                for (FeatureOption option : feature.options()) {
                    if (option.absent()) {
                        continue;
                    }
                    all.add(new Component[]{
                            Component.literal("  " + option.number() + " ").withStyle(TextFormatting.GOLD)
                                    .append(Component.translatable(option.nameKey()).withStyle(TextFormatting.GRAY)),
                            option.displayValue()});
                }
            }
        } else {
            CodeProvider provider = providers.get(tab - 1);
            boolean installed = provider.available();
            if (!installed) {
                note = Component.translatable("minecrafttweak.codes.not_installed", provider.displayName())
                        .withStyle(TextFormatting.GRAY);
            }
            for (CodeEntry entry : provider.entries()) {
                boolean usable;
                String value = null;
                try {
                    usable = installed && entry.available();
                    if (usable) {
                        value = entry.textValue();
                    }
                } catch (Throwable t) {
                    usable = false;
                }
                if (!usable) {
                    continue; // 使えない項目は出さない（mod が無いときは上のお知らせだけ）
                }
                Component name;
                try {
                    name = entry.name();
                } catch (Throwable t) {
                    name = Component.literal(entry.key());
                }
                all.add(new Component[]{
                        Component.literal(entry.key() + " ").withStyle(usable ? TextFormatting.GOLD : TextFormatting.DARK_GRAY)
                                .append(name.copy().withStyle(usable ? TextFormatting.WHITE : TextFormatting.DARK_GRAY)),
                        usable ? Component.literal(String.valueOf(value)).withStyle(TextFormatting.AQUA)
                                : Component.translatable("minecrafttweak.codes.unavailable").withStyle(TextFormatting.DARK_GRAY)});
            }
        }

        int perPage = Math.max(1, (height - 40 - TOP) / LINE_HEIGHT - (note.getString().isEmpty() ? 0 : 1));
        pageCount = Math.max(1, (all.size() + perPage - 1) / perPage);
        page = Math.max(0, Math.min(page, pageCount - 1));
        lines.clear();
        lines.addAll(all.subList(page * perPage, Math.min(all.size(), (page + 1) * perPage)));

        if (pageCount > 1) {
            LButton prev = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal("<"), b -> {
                page--;
                rebuild();
            }).bounds(width / 2 - 126, height - 26, 20, 20).build();
            prev.enabled = page > 0;
            addButton(prev);
            LButton next = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal(">"), b -> {
                page++;
                rebuild();
            }).bounds(width / 2 + 106, height - 26, 20, 20).build();
            next.enabled = page < pageCount - 1;
            addButton(next);
        }
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 - 100, height - 26, 200, 20).build());
    }

    @Override
    protected void render(int mouseX, int mouseY, float partialTick) {
        drawCentered(title, width / 2, 10, 0xFFFFFF);
        int rowWidth = Math.min(360, width - 40);
        int left = (width - rowWidth) / 2;
        int y = TOP;
        if (!note.getString().isEmpty()) {
            drawCentered(note, width / 2, TOP - 4, 0xAAAAAA);
            y += LINE_HEIGHT;
        }
        for (Component[] line : lines) {
            drawLeft(line[0], left, y, 0xFFFFFF);
            drawLeft(line[1], left + rowWidth - textWidth(line[1]), y, 0xFFFFFF);
            y += LINE_HEIGHT;
        }
        if (pageCount > 1) {
            drawCentered((page + 1) + " / " + pageCount, width / 2, height - 38, 0xAAAAAA);
        }
    }

    @Override
    public void onClose() {
        if (mc != null) {
            mc.displayGuiScreen(parent);
        }
    }
}
