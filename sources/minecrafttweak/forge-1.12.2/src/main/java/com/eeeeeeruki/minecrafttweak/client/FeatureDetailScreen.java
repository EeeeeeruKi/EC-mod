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

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureOption;
import com.eeeeeeruki.minecrafttweak.core.HostSettings;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 1つの機能の詳細設定画面。
 * オン/オフの設定はボタン、数値の設定は入力欄で変える。「完了」で保存して戻る。
 */
public class FeatureDetailScreen extends LScreen {
    private static final int ROW_HEIGHT = 24;

    private final GuiScreen parent;
    private final Feature feature;
    /** 「サーバー設定」の画面か（禁止するかと、上限を変える）。 */
    private final boolean policy;
    private final Map<FeatureOption, LTextBox> boxes = new LinkedHashMap<>();
    private final Map<FeatureOption, String> pendingText = new LinkedHashMap<>();
    private final List<RowLabel> labels = new ArrayList<>();
    private List<String> description = java.util.Collections.emptyList();
    private Component message = Component.empty();
    private int page;
    private int pageCount = 1;
    private int listTop;

    private record RowLabel(Component text, int x, int y) {
    }

    public FeatureDetailScreen(GuiScreen parent, Feature feature) {
        this(parent, feature, false);
    }

    public FeatureDetailScreen(GuiScreen parent, Feature feature, boolean policy) {
        super(Component.translatable(policy ? "minecrafttweak.other.limits.title" : "minecrafttweak.config.details.title",
                Component.translatable(feature.nameKey())));
        this.parent = parent;
        this.feature = feature;
        this.policy = policy;
    }

    @Override
    protected void init() {
        // 入力途中の値を、作り直しても残す
        for (Map.Entry<FeatureOption, LTextBox> e : boxes.entrySet()) {
            pendingText.put(e.getKey(), e.getValue().getValue());
        }
        boxes.clear();
        labels.clear();

        int rowWidth = Math.min(320, width - 40);
        int left = (width - rowWidth) / 2;
        description = wrap(Component.translatable(policy ? "minecrafttweak.other.limits.tooltip" : feature.descriptionKey()), rowWidth);
        if (description.size() > 3) {
            description = description.subList(0, 3);
        }
        int y = 30 + description.size() * 10 + 6;

        // 機能そのもののオン/オフ
        labels.add(new RowLabel(Component.literal(feature.number() + " ").withStyle(TextFormatting.YELLOW)
                .append(Component.translatable(policy ? "minecrafttweak.other.server.ban" : "minecrafttweak.config.details.enabled").withStyle(TextFormatting.WHITE)),
                left, y + 6));
        // ほかの人のサーバーでホストの設定に合わせている機能は、オン/オフをここでは変えられない
        boolean host = policy ? HostSettings.onRemoteServer() : feature.followingHost();
        boolean ban = host ? feature.blockedByServer() : feature.serverBanLocally();
        LButton toggle = addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(
                TextSettings.onOff(policy ? ban : feature.isEnabled()), b -> {
            saveBoxes();
            if (policy) {
                feature.setServerBan(!ban);
            } else {
                feature.setEnabled(!feature.isEnabledLocally());
            }
            rebuild();
        }).bounds(left + rowWidth - 80, y, 80, 20)
                .tooltip(Tooltip.create(Component.translatable(policy ? host ? "minecrafttweak.other.server.locked" : "minecrafttweak.other.server.row"
                        : host ? "minecrafttweak.config.host_controlled" : feature.blockedByServer() ? "minecrafttweak.other.blocked"
                        : "minecrafttweak.config.details.enabled")))
                .build());
        toggle.enabled = !host && (policy || !feature.blockedByServer());
        listTop = y + ROW_HEIGHT + 4;

        List<FeatureOption> options = policy ? feature.limits() : feature.options();
        int listBottom = height - 52;
        int perPage = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        pageCount = Math.max(1, (options.size() + perPage - 1) / perPage);
        page = Math.max(0, Math.min(page, pageCount - 1));
        int start = page * perPage;
        int end = Math.min(options.size(), start + perPage);

        for (int i = start; i < end; i++) {
            FeatureOption option = options.get(i);
            int rowY = listTop + (i - start) * ROW_HEIGHT;
            labels.add(new RowLabel(Component.literal(option.number() + " ").withStyle(TextFormatting.GOLD)
                    .append(option.name().copy().withStyle(TextFormatting.WHITE)),
                    left, rowY + 6));
            Component tooltip = Tooltip.create(I18n.hasKey(option.descriptionKey())
                    ? option.presets() != null ? Component.translatable(option.descriptionKey())
                    : Component.translatable(option.descriptionKey()).append("\n").append(rangeLine(option))
                    : rangeLine(option));

            if (option.type() == FeatureOption.Type.BOOLEAN) {
                addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(TextSettings.onOff(option.booleanValue()), b -> {
                    option.apply(option.booleanValue() ? "f" : "t");
                    rebuild();
                }).bounds(left + rowWidth - 80, rowY, 80, 20).tooltip(tooltip).build());
            } else if (option.presets() != null) {
                String now = option.textValue();
                LButton preset = addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(FeatureOption.sizeName(now), b -> {
                    saveBoxes();
                    option.apply(String.valueOf(option.nextPreset(now)));
                    rebuild();
                }).bounds(left + rowWidth - 80, rowY, 80, 20).tooltip(tooltip).build());
                preset.enabled = !(policy && host);
            } else {
                boolean text = option.type() == FeatureOption.Type.STRING;
                boolean browse = text && option.filePatterns() != null;
                int labelWidth = textWidth(labels.get(labels.size() - 1).text());
                int boxWidth = text ? Math.max(120, rowWidth - labelWidth - 10 - (browse ? 46 : 0)) : 78;
                int boxRight = left + rowWidth - (browse ? 46 : 0);
                LTextBox box = new LTextBox(fontRenderer, boxRight - boxWidth - 1, rowY + 1, boxWidth, 18);
                box.setMaxLength(text ? 2048 : 32);
                String hostValue = policy && host ? HostSettings.text(option.hostId(), option.id()) : null;
                box.setValue(hostValue != null ? hostValue : pendingText.getOrDefault(option, option.editText()));
                com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(box, tooltip);
                addButton(box);
                if (policy && host) {
                    box.setEnabled(false);
                } else {
                    boxes.put(option, box);
                }
                if (browse) {
                    addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.config.browse"),
                                    b -> {
                                        java.util.function.Consumer<String> picked = path -> {
                                            if (mc != null && mc.currentScreen == this) {
                                                LTextBox current = boxes.get(option);
                                                if (current != null) {
                                                    current.setValue(path);
                                                }
                                            }
                                        };
                                        if (option.folder()) {
                                            FilePicker.chooseFolder(box.getValue(), picked);
                                        } else {
                                            FilePicker.open(option.filePatterns(), box.getValue(), picked);
                                        }
                                    })
                            .bounds(left + rowWidth - 44, rowY, 44, 20)
                            .tooltip(Tooltip.create(Component.translatable(option.folder()
                                    ? "minecrafttweak.config.browse.folder_tooltip" : "minecrafttweak.config.browse.tooltip")))
                            .build());
                }
            }
        }
        pendingText.clear();

        if (pageCount > 1) {
            LButton prev = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal("<"), b -> {
                saveBoxes();
                page--;
                rebuild();
            }).bounds(width / 2 - 60, height - 50, 20, 20).build();
            prev.enabled = page > 0;
            addButton(prev);
            LButton next = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal(">"), b -> {
                saveBoxes();
                page++;
                rebuild();
            }).bounds(width / 2 + 40, height - 50, 20, 20).build();
            next.enabled = page < pageCount - 1;
            addButton(next);
        }

        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.config.details.reset"), b -> {
            for (FeatureOption option : policy ? feature.limits() : feature.options()) {
                option.reset();
            }
            boxes.clear();
            message = Component.translatable("minecrafttweak.config.details.reset_done").withStyle(TextFormatting.GREEN);
            rebuild();
        }).bounds(width / 2 - 154, height - 26, 150, 20).build());
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("gui.done"), b -> {
            if (saveBoxes()) {
                onClose();
            }
        }).bounds(width / 2 + 4, height - 26, 150, 20).build());
    }

    private static Component rangeLine(FeatureOption option) {
        if (option.type() == FeatureOption.Type.STRING) {
            return Component.translatable("minecrafttweak.config.details.text").withStyle(TextFormatting.GRAY);
        }
        return Component.translatable("minecrafttweak.config.details.range", option.rangeText())
                .withStyle(TextFormatting.GRAY);
    }

    /** 入力欄の値を保存する。全部うまくいけば true。 */
    private boolean saveBoxes() {
        Component firstError = null;
        for (Map.Entry<FeatureOption, LTextBox> e : boxes.entrySet()) {
            String text = e.getValue().getValue().trim();
            if (text.equals(e.getKey().editText())) {
                continue;
            }
            Component error = e.getKey().applyEdit(text);
            if (error != null && firstError == null) {
                firstError = error;
            }
        }
        if (firstError != null) {
            message = firstError.copy().withStyle(TextFormatting.RED);
            return false;
        }
        return true;
    }

    @Override
    protected boolean keyPressed(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            for (LTextBox box : boxes.values()) {
                if (box.isFocused()) {
                    if (saveBoxes()) {
                        message = Component.translatable("minecrafttweak.config.details.saved").withStyle(TextFormatting.GREEN);
                        boxes.clear();
                        rebuild();
                    }
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    protected void render(int mouseX, int mouseY, float partialTick) {
        drawCentered(title, width / 2, 12, 0xFFFFFF);
        int y = 30;
        for (String line : description) {
            drawCentered(line, width / 2, y, 0xAAAAAA);
            y += 10;
        }
        for (RowLabel label : labels) {
            drawLeft(label.text(), label.x(), label.y(), 0xFFFFFF);
        }
        if (pageCount > 1) {
            drawCentered((page + 1) + " / " + pageCount, width / 2, height - 44, 0xFFFFFF);
        }
        drawCentered(message, width / 2, height - 38 - (pageCount > 1 ? 24 : 0), 0xFFFFFF);
    }

    @Override
    public void onClose() {
        if (mc != null) {
            mc.displayGuiScreen(parent);
        }
    }
}
