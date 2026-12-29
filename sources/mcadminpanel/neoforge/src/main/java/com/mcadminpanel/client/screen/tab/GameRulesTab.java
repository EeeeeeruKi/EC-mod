package com.mcadminpanel.client.screen.tab;

import com.mcadminpanel.client.ClientState;
import com.mcadminpanel.client.L10n;
import com.mcadminpanel.client.screen.PanelTab;
import com.mcadminpanel.client.widget.PanelList;
import com.mcadminpanel.data.GameRuleEntry;
import com.mcadminpanel.network.C2SPayloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameRules;

public class GameRulesTab extends PanelTab {
    private String filter = "";
    private PanelList list;
    private final Map<String, RuleRow> rows = new LinkedHashMap<>();
    private static Map<String, String> defaults;

    /** Default values computed from a fresh GameRules instance (covers modded rules registered on the client). */
    private static String defaultOf(String id) {
        if (defaults == null) {
            Map<String, String> map = new HashMap<>();
            GameRules fresh = new GameRules();
            GameRules.visitGameRuleTypes(new GameRules.GameRuleTypeVisitor() {
                @Override
                public <T extends GameRules.Value<T>> void visit(GameRules.Key<T> key, GameRules.Type<T> type) {
                    map.put(key.getId(), fresh.getRule(key).serialize());
                }
            });
            defaults = map;
        }
        return defaults.get(id);
    }

    @Override
    protected void build() {
        EditBox search = add(new EditBox(font, x, y, 160, 16, Component.translatable("mcadminpanel.search")));
        search.setHint(Component.translatable("mcadminpanel.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(filter);
        search.setResponder(v -> {
            filter = v;
            rebuildRows();
        });
        add(Button.builder(Component.translatable("mcadminpanel.refresh"),
                        b -> ClientState.request(C2SPayloads.RequestKind.GAMERULES))
                .bounds(x + w - 80, y - 1, 80, 18).build());

        list = add(new PanelList(mc, x, y + 22, w, h - 22));
        rebuildRows();
    }

    private void rebuildRows() {
        rows.clear();
        List<GameRuleEntry> rules = ClientState.gameRules();
        List<PanelList.Row> out = new ArrayList<>();
        if (rules == null) {
            out.add(new PanelList.TextRow(font, Component.translatable("mcadminpanel.loading"), 0xFFAAAAAA));
            list.setRows(out);
            return;
        }
        String f = filter.toLowerCase(Locale.ROOT).trim();
        for (GameRules.Category cat : GameRules.Category.values()) {
            boolean header = false;
            for (GameRuleEntry e : rules) {
                if (!e.category().equals(cat.name())) continue;
                Component label = labelOf(e);
                if (!f.isEmpty() && !e.id().toLowerCase(Locale.ROOT).contains(f)
                        && !label.getString().toLowerCase(Locale.ROOT).contains(f)) continue;
                if (!header) {
                    out.add(new PanelList.HeaderRow(font, Component.translatable(cat.getDescriptionId())));
                    header = true;
                }
                RuleRow row = new RuleRow(e);
                rows.put(e.id(), row);
                out.add(row.row);
            }
        }
        if (out.isEmpty()) out.add(new PanelList.TextRow(font, Component.translatable("mcadminpanel.no_results"), 0xFFAAAAAA));
        list.setRows(out);
    }

    private static Component labelOf(GameRuleEntry e) {
        Component c = L10n.ifExists(e.descriptionId());
        return c != null ? c : Component.literal(e.id());
    }

    @Override
    public void onDataChanged() {
        List<GameRuleEntry> rules = ClientState.gameRules();
        if (rules == null) return;
        boolean sameShape = !rows.isEmpty();
        for (GameRuleEntry e : rules) {
            RuleRow row = rows.get(e.id());
            if (row != null) row.update(e);
        }
        // a rule that is new (or the first data arriving) needs a full rebuild
        if (!sameShape || rules.stream().filter(e -> !rows.containsKey(e.id())).anyMatch(e -> matches(e))) {
            rebuildRows();
        }
    }

    private boolean matches(GameRuleEntry e) {
        String f = filter.toLowerCase(Locale.ROOT).trim();
        return f.isEmpty() || e.id().toLowerCase(Locale.ROOT).contains(f)
                || labelOf(e).getString().toLowerCase(Locale.ROOT).contains(f);
    }

    private static void send(String id, String value) {
        ClientState.send(new C2SPayloads.SetGameRule(id, value));
    }

    private final class RuleRow {
        final PanelList.WidgetRow row;
        final String id;
        final Button reset;
        CycleButton<Boolean> toggle;
        EditBox box;

        RuleRow(GameRuleEntry e) {
            this.id = e.id();
            String def = defaultOf(e.id());
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal(e.id()).withStyle(ChatFormatting.YELLOW));
            Component desc = L10n.ifExists(e.descriptionId() + ".description");
            if (desc != null) tip.add(desc);
            if (def != null) tip.add(Component.translatable("mcadminpanel.default", def).withStyle(ChatFormatting.GRAY));

            reset = Button.builder(Component.literal("↺"), b -> {
                if (def != null) send(id, def);
            }).size(18, 18).tooltip(Tooltip.create(Component.translatable("mcadminpanel.reset_default"))).build();

            if (e.bool()) {
                toggle = CycleButton.onOffBuilder(Boolean.parseBoolean(e.value())).displayOnlyValue()
                        .create(0, 0, 50, 18, labelOf(e), (b, v) -> send(id, String.valueOf(v)));
                row = new PanelList.WidgetRow(font, labelOf(e), tooltip(font, tip), reset, toggle);
            } else {
                box = new EditBox(font, 0, 0, 60, 16, labelOf(e));
                box.setValue(e.value());
                box.setFilter(s -> s.isEmpty() || s.equals("-") || s.matches("-?\\d{1,10}"));
                Button apply = Button.builder(Component.literal("✔"), b -> send(id, box.getValue()))
                        .size(18, 18).tooltip(Tooltip.create(Component.translatable("mcadminpanel.apply"))).build();
                row = new PanelList.WidgetRow(font, labelOf(e), tooltip(font, tip), reset, box, apply);
            }
            update(e);
        }

        void update(GameRuleEntry e) {
            String def = defaultOf(id);
            boolean modified = def != null && !def.equals(e.value());
            reset.active = modified;
            Component label = labelOf(e);
            row.setLabel(modified ? label.copy().withStyle(ChatFormatting.GOLD) : label);
            if (toggle != null) {
                toggle.setValue(Boolean.parseBoolean(e.value()));
            } else if (box != null && !box.isFocused() && !Objects.equals(box.getValue(), e.value())) {
                box.setValue(e.value());
            }
        }
    }
}
