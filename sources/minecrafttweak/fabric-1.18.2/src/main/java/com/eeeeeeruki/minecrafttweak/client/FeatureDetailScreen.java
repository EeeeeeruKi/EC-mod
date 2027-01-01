package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureOption;
import com.eeeeeeruki.minecrafttweak.core.HostSettings;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import net.minecraft.ChatFormatting;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 1つの機能の詳細設定画面。
 * オン/オフの設定はボタン、数値の設定は入力欄で変える。「完了」で保存して戻る。
 */
public class FeatureDetailScreen extends Screen {
    private static final int ROW_HEIGHT = 24;

    /** 詳細設定のほかに専用の画面を持つ機能（機能の id → 画面を作る）。オン/オフの左にボタンが出る。 */
    public static final Map<String, java.util.function.Function<Screen, Screen>> EXTRA = new java.util.HashMap<>();
    /** 専用の画面のボタンを出す条件（なければいつも出す）。 */
    public static final Map<String, java.util.function.BooleanSupplier> EXTRA_WHEN = new java.util.HashMap<>();

    private final Screen parent;
    private final Feature feature;
    /** 「サーバー設定」の画面か（禁止するかと、上限を変える）。 */
    private final boolean policy;
    private final Map<FeatureOption, EditBox> boxes = new LinkedHashMap<>();
    /** サーバーの設定として変える入力欄（OP レベル3以上のとき） */
    private final Map<FeatureOption, EditBox> hostBoxes = new LinkedHashMap<>();
    private final Map<FeatureOption, String> pendingText = new LinkedHashMap<>();
    private final List<RowLabel> labels = new ArrayList<>();
    private List<FormattedCharSequence> description = List.of();
    private Component message = net.minecraft.network.chat.TextComponent.EMPTY.copy();
    private int page;
    private int pageCount = 1;
    private int listTop;

    private record RowLabel(Component text, int x, int y) {
    }

    public FeatureDetailScreen(Screen parent, Feature feature) {
        this(parent, feature, false);
    }

    public FeatureDetailScreen(Screen parent, Feature feature, boolean policy) {
        super(new net.minecraft.network.chat.TranslatableComponent(policy ? "minecrafttweak.other.limits.title" : "minecrafttweak.config.details.title",
                new net.minecraft.network.chat.TranslatableComponent(feature.nameKey())));
        this.parent = parent;
        this.feature = feature;
        this.policy = policy;
    }

    @Override
    protected void init() {
        // 入力途中の値を、作り直しても残す
        for (Map.Entry<FeatureOption, EditBox> e : boxes.entrySet()) {
            pendingText.put(e.getKey(), e.getValue().getValue());
        }
        hostBoxes.clear();
        boxes.clear();
        labels.clear();

        int rowWidth = Math.min(320, width - 40);
        int left = (width - rowWidth) / 2;
        description = font.split(new net.minecraft.network.chat.TranslatableComponent(policy ? "minecrafttweak.other.limits.tooltip" : feature.descriptionKey()), rowWidth);
        if (description.size() > 3) {
            description = description.subList(0, 3);
        }
        int y = 30 + description.size() * 10 + 6;

        // 機能そのもののオン/オフ
        labels.add(new RowLabel(new net.minecraft.network.chat.TextComponent(feature.number() + " ").withStyle(ChatFormatting.YELLOW)
                .append(new net.minecraft.network.chat.TranslatableComponent(policy ? "minecrafttweak.other.server.ban" : "minecrafttweak.config.details.enabled").withStyle(ChatFormatting.WHITE)),
                left, y + 6));
        // ほかの人のサーバーでホストの設定に合わせている機能は、オン/オフをここでは変えられない
        boolean host = policy ? HostSettings.onRemoteServer() : feature.followingHost();
        // OP（レベル3以上）なら、ここでサーバーの設定として変えられる
        boolean hostEdit = host && (policy ? HostEditClient.limitEditable(feature) : HostEditClient.editable(feature));
        boolean blocked = !policy && feature.blockedByServer();
        String lockKey = policy ? "minecrafttweak.other.server.locked" : feature.hostLockKey();
        boolean ban = host ? feature.blockedByServer() : feature.serverBanLocally();
        Button toggle = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(TextSettings.onOff(policy ? ban : feature.isEnabled()), b -> {
            saveBoxes();
            if (policy && hostEdit) {
                HostEditClient.toggleLimit(feature);
            } else if (policy) {
                feature.setServerBan(!ban);
            } else if (hostEdit) {
                HostEditClient.toggle(feature);
            } else {
                feature.setEnabled(!feature.isEnabledLocally());
            }
            this.init(this.minecraft, this.width, this.height);
        }).bounds(left + rowWidth - 80, y, 80, 20)
                .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent(hostEdit ? "minecrafttweak.config.host_editable"
                        : host ? lockKey : blocked ? "minecrafttweak.other.blocked"
                        : policy ? "minecrafttweak.other.server.row" : "minecrafttweak.config.details.enabled")))
                .build());
        toggle.active = (!host || hostEdit) && !blocked;
        java.util.function.Function<Screen, Screen> extra = EXTRA.get(feature.id());
        if (!policy && extra != null && EXTRA_WHEN.getOrDefault(feature.id(), () -> true).getAsBoolean()) {
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent(feature.nameKey() + ".screen"), b -> {
                saveBoxes();
                if (minecraft != null) {
                    minecraft.setScreen(extra.apply(this));
                }
            }).bounds(left + rowWidth - 80 - 4 - 130, y, 130, 20).build());
        }
        listTop = y + ROW_HEIGHT + 4;

        List<FeatureOption> options = new java.util.ArrayList<>();
        for (FeatureOption o : policy ? feature.limits() : feature.options()) {
            if (o.shown()) {
                options.add(o);
            }
        }
        options.sort(java.util.Comparator.comparing((FeatureOption o) -> !o.first()));
        int listBottom = height - 52;
        int perPage = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        pageCount = Math.max(1, (options.size() + perPage - 1) / perPage);
        page = Math.max(0, Math.min(page, pageCount - 1));
        int start = page * perPage;
        int end = Math.min(options.size(), start + perPage);

        for (int i = start; i < end; i++) {
            FeatureOption option = options.get(i);
            int rowY = listTop + (i - start) * ROW_HEIGHT;
            labels.add(new RowLabel(new net.minecraft.network.chat.TextComponent(option.number() + " ").withStyle(ChatFormatting.GOLD)
                    .append(option.name().copy().withStyle(ChatFormatting.WHITE)),
                    left, rowY + 6));
            // ホスト（サーバー）が決めている間は、詳細設定もここでは変えられない（ホストの値を出す）
            boolean optHost = host && !option.local();
            boolean optionEdit = optHost && HostEditClient.editable(option);
            Tooltip tooltip = optHost && !optionEdit ? Tooltip.create(new net.minecraft.network.chat.TranslatableComponent(lockKey))
                    : Tooltip.create(I18n.exists(option.descriptionKey())
                    ? option.choices() > 0 || option.presets() != null ? new net.minecraft.network.chat.TranslatableComponent(option.descriptionKey())
                    : new net.minecraft.network.chat.TranslatableComponent(option.descriptionKey()).append("\n").append(rangeLine(option))
                    : rangeLine(option));
            String hostValue = optHost ? HostSettings.text(option.hostId(), option.id()) : null;

            if (option.type() == FeatureOption.Type.BOOLEAN) {
                boolean shown = hostValue != null ? "t".equals(hostValue) : option.booleanValue();
                Button optionButton = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(TextSettings.onOff(shown), b -> {
                    if (optionEdit) {
                        HostEditClient.setOption(option, shown ? "f" : "t");
                    } else {
                        option.apply(option.booleanValue() ? "f" : "t");
                    }
                    this.init(this.minecraft, this.width, this.height);
                }).bounds(left + rowWidth - 80, rowY, 80, 20).tooltip(tooltip).build());
                optionButton.active = !optHost || optionEdit;
            } else if (option.choices() > 0) {
                String now = hostValue != null ? hostValue : option.textValue();
                Button choice = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(option.choiceName(now), b -> {
                    int next;
                    try {
                        next = (Integer.parseInt(now) + 1) % option.choices();
                    } catch (NumberFormatException e) {
                        next = 0;
                    }
                    saveBoxes(); // 選んだものによって出る設定が変わるので、入力の途中のものを先に残す
                    if (optionEdit) {
                        HostEditClient.setOption(option, String.valueOf(next));
                    } else {
                        option.apply(String.valueOf(next));
                    }
                    page = 0;
                    this.init(this.minecraft, this.width, this.height);
                }).bounds(left + rowWidth - 120, rowY, 120, 20).tooltip(tooltip).build());
                choice.active = !optHost || optionEdit;
            } else if (option.presets() != null) {
                String now = hostValue != null ? hostValue : option.textValue();
                Button preset = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(FeatureOption.sizeName(now), b -> {
                    String next = String.valueOf(option.nextPreset(now));
                    saveBoxes();
                    if (optionEdit) {
                        HostEditClient.setOption(option, next);
                    } else {
                        option.apply(next);
                    }
                    this.init(this.minecraft, this.width, this.height);
                }).bounds(left + rowWidth - 80, rowY, 80, 20).tooltip(tooltip).build());
                preset.active = !optHost || optionEdit;
            } else {
                boolean text = option.type() == FeatureOption.Type.STRING;
                boolean browse = text && option.filePatterns() != null;
                int labelWidth = font.width(labels.get(labels.size() - 1).text());
                int boxWidth = text ? Math.max(120, rowWidth - labelWidth - 10 - (browse ? 46 : 0)) : 78;
                int boxRight = left + rowWidth - (browse ? 46 : 0);
                EditBox box = new EditBox(font, boxRight - boxWidth - 1, rowY + 1, boxWidth, 18,
                        option.name());
                box.setMaxLength(text ? 2048 : 32);
                box.setValue(hostValue != null ? hostValue : pendingText.getOrDefault(option, option.editText()));
                com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(box, tooltip);
                addRenderableWidget(box);
                if (optionEdit) {
                    hostBoxes.put(option, box);
                } else if (optHost) {
                    box.setEditable(false);
                } else {
                    boxes.put(option, box);
                }
                if (browse) {
                    addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.config.browse"),
                                    b -> {
                                        java.util.function.Consumer<String> picked = path -> {
                                            if (minecraft != null && minecraft.screen == this) {
                                                EditBox current = boxes.get(option);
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
                            .tooltip(Tooltip.create(new net.minecraft.network.chat.TranslatableComponent(option.folder()
                                    ? "minecrafttweak.config.browse.folder_tooltip" : "minecrafttweak.config.browse.tooltip")))
                            .build());
                }
            }
        }
        pendingText.clear();

        if (pageCount > 1) {
            Button prev = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TextComponent("<"), b -> {
                saveBoxes();
                page--;
                this.init(this.minecraft, this.width, this.height);
            }).bounds(width / 2 - 60, height - 50, 20, 20).build();
            prev.active = page > 0;
            addRenderableWidget(prev);
            Button next = com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TextComponent(">"), b -> {
                saveBoxes();
                page++;
                this.init(this.minecraft, this.width, this.height);
            }).bounds(width / 2 + 40, height - 50, 20, 20).build();
            next.active = page < pageCount - 1;
            addRenderableWidget(next);
        }

        Button reset = addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.config.details.reset"), b -> {
            for (FeatureOption option : policy ? feature.limits() : feature.options()) {
                option.reset();
            }
            boxes.clear();
            message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.config.details.reset_done").withStyle(ChatFormatting.GREEN);
            this.init(this.minecraft, this.width, this.height);
        }).bounds(width / 2 - 154, height - 26, 150, 20).build());
        reset.active = !(policy && host); // サーバーの上限は、自分の設定を初期値に戻しても変わらない
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(CommonComponents.GUI_DONE, b -> {
            if (saveBoxes()) {
                onClose();
            }
        }).bounds(width / 2 + 4, height - 26, 150, 20).build());
    }

    private static Component rangeLine(FeatureOption option) {
        if (option.type() == FeatureOption.Type.STRING) {
            return new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.config.details.text").withStyle(ChatFormatting.GRAY);
        }
        return new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.config.details.range", option.rangeText())
                .withStyle(ChatFormatting.GRAY);
    }

    /** 入力欄の値を保存する。全部うまくいけば true。 */
    private boolean saveBoxes() {
        // サーバーの設定は、変わったものだけサーバーへ送る（だめならサーバーから理由が届く）
        for (Map.Entry<FeatureOption, EditBox> e : hostBoxes.entrySet()) {
            String text = e.getValue().getValue().trim();
            String now = HostSettings.text(e.getKey().hostId(), e.getKey().id());
            if (!text.isEmpty() && !text.equals(now)) {
                HostEditClient.setOption(e.getKey(), text);
            }
        }
        Component firstError = null;
        for (Map.Entry<FeatureOption, EditBox> e : boxes.entrySet()) {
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
            message = firstError.copy().withStyle(ChatFormatting.RED);
            return false;
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 257 || keyCode == 335) {
            java.util.List<EditBox> all = new java.util.ArrayList<>(boxes.values());
            all.addAll(hostBoxes.values());
            for (EditBox box : all) {
                if (box.isFocused()) {
                    if (saveBoxes()) {
                        message = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.config.details.saved").withStyle(ChatFormatting.GREEN);
                        boxes.clear();
                        this.init(this.minecraft, this.width, this.height);
                    }
                    return true;
                }
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        renderBackground(graphics.pose());
        super.render(graphics.pose(), mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        int y = 30;
        for (FormattedCharSequence line : description) {
            graphics.drawCenteredString(font, line, width / 2, y, 0xAAAAAA);
            y += 10;
        }
        for (RowLabel label : labels) {
            graphics.drawString(font, label.text(), label.x(), label.y(), 0xFFFFFF);
        }
        if (pageCount > 1) {
            graphics.drawCenteredString(font, (page + 1) + " / " + pageCount, width / 2, height - 44, 0xFFFFFF);
        }
        graphics.drawCenteredString(font, message, width / 2, height - 38 - (pageCount > 1 ? 24 : 0), 0xFFFFFF);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
