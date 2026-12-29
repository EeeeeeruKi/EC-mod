package com.mcadminpanel.client.screen.tab;

import com.mcadminpanel.client.ClientState;
import com.mcadminpanel.client.CommandRunner;
import com.mcadminpanel.client.ShortcutRegistry;
import com.mcadminpanel.client.screen.PanelTab;
import com.mcadminpanel.client.widget.PanelList;
import com.mcadminpanel.config.ClientConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;

public class ShortcutsTab extends PanelTab {
    private PanelList list;

    @Override
    protected void build() {
        add(Button.builder(Component.translatable("mcadminpanel.shortcuts.keybinds"),
                        b -> mc.setScreen(new KeyBindsScreen(screen, mc.options)))
                .bounds(x, y - 1, 140, 18)
                .tooltip(Tooltip.create(Component.translatable("mcadminpanel.shortcuts.keybinds.tooltip"))).build());
        list = add(new PanelList(mc, x, y + 22, w, h - 22));
        rebuildRows();
    }

    private void rebuildRows() {
        List<PanelList.Row> rows = new ArrayList<>();
        rows.add(new PanelList.HeaderRow(font, Component.translatable("mcadminpanel.shortcuts.builtin")));
        boolean customHeader = false;
        int slot = 0;
        for (ShortcutRegistry.Shortcut s : ShortcutRegistry.all()) {
            boolean custom = s.id().startsWith("custom_");
            if (custom && !customHeader) {
                rows.add(new PanelList.HeaderRow(font, Component.translatable("mcadminpanel.shortcuts.custom")));
                customHeader = true;
            }
            rows.add(custom ? customRow(s, slot++) : row(s));
        }
        list.setRows(rows);
    }

    private Component keyLabel(ShortcutRegistry.Shortcut s) {
        return s.key().isUnbound()
                ? Component.translatable("mcadminpanel.shortcuts.unbound").withStyle(ChatFormatting.DARK_GRAY)
                : s.key().getTranslatedKeyMessage().copy().withStyle(ChatFormatting.AQUA);
    }

    private Component rowLabel(ShortcutRegistry.Shortcut s) {
        return Component.empty().append(s.label().get()).append(Component.literal("  [").withStyle(ChatFormatting.DARK_GRAY))
                .append(keyLabel(s)).append(Component.literal("]").withStyle(ChatFormatting.DARK_GRAY));
    }

    private Button quickBarToggle(ShortcutRegistry.Shortcut s) {
        boolean on = ClientConfig.QUICK_BAR.get().contains(s.id());
        return Button.builder(Component.literal(on ? "★" : "☆").withStyle(on ? ChatFormatting.GOLD : ChatFormatting.GRAY), b -> {
            List<String> ids = new ArrayList<>(ClientConfig.QUICK_BAR.get().stream().map(String::valueOf).toList());
            if (!ids.remove(s.id())) ids.add(s.id());
            ClientConfig.setAndSave(ClientConfig.QUICK_BAR, ids);
            rebuild(); // also refreshes the quick bar in the header
        }).size(18, 18).tooltip(Tooltip.create(Component.translatable("mcadminpanel.shortcuts.quickbar"))).build();
    }

    private Button runButton(ShortcutRegistry.Shortcut s) {
        return Button.builder(Component.translatable("mcadminpanel.shortcuts.run"), b -> s.run()).size(50, 18).build();
    }

    private PanelList.Row row(ShortcutRegistry.Shortcut s) {
        List<AbstractWidget> widgets = new ArrayList<>();
        if (!s.id().equals("open_panel")) widgets.add(runButton(s));
        widgets.add(quickBarToggle(s));
        List<Component> tip = List.of(s.label().get().copy().withStyle(ChatFormatting.YELLOW),
                Component.translatable("mcadminpanel.shortcut." + s.id() + ".desc").withStyle(ChatFormatting.GRAY));
        return new PanelList.WidgetRow(font, rowLabel(s), tooltip(font, tip), widgets.toArray(AbstractWidget[]::new));
    }

    private PanelList.Row customRow(ShortcutRegistry.Shortcut s, int slot) {
        EditBox box = new EditBox(font, 0, 0, Math.max(100, Math.min(220, w - 260)), 16, s.label().get());
        box.setMaxLength(32767);
        box.setValue(CommandRunner.customSlot(slot));
        box.moveCursorToStart(false);
        box.setHint(Component.translatable("mcadminpanel.shortcuts.custom_hint").withStyle(ChatFormatting.DARK_GRAY));
        Button save = Button.builder(Component.literal("✔"), b -> {
            CommandRunner.setCustomSlot(slot, box.getValue());
            ClientState.setStatus(Component.translatable("mcadminpanel.shortcuts.saved", slot + 1), true);
            rebuild();
        }).size(18, 18).tooltip(Tooltip.create(Component.translatable("mcadminpanel.apply"))).build();
        Component label = Component.translatable("mcadminpanel.shortcut.custom", slot + 1)
                .append(Component.literal("  [").withStyle(ChatFormatting.DARK_GRAY)).append(keyLabel(s))
                .append(Component.literal("]").withStyle(ChatFormatting.DARK_GRAY));
        List<Component> tip = List.of(Component.translatable("mcadminpanel.shortcuts.custom_tooltip").withStyle(ChatFormatting.GRAY));
        return new PanelList.WidgetRow(font, label, tooltip(font, tip), box, save, runButton(s), quickBarToggle(s));
    }
}
