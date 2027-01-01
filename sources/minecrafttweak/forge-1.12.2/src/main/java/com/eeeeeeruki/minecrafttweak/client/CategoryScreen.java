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
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.HostSettings;
import com.eeeeeeruki.minecrafttweak.core.OtherSection;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;

import java.util.ArrayList;
import java.util.List;

/**
 * 1つの分類の機能の一覧（Quark の分類の画面と同じ形）。
 * 1行に1つの機能: 左に番号と名前、右にオン/オフと「詳細」。いちばん下に大きな「完了」。
 */
public class CategoryScreen extends LScreen {
    private static final int ROW_HEIGHT = 24, LIST_TOP = 40;

    private final GuiScreen parent;
    /** ふつうの一覧なら category、「その他の設定」の中の一覧なら section が入る。 */
    private final FeatureCategory category;
    private final OtherSection section;
    private final List<Row> rows = new ArrayList<>();
    private int page, pageCount = 1;

    private record Row(Feature feature, int x, int y, int width) {
    }

    public CategoryScreen(GuiScreen parent, FeatureCategory category) {
        super(Component.translatable(category.translationKey()));
        this.parent = parent;
        this.category = category;
        this.section = null;
    }

    public CategoryScreen(GuiScreen parent, OtherSection section) {
        super(Component.translatable(section.translationKey()));
        this.parent = parent;
        this.category = null;
        this.section = section;
    }

    @Override
    protected void init() {
        rows.clear();
        List<Feature> all = section != null ? Features.visibleInOther(section) : Features.visibleInCategory(category);
        int rowWidth = Math.min(340, width - 40);
        int rowLeft = (width - rowWidth) / 2;
        int listBottom = height - 64;
        int perPage = Math.max(1, (listBottom - LIST_TOP) / ROW_HEIGHT);
        pageCount = Math.max(1, (all.size() + perPage - 1) / perPage);
        page = Math.max(0, Math.min(page, pageCount - 1));
        int start = page * perPage, end = Math.min(all.size(), start + perPage);
        for (int i = start; i < end; i++) {
            Feature feature = all.get(i);
            int y = LIST_TOP + (i - start) * ROW_HEIGHT;
            rows.add(new Row(feature, rowLeft, y, rowWidth));
            if (section == OtherSection.SERVER) {
                addPolicyRow(feature, rowLeft + rowWidth, y);
                continue;
            }
            // ほかの人のサーバーでホストの設定に合わせている機能は、ここでは変えられない（ホストのオン/オフを出す）
            boolean host = feature.followingHost();
            LButton toggle = addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(TextSettings.onOff(feature.isEnabled()), b -> {
                        feature.setEnabled(!feature.isEnabledLocally());
                        rebuild();
                    }).bounds(rowLeft + rowWidth - 60, y, 60, 20)
                    .tooltip(Tooltip.create(Component.translatable(host ? "minecrafttweak.config.host_controlled"
                            : feature.blockedByServer() ? "minecrafttweak.other.blocked" : feature.descriptionKey())))
                    .build());
            toggle.enabled = !host && !feature.blockedByServer();
            if (!feature.options().isEmpty()) {
                addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.config.details"), b -> {
                            if (mc != null) {
                                mc.displayGuiScreen(new FeatureDetailScreen(this, feature));
                            }
                        }).bounds(rowLeft + rowWidth - 124, y, 62, 20)
                        .tooltip(Tooltip.create(Component.translatable("minecrafttweak.config.details.tooltip")))
                        .build());
            }
        }
        if (pageCount > 1) {
            LButton prev = addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal("<"), b -> {
                page--;
                rebuild();
            }).bounds(width / 2 - 60, height - 56, 20, 20).build());
            prev.enabled = page > 0;
            LButton next = addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal(">"), b -> {
                page++;
                rebuild();
            }).bounds(width / 2 + 40, height - 56, 20, 20).build());
            next.enabled = page < pageCount - 1;
        }
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 - 100, height - 30, 200, 20).build());
    }

    /** サーバー設定の1行: 「禁止する」のオン/オフと「上限」。ほかの人のサーバーでは、そのサーバーの値を見るだけ。 */
    private void addPolicyRow(Feature feature, int right, int y) {
        boolean remote = HostSettings.onRemoteServer();
        boolean ban = remote ? feature.bannedByServer() : feature.serverBanLocally();
        LButton toggle = addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(TextSettings.onOff(ban), b -> {
                    feature.setServerBan(!ban);
                    rebuild();
                }).bounds(right - 60, y, 60, 20)
                .tooltip(Tooltip.create(Component.translatable(remote ? "minecrafttweak.other.server.locked"
                        : feature.partialBan() ? feature.banNameKey() + ".desc" : "minecrafttweak.other.server.row")))
                .build());
        toggle.enabled = !remote;
        if (!feature.limits().isEmpty()) {
            addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.other.limits"),
                            b -> mc.displayGuiScreen(new FeatureDetailScreen(this, feature, true)))
                    .bounds(right - 124, y, 62, 20)
                    .tooltip(Tooltip.create(Component.translatable("minecrafttweak.other.limits.tooltip")))
                    .build());
        }
    }

    @Override
    protected void render(int mouseX, int mouseY, float partialTick) {
        renderItem(section != null ? TweakConfigScreen.icon(section) : TweakConfigScreen.icon(category), width / 2 - textWidth(title) / 2 - 20, 10);
        drawCentered(title, width / 2, 15, 0xFFFFFF);
        for (Row row : rows) {
            Component label = Component.literal(row.feature().number() + ". ").withStyle(TextFormatting.YELLOW)
                    .append((section == OtherSection.SERVER ? Component.translatable("minecrafttweak.other.server.ban_row", Component.translatable(row.feature().banNameKey()))
                            : Component.translatable(row.feature().nameKey())).withStyle(TextFormatting.WHITE));
            if (!row.feature().available()) {
                label = label.copy().append(Component.translatable("minecrafttweak.feature.unavailable").withStyle(TextFormatting.DARK_GRAY));
            }
            drawLeft(label, row.x(), row.y() + 6, 0xFFFFFF);
        }
        if (rows.isEmpty()) {
            drawCentered(Component.translatable(section != null ? section.translationKey() + ".empty" : "minecrafttweak.config.empty"), width / 2, LIST_TOP + 10, 0xAAAAAA);
        }
        if (pageCount > 1) {
            drawCentered((page + 1) + " / " + pageCount, width / 2, height - 50, 0xFFFFFF);
        }
    }

    @Override
    public void onClose() {
        if (mc != null) {
            mc.displayGuiScreen(parent);
        }
    }
}
