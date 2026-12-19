package com.eeeeeeruki.minecrafttweak.client.streamer;

import com.mojang.authlib.GameProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 配信者モードの「プレイヤーごとの設定」。名前を書きかえたり、スキンを選んだり（◀ ▶）、ランダムで選び直したりする。
 * 本当の名前は最初は隠していて、「本当の名前を表示」を押したときだけ出す（配信に映らないように）。
 */
public class StreamerScreen extends Screen {
    private final Screen parent;
    private final List<UUID> ids = new ArrayList<>();
    private final Set<UUID> online = new LinkedHashSet<>();
    private final List<Label> labels = new ArrayList<>();
    private boolean reveal;
    private int page;
    private int pageCount = 1;

    private record Label(Component text, int x, int y, boolean center) {
    }

    public StreamerScreen(Screen parent) {
        super(Component.translatable("minecrafttweak.streamer.screen.title"));
        this.parent = parent;
        StreamerMode.rescan();
    }

    @Override
    protected void init() {
        labels.clear();
        collect();

        // 1人ずつ表示する。上の ◀ ▶ で前の人・次の人へ切りかえる
        int w = Math.min(260, width - 40);
        int x0 = (width - w) / 2;
        int y0 = 32;
        pageCount = Math.max(1, ids.size());
        page = Math.max(0, Math.min(page, pageCount - 1));

        if (ids.size() > 1) {
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal("\u25c0"), b -> {
                page = Math.floorMod(page - 1, pageCount);
                rebuildWidgets();
            }).bounds(x0, y0, 20, 20)
                    .tooltip(Tooltip.create(Component.translatable("minecrafttweak.streamer.screen.prev"))).build());
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal("\u25b6"), b -> {
                page = Math.floorMod(page + 1, pageCount);
                rebuildWidgets();
            }).bounds(x0 + w - 20, y0, 20, 20)
                    .tooltip(Tooltip.create(Component.translatable("minecrafttweak.streamer.screen.next"))).build());
        }

        Map<UUID, StreamerMode.Entry> entries = StreamerMode.entries();
        UUID id = ids.isEmpty() ? null : ids.get(page);
        StreamerMode.Entry entry = id == null ? null : entries.get(id);
        if (id != null && entry != null) {
            Component status = Component.literal(online.contains(id) ? "\u25cf " : "\u25cb ")
                    .withStyle(online.contains(id) ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY);
            Component name = reveal ? Component.literal(entry.real == null ? "?" : entry.real)
                    : Component.translatable("minecrafttweak.streamer.screen.hidden").withStyle(ChatFormatting.GRAY);
            labels.add(new Label(status.copy().append(name), width / 2, y0 + 2, true));
            labels.add(new Label(Component.literal((page + 1) + " / " + pageCount).withStyle(ChatFormatting.GRAY),
                    width / 2, y0 + 12, true));

            labels.add(new Label(Component.translatable("minecrafttweak.streamer.screen.name"), x0, y0 + 32, false));
            EditBox box = new EditBox(font, x0, y0 + 43, w, 20,
                    Component.translatable("minecrafttweak.streamer.screen.name"));
            box.setMaxLength(32);
            box.setValue(entry.name == null ? "" : entry.name);
            box.setResponder(value -> {
                entry.name = value.trim();
                StreamerMode.changed();
            });
            addRenderableWidget(box);

            labels.add(new Label(Component.translatable("minecrafttweak.streamer.screen.skin"), x0, y0 + 72, false));
            int sy = y0 + 83;
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal("\u25c0"), b -> {
                step(entry, -1);
                rebuildWidgets();
            }).bounds(x0, sy, 20, 20).build());
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal(StreamerMode.label(entry.skin)), b -> {
                List<String> pool = StreamerMode.pool();
                if (!pool.isEmpty()) {
                    String pick = pool.get(new java.util.Random().nextInt(pool.size()));
                    if (pick.equals(entry.skin) && pool.size() > 1) {
                        pick = pool.get((pool.indexOf(pick) + 1) % pool.size());
                    }
                    entry.skin = pick;
                    StreamerMode.changed();
                }
                rebuildWidgets();
            }).bounds(x0 + 22, sy, w - 44, 20)
                    .tooltip(Tooltip.create(Component.translatable("minecrafttweak.streamer.screen.random"))).build());
            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.literal("\u25b6"), b -> {
                step(entry, 1);
                rebuildWidgets();
            }).bounds(x0 + w - 20, sy, 20, 20).build());

            addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.streamer.screen.remove_button"), b -> {
                StreamerMode.remove(id);
                rebuildWidgets();
            }).bounds(width / 2 - 70, y0 + 116, 140, 20)
                    .tooltip(Tooltip.create(Component.translatable("minecrafttweak.streamer.screen.remove"))).build());
        }

        int bw = 96;
        int bx = width / 2 - (bw * 4 + 12) / 2;
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable(reveal ? "minecrafttweak.streamer.screen.hide_names"
                : "minecrafttweak.streamer.screen.show_names"), b -> {
            reveal = !reveal;
            StreamerMode.reveal = reveal; // この画面を開いている間だけ置きかえない
            rebuildWidgets();
        }).bounds(bx, height - 26, bw, 20).build());
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.streamer.screen.open_folder"), b -> {
            try {
                java.nio.file.Files.createDirectories(StreamerMode.skinsDir());
            } catch (Exception ignored) {
                // フォルダが作れなくても開くのは試す
            }
            Util.getPlatform().openFile(StreamerMode.skinsDir().toFile());
        }).bounds(bx + bw + 4, height - 26, bw, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.streamer.screen.open_folder.desc"))).build());
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.streamer.screen.reload"), b -> {
            StreamerMode.reloadImages();
            rebuildWidgets();
        }).bounds(bx + (bw + 4) * 2, height - 26, bw, 20).build());
        addRenderableWidget(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(bx + (bw + 4) * 3, height - 26, bw, 20).build());
    }

    /** 今いる人を先に、そのあと前に会った人を並べる。 */
    private void collect() {
        ids.clear();
        online.clear();
        Map<UUID, StreamerMode.Entry> entries = StreamerMode.entries();
        ClientPacketListener connection = minecraft == null ? null : minecraft.getConnection();
        String self = minecraft == null ? "" : minecraft.getUser().getName();
        if (connection != null) {
            for (PlayerInfo info : connection.getOnlinePlayers()) {
                GameProfile profile = info.getProfile();
                if (profile == null || profile.getId() == null || profile.getName() == null
                        || profile.getName().equalsIgnoreCase(self)) {
                    continue;
                }
                StreamerMode.entry(profile);
                online.add(profile.getId());
            }
        }
        ids.addAll(online);
        for (UUID id : entries.keySet()) {
            StreamerMode.Entry e = entries.get(id);
            if (!online.contains(id) && (e.real == null || !e.real.equalsIgnoreCase(self))) {
                ids.add(id);
            }
        }
    }

    private static void step(StreamerMode.Entry entry, int dir) {
        List<String> pool = StreamerMode.pool();
        if (pool.isEmpty()) {
            return;
        }
        int i = pool.indexOf(entry.skin);
        i = i < 0 ? 0 : Math.floorMod(i + dir, pool.size());
        entry.skin = pool.get(i);
        StreamerMode.changed();
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        renderBackground(graphics.pose());
        super.render(graphics.pose(), mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        if (ids.isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable("minecrafttweak.streamer.screen.empty"),
                    width / 2, height / 2 - 10, 0xAAAAAA);
        }
        for (Label label : labels) {
            if (label.center()) {
                graphics.drawCenteredString(font, label.text(), label.x(), label.y(), 0xFFFFFF);
            } else {
                graphics.drawString(font, label.text(), label.x(), label.y(), 0xFFFFFF);
            }
        }
    }

    @Override
    public void removed() {
        StreamerMode.reveal = false;
        super.removed();
    }

    @Override
    public void onClose() {
        StreamerMode.save();
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
