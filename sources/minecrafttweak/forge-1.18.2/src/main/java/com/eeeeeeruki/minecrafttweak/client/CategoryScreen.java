package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureSide;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.HostSettings;
import com.eeeeeeruki.minecrafttweak.core.OtherSection;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import net.minecraft.ChatFormatting;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 1つの分類の機能の一覧（Quark の分類の画面と同じ形）。
 * 1行に1つの機能: 左に番号と名前、右にオン/オフと「詳細」。いちばん下に大きな「完了」。
 */
public class CategoryScreen extends Screen {
    private static final int ROW_HEIGHT = 24, LIST_TOP = 40;

    private final Screen parent;
    /** ふつうの一覧なら side、「その他の設定」の中の一覧なら section が入る。 */
    private final FeatureSide side;
    private final OtherSection section;
    private final List<Row> rows = new ArrayList<>();
    private int page, pageCount = 1;

    private record Row(Feature feature, int x, int y, int width) {
    }

    public CategoryScreen(Screen parent, FeatureSide side) {
        super(new net.minecraft.network.chat.TranslatableComponent(side.translationKey()));
        this.parent = parent;
        this.side = side;
        this.section = null;
    }

    public CategoryScreen(Screen parent, OtherSection section) {
        super(new net.minecraft.network.chat.TranslatableComponent(section.translationKey()));
        this.parent = parent;
        this.side = null;
        this.section = section;
    }

    @Override
    protected void init() {
        rows.clear();
        boolean policy = section == OtherSection.SERVER; // 禁止するかと上限を決める一覧
        List<Feature> all = section != null ? Features.visibleInOther(section) : Features.visibleOnSide(side);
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
            if (policy) {
                addPolicyRow(feature, rowLeft + rowWidth, y);
                continue;
            }
            // ほかの人のサーバーでホストの設定に合わせている機能は、ここでは変えられない（ホストのオン/オフを出す）
            boolean host = feature.followingHost();
            // OP（レベル3以上）なら、ここでサーバーの設定として変えられる
            boolean hostEdit = host && HostEditClient.editable(feature);
            Button toggle = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(TextSettings.onOff(feature.isEnabled()), b -> {
                        if (hostEdit) {
                            HostEditClient.toggle(feature);
                        } else {
                            feature.setEnabled(!feature.isEnabledLocally());
                        }
                        this.init(this.minecraft, this.width, this.height);
                    }).bounds(rowLeft + rowWidth - 60, y, 60, 20)
                    .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent(hostEdit ? "minecrafttweak.config.host_editable"
                            : host ? feature.hostLockKey() : feature.blockedByServer() ? "minecrafttweak.other.blocked" : feature.descriptionKey())))
                    .build());
            toggle.active = (!host || hostEdit) && !feature.blockedByServer();
            if (!feature.options().isEmpty()) {
                addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.config.details"), b -> {
                            if (minecraft != null) {
                                minecraft.setScreen(new FeatureDetailScreen(this, feature));
                            }
                        }).bounds(rowLeft + rowWidth - 124, y, 62, 20)
                        .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.config.details.tooltip")))
                        .build());
            }
        }
        if (pageCount > 1) {
            Button prev = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TextComponent("<"), b -> {
                page--;
                this.init(this.minecraft, this.width, this.height);
            }).bounds(width / 2 - 60, height - 56, 20, 20).build());
            prev.active = page > 0;
            Button next = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TextComponent(">"), b -> {
                page++;
                this.init(this.minecraft, this.width, this.height);
            }).bounds(width / 2 + 40, height - 56, 20, 20).build());
            next.active = page < pageCount - 1;
        }
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, height - 30, 200, 20).build());
        if (side == FeatureSide.SERVER) {
            // 右下: その他の設定（画面が狭くて「完了」と重なるときは、1段上に置く）
            int y = width / 2 - 104 >= 94 ? height - 30 : height - 54;
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.other"), b -> {
                        if (minecraft != null) {
                            minecraft.setScreen(new OtherSettingsScreen(this));
                        }
                    }).bounds(width - 94, y, 90, 20)
                    .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.other.tooltip")))
                    .build());
        }
    }

    /** サーバー設定の1行: 「禁止する」のオン/オフと「上限」。ほかの人のサーバーでは、そのサーバーの値を出す。 */
    private void addPolicyRow(Feature feature, int right, int y) {
        boolean remote = HostSettings.onRemoteServer();
        boolean edit = remote && HostEditClient.limitEditable(feature);
        boolean ban = remote ? feature.bannedByServer() : feature.serverBanLocally();
        Button toggle = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(TextSettings.onOff(ban), b -> {
                    if (edit) {
                        HostEditClient.toggleLimit(feature);
                    } else {
                        feature.setServerBan(!ban);
                    }
                    this.init(this.minecraft, this.width, this.height);
                }).bounds(right - 60, y, 60, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent(edit ? "minecrafttweak.config.host_editable"
                        : remote ? "minecrafttweak.other.server.locked"
                        : feature.partialBan() ? feature.banNameKey() + ".desc" : "minecrafttweak.other.server.row")))
                .build());
        toggle.active = !remote || edit;
        if (!feature.limits().isEmpty()) {
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.other.limits"), b -> {
                        if (minecraft != null) {
                            minecraft.setScreen(new FeatureDetailScreen(this, feature, true));
                        }
                    }).bounds(right - 124, y, 62, 20)
                    .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.other.limits.tooltip")))
                    .build());
        }
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        renderBackground(graphics.pose());
        super.render(graphics.pose(), mouseX, mouseY, partialTick);
        graphics.renderItem(section != null ? TweakConfigScreen.icon(section) : TweakConfigScreen.icon(side), width / 2 - font.width(title) / 2 - 20, 10);
        graphics.drawCenteredString(font, title, width / 2, 15, 0xFFFFFF);
        for (Row row : rows) {
            Component label = new net.minecraft.network.chat.TextComponent(row.feature().number() + ". ").withStyle(ChatFormatting.YELLOW)
                    .append((section == OtherSection.SERVER ? new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.other.server.ban_row", new net.minecraft.network.chat.TranslatableComponent(row.feature().banNameKey()))
                            : new net.minecraft.network.chat.TranslatableComponent(row.feature().nameKey())).withStyle(ChatFormatting.WHITE));
            if (!row.feature().available()) {
                label = label.copy().append(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.feature.unavailable").withStyle(ChatFormatting.DARK_GRAY));
            }
            graphics.drawString(font, label, row.x(), row.y() + 6, 0xFFFFFF);
        }
        if (rows.isEmpty()) {
            graphics.drawCenteredString(font, new net.minecraft.network.chat.TranslatableComponent(section != null ? section.translationKey() + ".empty" : "minecrafttweak.config.empty"), width / 2, LIST_TOP + 10, 0xAAAAAA);
        }
        if (pageCount > 1) {
            graphics.drawCenteredString(font, (page + 1) + " / " + pageCount, width / 2, height - 50, 0xFFFFFF);
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
