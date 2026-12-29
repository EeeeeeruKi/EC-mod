package com.mcadminpanel.client.screen.tab;

import com.mcadminpanel.client.ClientState;
import com.mcadminpanel.client.screen.PanelTab;
import com.mcadminpanel.client.widget.PanelList;
import com.mcadminpanel.client.widget.SuggestBox;
import com.mcadminpanel.data.PlayerSnapshot;
import com.mcadminpanel.network.C2SPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringUtil;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.jetbrains.annotations.Nullable;

public class PlayersTab extends PanelTab {
    private enum View {
        INFO, ACTIONS, INVENTORY
    }

    private static final int LIST_WIDTH = 120;

    private String filter = "";
    @Nullable
    private UUID selected;
    private View view = View.INFO;
    private String healthInput = "20";
    private String xpInput = "30";
    private String effectInput = "minecraft:speed";
    private String secondsInput = "60";
    private String ampInput = "0";
    private String kickReason = "";

    private PanelList list;
    private List<String> shownNames = List.of();
    private final List<Button> targetButtons = new ArrayList<>();
    private final List<Button> sensitiveButtons = new ArrayList<>();
    private final List<Button> opButtons = new ArrayList<>();
    private final List<Button> notSelfButtons = new ArrayList<>();
    private int rx;
    private int rw;
    private int contentY;

    @Override
    protected void build() {
        targetButtons.clear();
        sensitiveButtons.clear();
        opButtons.clear();
        notSelfButtons.clear();

        EditBox search = add(new EditBox(font, x, y, LIST_WIDTH, 16, Component.translatable("mcadminpanel.search")));
        search.setHint(Component.translatable("mcadminpanel.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(filter);
        search.setResponder(v -> {
            filter = v;
            rebuildList();
        });
        list = add(new PanelList(mc, x, y + 22, LIST_WIDTH, h - 22));
        rebuildList();

        rx = x + LIST_WIDTH + 8;
        rw = w - LIST_WIDTH - 8;
        int bw = Math.min(90, (rw - 4) / 3);
        int vx = rx;
        for (View v : View.values()) {
            Button b = Button.builder(Component.translatable("mcadminpanel.players.view." + v.name().toLowerCase(Locale.ROOT)),
                    btn -> {
                        view = v;
                        rebuild();
                    }).bounds(vx, y - 1, bw, 18).build();
            b.active = view != v;
            add(b);
            vx += bw + 2;
        }
        contentY = y + 24;
        if (selected != null) screen.setFocusPlayer(Optional.of(selected));
        if (view == View.ACTIONS) buildActions();
        updateButtonStates();
    }

    private void rebuildList() {
        List<PanelList.Row> rows = new ArrayList<>();
        List<String> names = new ArrayList<>();
        String f = filter.toLowerCase(Locale.ROOT).trim();
        for (PlayerSnapshot p : ClientState.players()) {
            if (!f.isEmpty() && !p.name().toLowerCase(Locale.ROOT).contains(f)) continue;
            names.add(p.name());
            UUID id = p.id();
            Component label = Component.literal(p.name());
            if (p.opLevel() > 0) label = Component.literal("★ ").withStyle(ChatFormatting.GOLD).append(label);
            rows.add(new PanelList.ButtonRow(label, () -> id.equals(selected), () -> select(id)));
        }
        if (rows.isEmpty()) rows.add(new PanelList.TextRow(font, Component.translatable("mcadminpanel.no_results"), 0xFFAAAAAA));
        shownNames = names;
        list.setRows(rows);
    }

    private void select(UUID id) {
        selected = id;
        screen.setFocusPlayer(Optional.of(id));
        updateButtonStates();
    }

    @Nullable
    private PlayerSnapshot selectedPlayer() {
        if (selected == null) return null;
        for (PlayerSnapshot p : ClientState.players()) {
            if (p.id().equals(selected)) return p;
        }
        return null;
    }

    private boolean isSelf(@Nullable PlayerSnapshot p) {
        return p != null && mc.player != null && p.id().equals(mc.player.getUUID());
    }

    @Override
    public void onDataChanged() {
        List<String> names = new ArrayList<>();
        String f = filter.toLowerCase(Locale.ROOT).trim();
        for (PlayerSnapshot p : ClientState.players()) {
            if (f.isEmpty() || p.name().toLowerCase(Locale.ROOT).contains(f)) names.add(p.name());
        }
        if (!names.equals(shownNames)) rebuildList();
        updateButtonStates();
    }

    private void updateButtonStates() {
        PlayerSnapshot p = selectedPlayer();
        boolean has = p != null;
        for (Button b : targetButtons) b.active = has;
        for (Button b : notSelfButtons) b.active = has && !isSelf(p);
        for (Button b : sensitiveButtons) b.active = b.active && ClientState.canUseSensitive();
        net.minecraft.client.player.LocalPlayer me = net.minecraft.client.Minecraft.getInstance().player;
        for (Button b : opButtons) b.active = b.active && me != null && me.hasPermissions(3);
    }

    // ---------------------------------------------------------------- actions

    private void action(String action, String arg) {
        if (selected != null) ClientState.send(new C2SPayloads.PlayerAction(selected, action, arg));
    }

    private Button actionButton(Component label, int bx, int by, int bwidth, String action, String arg) {
        Button b = add(Button.builder(label, btn -> action(action, arg)).bounds(bx, by, bwidth, 18).build());
        targetButtons.add(b);
        return b;
    }

    private Button dangerButton(Component label, int bx, int by, int bwidth, String action,
                                java.util.function.Supplier<String> arg, boolean sensitive) {
        Button b = add(Button.builder(label.copy().withStyle(ChatFormatting.RED), btn -> {
            PlayerSnapshot p = selectedPlayer();
            if (p == null) return;
            screen.confirm(Component.translatable("mcadminpanel.confirm.title"),
                    Component.translatable("mcadminpanel.confirm." + action, p.name()),
                    () -> action(action, arg.get()));
        }).bounds(bx, by, bwidth, 18).build());
        targetButtons.add(b);
        if (sensitive) sensitiveButtons.add(b);
        return b;
    }

    private void buildActions() {
        int row = contentY;
        int labelW = 70;
        int ax = rx + labelW;
        int aw = rw - labelW;
        int q = (aw - 6) / 4;

        // gamemode
        int i = 0;
        for (GameType type : GameType.values()) {
            actionButton(type.getShortDisplayName(), ax + i * (q + 2), row, q, "gamemode", type.getName());
            i++;
        }
        row += 22;

        actionButton(Component.translatable("mcadminpanel.action.heal"), ax, row, q, "heal", "");
        actionButton(Component.translatable("mcadminpanel.action.feed"), ax + (q + 2), row, q, "feed", "");
        actionButton(Component.translatable("mcadminpanel.action.extinguish"), ax + 2 * (q + 2), row, q, "extinguish", "");
        actionButton(Component.translatable("mcadminpanel.action.effect_clear"), ax + 3 * (q + 2), row, q, "effect_clear", "");
        row += 22;

        actionButton(Component.translatable("mcadminpanel.action.tp_to"), ax, row, q, "tp_to", "");
        actionButton(Component.translatable("mcadminpanel.action.tp_here"), ax + (q + 2), row, q, "tp_here", "");
        actionButton(Component.translatable("mcadminpanel.action.toggle_fly"), ax + 2 * (q + 2), row, q, "toggle_fly", "");
        dangerButton(Component.translatable("mcadminpanel.action.kill"), ax + 3 * (q + 2), row, q, "kill", () -> "", false);
        row += 22;

        // health / xp
        EditBox hp = add(new EditBox(font, ax, row + 1, 40, 16, Component.translatable("mcadminpanel.players.health")));
        hp.setValue(healthInput);
        hp.setFilter(s -> s.matches("[0-9.]{0,6}"));
        hp.setResponder(v -> healthInput = v);
        actionSetter(Component.translatable("mcadminpanel.action.set"), ax + 42, row, 34, "set_health", () -> healthInput);
        int half = ax + aw / 2;
        EditBox xp = add(new EditBox(font, half + 40, row + 1, 40, 16, Component.translatable("mcadminpanel.players.xp")));
        xp.setValue(xpInput);
        xp.setFilter(s -> s.matches("\\d{0,7}"));
        xp.setResponder(v -> xpInput = v);
        actionSetter(Component.translatable("mcadminpanel.action.set"), half + 82, row, 34, "set_xp_level", () -> xpInput);
        row += 22;

        // effect
        SuggestBox effect = add(new SuggestBox(font, Math.max(80, aw - 130), Component.translatable("mcadminpanel.players.effect"),
                () -> BuiltInRegistries.MOB_EFFECT.keySet().stream().map(ResourceLocation::toString).toList(),
                v -> effectInput = v));
        effect.setX(ax);
        effect.setY(row + 1);
        effect.setValue(effectInput);
        int ex = ax + effect.getWidth() + 2;
        EditBox secs = add(new EditBox(font, ex, row + 1, 34, 16, Component.translatable("mcadminpanel.players.seconds")));
        secs.setValue(secondsInput);
        secs.setFilter(s -> s.matches("\\d{0,7}"));
        secs.setResponder(v -> secondsInput = v);
        secs.setTooltip(Tooltip.create(Component.translatable("mcadminpanel.players.seconds")));
        EditBox amp = add(new EditBox(font, ex + 36, row + 1, 24, 16, Component.translatable("mcadminpanel.players.amplifier")));
        amp.setValue(ampInput);
        amp.setFilter(s -> s.matches("\\d{0,3}"));
        amp.setResponder(v -> ampInput = v);
        amp.setTooltip(Tooltip.create(Component.translatable("mcadminpanel.players.amplifier")));
        actionSetter(Component.translatable("mcadminpanel.action.give"), ex + 62, row, 50, "effect_give",
                () -> effectInput + ";" + (secondsInput.isEmpty() ? "60" : secondsInput) + ";" + (ampInput.isEmpty() ? "0" : ampInput));
        row += 22;

        // kick / op
        EditBox reason = add(new EditBox(font, ax, row + 1, Math.max(60, aw - 3 * (q + 2) - 2), 16,
                Component.translatable("mcadminpanel.players.kick_reason")));
        reason.setHint(Component.translatable("mcadminpanel.players.kick_reason").withStyle(ChatFormatting.DARK_GRAY));
        reason.setMaxLength(256);
        reason.setValue(kickReason);
        reason.setResponder(v -> kickReason = v);
        int kx = ax + reason.getWidth() + 2;
        Button kick = dangerButton(Component.translatable("mcadminpanel.action.kick"), kx, row, q, "kick", () -> kickReason, true);
        notSelfButtons.add(kick);
        Button op = actionButton(Component.translatable("mcadminpanel.action.op"), kx + q + 2, row, q, "op", "");
        sensitiveButtons.add(op);
        opButtons.add(op);
        Button deop = dangerButton(Component.translatable("mcadminpanel.action.deop"), kx + 2 * (q + 2), row, q, "deop", () -> "", true);
        notSelfButtons.add(deop);
        opButtons.add(deop);
    }

    private void actionSetter(Component label, int bx, int by, int bwidth, String action,
                              java.util.function.Supplier<String> arg) {
        Button b = add(Button.builder(label, btn -> action(action, arg.get())).bounds(bx, by, bwidth, 18).build());
        targetButtons.add(b);
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        PlayerSnapshot p = selectedPlayer();
        if (p == null) {
            g.drawString(font, Component.translatable(selected == null ? "mcadminpanel.players.select" : "mcadminpanel.players.offline"),
                    rx, contentY + 4, 0xFFAAAAAA);
            return;
        }
        switch (view) {
            case INFO -> renderInfo(g, p);
            case ACTIONS -> renderActionLabels(g, p);
            case INVENTORY -> renderInventory(g, p, mouseX, mouseY);
        }
    }

    private void renderActionLabels(GuiGraphics g, PlayerSnapshot p) {
        int row = contentY + 5;
        String[] keys = {"gamemode", "basic", "move", "values", "effect", "admin"};
        for (String k : keys) {
            g.drawString(font, Component.translatable("mcadminpanel.players.row." + k), rx, row, 0xFFCCCCCC);
            row += 22;
        }
        int half = rx + 70 + (rw - 70) / 2;
        g.drawString(font, Component.translatable("mcadminpanel.players.xp"), half, contentY + 66 + 5, 0xFFCCCCCC);
        g.drawString(font, Component.literal(p.name()).withStyle(ChatFormatting.YELLOW), rx, contentY + 6 * 22 + 4, 0xFFFFFFFF);
    }

    private void renderInfo(GuiGraphics g, PlayerSnapshot p) {
        int ly = contentY;
        int col2 = rx + Math.max(110, rw / 2);
        g.drawString(font, Component.literal(p.name()).withStyle(ChatFormatting.BOLD, ChatFormatting.YELLOW), rx, ly, 0xFFFFFFFF);
        g.drawString(font, Component.literal(p.id().toString()).withStyle(ChatFormatting.DARK_GRAY), rx, ly + 10, 0xFF808080);
        ly += 24;
        line(g, rx, ly, "health", String.format(Locale.ROOT, "%.1f / %.1f", p.health(), p.maxHealth()));
        line(g, col2, ly, "gamemode", GameType.byId(p.gameMode()).getLongDisplayName().getString());
        ly += 11;
        line(g, rx, ly, "food", p.food() + " / 20");
        line(g, col2, ly, "saturation", String.format(Locale.ROOT, "%.1f", p.saturation()));
        ly += 11;
        line(g, rx, ly, "xp", String.valueOf(p.xpLevel()));
        line(g, col2, ly, "ping", p.ping() + " ms");
        ly += 11;
        line(g, rx, ly, "op", p.opLevel() > 0 ? String.valueOf(p.opLevel()) : "-");
        line(g, col2, ly, "dimension", p.dimension());
        ly += 11;
        line(g, rx, ly, "pos", String.format(Locale.ROOT, "%.1f, %.1f, %.1f", p.x(), p.y(), p.z()));
        ly += 11;
        line(g, rx, ly, "flags", flags(p));
        ly += 16;
        g.drawString(font, Component.translatable("mcadminpanel.players.effects").withStyle(ChatFormatting.GOLD), rx, ly, 0xFFFFFFFF);
        ly += 11;
        if (p.effects().isEmpty()) {
            g.drawString(font, Component.translatable("mcadminpanel.players.no_effects"), rx + 6, ly, 0xFF888888);
        }
        for (PlayerSnapshot.Effect e : p.effects()) {
            if (ly > y + h - 10) break;
            g.drawString(font, effectName(e), rx + 6, ly, 0xFFDDDDDD);
            ly += 10;
        }
    }

    private static Component effectName(PlayerSnapshot.Effect e) {
        ResourceLocation rl = ResourceLocation.tryParse(e.id());
        Optional<Holder.Reference<MobEffect>> holder = rl == null ? Optional.empty() : BuiltInRegistries.MOB_EFFECT.getHolder(rl);
        Component name = holder.map(h -> h.value().getDisplayName()).orElse(Component.literal(e.id()));
        String time = e.duration() < 0 ? "∞" : StringUtil.formatTickDuration(e.duration(), 20);
        return Component.empty().append(name).append(" " + (e.amplifier() + 1) + "  ").append(Component.literal(time).withStyle(ChatFormatting.GRAY));
    }

    private String flags(PlayerSnapshot p) {
        List<String> f = new ArrayList<>();
        if (p.mayFly()) f.add(Component.translatable("mcadminpanel.players.flag.mayfly").getString());
        if (p.flying()) f.add(Component.translatable("mcadminpanel.players.flag.flying").getString());
        if (p.invulnerable()) f.add(Component.translatable("mcadminpanel.players.flag.invulnerable").getString());
        return f.isEmpty() ? "-" : String.join(", ", f);
    }

    private void line(GuiGraphics g, int lx, int ly, String key, String value) {
        Component label = Component.translatable("mcadminpanel.players." + key).withStyle(ChatFormatting.GRAY);
        g.drawString(font, label, lx, ly, 0xFFAAAAAA);
        g.drawString(font, value, lx + font.width(label) + 4, ly, 0xFFFFFFFF);
    }

    private void renderInventory(GuiGraphics g, PlayerSnapshot p, int mouseX, int mouseY) {
        List<ItemStack> items = ClientState.inventory(p.id());
        if (items == null) {
            g.drawString(font, Component.translatable("mcadminpanel.loading"), rx, contentY + 4, 0xFFAAAAAA);
            return;
        }
        ItemStack hovered = null;
        int gx = rx;
        int gy = contentY;
        // armor (36-39, boots first) + offhand (40) on one row
        g.drawString(font, Component.translatable("mcadminpanel.players.armor"), gx, gy + 5, 0xFFAAAAAA);
        int ax = gx + Math.max(60, font.width(Component.translatable("mcadminpanel.players.armor")) + 6);
        for (int i = 0; i < 4; i++) {
            hovered = slot(g, items, 39 - i, ax + i * 18, gy, mouseX, mouseY, hovered);
        }
        hovered = slot(g, items, 40, ax + 4 * 18 + 8, gy, mouseX, mouseY, hovered);
        gy += 24;
        // main inventory rows 9-35, then hotbar 0-8
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                hovered = slot(g, items, 9 + r * 9 + c, gx + c * 18, gy + r * 18, mouseX, mouseY, hovered);
            }
        }
        gy += 3 * 18 + 4;
        for (int c = 0; c < 9; c++) {
            hovered = slot(g, items, c, gx + c * 18, gy, mouseX, mouseY, hovered);
        }
        if (hovered != null && !hovered.isEmpty()) {
            g.renderTooltip(font, hovered, mouseX, mouseY);
        }
    }

    @Nullable
    private ItemStack slot(GuiGraphics g, List<ItemStack> items, int index, int sx, int sy, int mouseX, int mouseY,
                           @Nullable ItemStack hovered) {
        g.fill(sx, sy, sx + 17, sy + 17, 0xFF373737);
        g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF8B8B8B);
        if (index >= items.size()) return hovered;
        ItemStack stack = items.get(index);
        g.renderItem(stack, sx + 1, sy + 1);
        g.renderItemDecorations(font, stack, sx + 1, sy + 1);
        if (mouseX >= sx && mouseX < sx + 17 && mouseY >= sy && mouseY < sy + 17) {
            g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x80FFFFFF);
            return stack;
        }
        return hovered;
    }
}
