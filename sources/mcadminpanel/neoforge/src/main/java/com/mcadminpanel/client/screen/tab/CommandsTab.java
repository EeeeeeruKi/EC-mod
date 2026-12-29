package com.mcadminpanel.client.screen.tab;

import com.mcadminpanel.client.ClientState;
import com.mcadminpanel.client.CommandRunner;
import com.mcadminpanel.client.command.CommandCatalog;
import com.mcadminpanel.client.screen.PanelTab;
import com.mcadminpanel.client.widget.PanelList;
import com.mcadminpanel.client.widget.SuggestBox;
import com.mcadminpanel.config.ClientConfig;
import com.mcadminpanel.data.GameRuleEntry;
import com.mojang.brigadier.tree.CommandNode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;

public class CommandsTab extends PanelTab {
    private static final int LIST_WIDTH = 130;
    private static final String CAT_ALL = "all";
    private static final String CAT_FAVORITES = "favorites";
    private static final String CAT_HISTORY = "history";
    private static final String CAT_OTHER = "other";

    private String filter = "";
    private String category = CAT_ALL;
    /** Root command name, or a full command line when {@link #raw} is true. */
    @Nullable
    private String selection;
    private boolean raw;
    private int formIndex;
    private final Map<String, String> argValues = new HashMap<>();
    private String freeCommand = "";
    private int slot = 1;

    private PanelList list;
    private Button runButton;
    private int rx;
    private int rw;
    private int descBottom;

    // ---------------------------------------------------------------- data

    private Set<String> availableCommands() {
        ClientPacketListener c = mc.getConnection();
        Set<String> out = new TreeSet<>();
        if (c != null) {
            for (CommandNode<SharedSuggestionProvider> node : c.getCommands().getRoot().getChildren()) {
                out.add(node.getName());
            }
        }
        return out;
    }

    @Nullable
    private CommandCatalog.CommandDef def() {
        return selection == null || raw ? null : CommandCatalog.get(selection);
    }

    @Nullable
    private CommandCatalog.FormDef form() {
        CommandCatalog.CommandDef d = def();
        if (d == null || d.forms().isEmpty()) return null;
        return d.forms().get(Math.floorMod(formIndex, d.forms().size()));
    }

    private String currentCommand() {
        CommandCatalog.FormDef f = form();
        return f != null ? f.build(argValues) : CommandRunner.normalize(freeCommand);
    }

    // ---------------------------------------------------------------- layout

    @Override
    protected void build() {
        List<String> cats = new ArrayList<>(List.of(CAT_ALL, CAT_FAVORITES, CAT_HISTORY));
        cats.addAll(CommandCatalog.categories().keySet());
        cats.add(CAT_OTHER);
        if (!cats.contains(category)) category = CAT_ALL;
        add(CycleButton.<String>builder(this::categoryName).withValues(cats).withInitialValue(category).displayOnlyValue()
                .create(x, y - 1, LIST_WIDTH, 18, Component.translatable("mcadminpanel.commands.category"), (b, v) -> {
                    category = v;
                    rebuildList();
                }));
        EditBox search = add(new EditBox(font, x, y + 20, LIST_WIDTH, 16, Component.translatable("mcadminpanel.search")));
        search.setHint(Component.translatable("mcadminpanel.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(filter);
        search.setResponder(v -> {
            filter = v;
            rebuildList();
        });
        list = add(new PanelList(mc, x, y + 42, LIST_WIDTH, h - 42));
        rebuildList();

        rx = x + LIST_WIDTH + 8;
        rw = w - LIST_WIDTH - 8;
        buildDetail();
    }

    private Component categoryName(String id) {
        return switch (id) {
            case CAT_ALL, CAT_FAVORITES, CAT_HISTORY, CAT_OTHER -> Component.translatable("mcadminpanel.commands.cat." + id);
            default -> {
                CommandCatalog.Category c = CommandCatalog.categories().get(id);
                yield c != null ? c.name() : Component.literal(id);
            }
        };
    }

    private void rebuildList() {
        String f = filter.toLowerCase(Locale.ROOT).trim();
        List<PanelList.Row> rows = new ArrayList<>();
        if (category.equals(CAT_FAVORITES) || category.equals(CAT_HISTORY)) {
            List<String> lines = category.equals(CAT_FAVORITES) ? CommandRunner.favorites() : CommandRunner.history();
            for (String line : lines) {
                if (!f.isEmpty() && !line.toLowerCase(Locale.ROOT).contains(f)) continue;
                rows.add(new PanelList.ButtonRow(Component.literal("/" + line),
                        () -> raw && line.equals(selection), () -> selectRaw(line)));
            }
        } else {
            Set<String> available = availableCommands();
            Map<String, CommandCatalog.CommandDef> catalog = CommandCatalog.commands();
            Set<String> names = new LinkedHashSet<>();
            for (CommandCatalog.CommandDef d : catalog.values()) {
                if (!available.contains(d.name())) continue; // server says we may not use it
                if (category.equals(CAT_ALL) || d.category().equals(category)) names.add(d.name());
            }
            if (category.equals(CAT_ALL) || category.equals(CAT_OTHER)) {
                for (String n : available) if (!catalog.containsKey(n)) names.add(n);
            }
            for (String n : names) {
                CommandCatalog.CommandDef d = catalog.get(n);
                if (!f.isEmpty() && !n.contains(f)
                        && (d == null || !d.description().getString().toLowerCase(Locale.ROOT).contains(f))) continue;
                Component label = Component.literal("/" + n);
                if (d == null) label = label.copy().withStyle(ChatFormatting.GRAY);
                rows.add(new PanelList.ButtonRow(label, () -> !raw && n.equals(selection), () -> selectCommand(n)));
            }
        }
        if (rows.isEmpty()) rows.add(new PanelList.TextRow(font, Component.translatable("mcadminpanel.no_results"), 0xFFAAAAAA));
        list.setRows(rows);
    }

    private void selectCommand(String name) {
        selection = name;
        raw = false;
        formIndex = 0;
        resetArgs();
        freeCommand = name + " ";
        rebuild();
    }

    private void selectRaw(String line) {
        selection = line;
        raw = true;
        freeCommand = line;
        rebuild();
    }

    private void resetArgs() {
        argValues.clear();
        CommandCatalog.FormDef f = form();
        if (f != null) for (CommandCatalog.ArgDef a : f.args()) argValues.put(a.name(), a.defaultValue());
    }

    private void buildDetail() {
        if (selection == null) return;
        int top = y + 14;
        CommandCatalog.CommandDef d = def();
        if (d != null && !d.description().getString().isEmpty()) {
            top += Math.min(3, font.split(d.description(), rw).size()) * 10 + 2;
        }
        int bottomBar = y + h - 20;
        int previewY = bottomBar - 14;

        CommandCatalog.FormDef f = form();
        if (f != null) {
            if (d.forms().size() > 1) {
                List<Integer> idx = IntStream.range(0, d.forms().size()).boxed().toList();
                add(CycleButton.<Integer>builder(i -> d.forms().get(i).label()).withValues(idx)
                        .withInitialValue(Math.floorMod(formIndex, d.forms().size()))
                        .create(rx, top, Math.min(rw, 240), 18, Component.translatable("mcadminpanel.commands.form"), (b, v) -> {
                            formIndex = v;
                            resetArgs();
                            rebuild();
                        }));
                top += 22;
            }
            PanelList args = add(new PanelList(mc, rx, top, rw, Math.max(24, previewY - top - 4)));
            List<PanelList.Row> rows = new ArrayList<>();
            for (CommandCatalog.ArgDef a : f.args()) rows.add(argRow(a));
            if (rows.isEmpty()) rows.add(new PanelList.TextRow(font, Component.translatable("mcadminpanel.commands.no_args"), 0xFFAAAAAA));
            args.setRows(rows);
        } else {
            EditBox box = add(new SuggestBox(font, rw, Component.translatable("mcadminpanel.commands.free"),
                    this::availableCommands, v -> freeCommand = v));
            box.setX(rx);
            box.setY(top);
            box.setValue(freeCommand);
            top += 22;
            if (!raw) {
                PanelList usage = add(new PanelList(mc, rx, top, rw, Math.max(24, previewY - top - 4)));
                List<PanelList.Row> rows = new ArrayList<>();
                rows.add(new PanelList.HeaderRow(font, Component.translatable("mcadminpanel.commands.usage")));
                for (String u : usageOf(selection)) rows.add(new PanelList.TextRow(font, Component.literal(u), 0xFFCCCCCC));
                usage.setRows(rows);
            }
        }
        descBottom = top;

        int bx = rx;
        runButton = add(Button.builder(Component.translatable("mcadminpanel.commands.run"), b -> {
            if (CommandRunner.run(currentCommand()) && category.equals(CAT_HISTORY)) rebuildList();
        }).bounds(bx, bottomBar, 70, 18).build());
        bx += 72;
        add(Button.builder(Component.literal("★"), b -> {
            CommandRunner.toggleFavorite(currentCommand());
            if (category.equals(CAT_FAVORITES)) rebuildList();
        }).bounds(bx, bottomBar, 20, 18).tooltip(Tooltip.create(Component.translatable("mcadminpanel.commands.favorite"))).build());
        bx += 26;
        List<Integer> slots = IntStream.rangeClosed(1, ClientConfig.CUSTOM_SLOT_COUNT).boxed().toList();
        add(CycleButton.<Integer>builder(i -> Component.translatable("mcadminpanel.commands.slot", i)).withValues(slots)
                .withInitialValue(slot).displayOnlyValue()
                .create(bx, bottomBar, 54, 18, Component.empty(), (b, v) -> slot = v));
        bx += 56;
        add(Button.builder(Component.translatable("mcadminpanel.commands.assign"), b -> {
            String cmd = currentCommand();
            if (cmd.isBlank()) return;
            CommandRunner.setCustomSlot(slot - 1, cmd);
            ClientState.setStatus(Component.translatable("mcadminpanel.commands.assigned", slot, "/" + cmd), true);
        }).bounds(bx, bottomBar, 70, 18)
                .tooltip(Tooltip.create(Component.translatable("mcadminpanel.commands.assign.tooltip"))).build());
        tick();
    }

    private List<String> usageOf(String name) {
        ClientPacketListener c = mc.getConnection();
        List<String> out = new ArrayList<>();
        if (c == null) return out;
        CommandNode<SharedSuggestionProvider> node = c.getCommands().getRoot().getChild(name);
        if (node == null) return out;
        Map<CommandNode<SharedSuggestionProvider>, String> usage = c.getCommands().getSmartUsage(node, c.getSuggestionsProvider());
        for (String u : usage.values()) out.add("/" + name + " " + u);
        if (out.isEmpty()) out.add("/" + name);
        return out;
    }

    // ---------------------------------------------------------------- argument widgets

    private PanelList.Row argRow(CommandCatalog.ArgDef a) {
        Component label = a.label();
        if (!a.optional()) label = label.copy().append(Component.literal(" *").withStyle(ChatFormatting.RED));
        List<Component> tip = new ArrayList<>();
        tip.add(a.label().copy().withStyle(ChatFormatting.YELLOW));
        if (a.hint() != null) tip.add(a.hint());
        tip.add(Component.translatable("mcadminpanel.commands.arg_type." + a.type()).withStyle(ChatFormatting.GRAY));
        if (a.optional()) tip.add(Component.translatable("mcadminpanel.commands.optional").withStyle(ChatFormatting.GRAY));

        int fieldW = Math.max(80, Math.min(200, rw - 130));
        AbstractWidget widget;
        if (a.type().equals("choice") || a.type().equals("bool")) {
            List<String> options = new ArrayList<>(a.type().equals("bool") && a.options().isEmpty()
                    ? List.of("true", "false") : a.options());
            if (a.optional()) options.add(0, "");
            String initial = argValues.getOrDefault(a.name(), "");
            if (!options.contains(initial)) initial = options.get(0);
            argValues.put(a.name(), initial);
            widget = CycleButton.<String>builder(v -> v.isEmpty()
                            ? Component.translatable("mcadminpanel.commands.none").withStyle(ChatFormatting.GRAY)
                            : Component.literal(v))
                    .withValues(options).withInitialValue(initial).displayOnlyValue()
                    .create(0, 0, fieldW, 18, a.label(), (b, v) -> argValues.put(a.name(), v));
        } else {
            SuggestBox box = new SuggestBox(font, fieldW, a.label(), suggestions(a), v -> argValues.put(a.name(), v));
            box.setValue(argValues.getOrDefault(a.name(), ""));
            box.moveCursorToStart(false);
            if (a.hint() != null) box.setHint(a.hint().copy().withStyle(ChatFormatting.DARK_GRAY));
            widget = box;
        }
        if (a.type().equals("pos")) {
            Button here = Button.builder(Component.translatable("mcadminpanel.commands.here"), b -> {
                if (mc.player == null) return;
                var p = mc.player.blockPosition();
                argValues.put(a.name(), p.getX() + " " + p.getY() + " " + p.getZ());
                rebuild();
            }).size(40, 18).build();
            return new PanelList.WidgetRow(font, label, tooltip(font, tip), widget, here);
        }
        return new PanelList.WidgetRow(font, label, tooltip(font, tip), widget);
    }

    private Supplier<Collection<String>> suggestions(CommandCatalog.ArgDef a) {
        if (!a.options().isEmpty()) return a::options;
        return switch (a.type()) {
            case "player" -> () -> {
                List<String> out = new ArrayList<>();
                ClientPacketListener c = mc.getConnection();
                if (c != null) for (PlayerInfo p : c.getOnlinePlayers()) out.add(p.getProfile().getName());
                out.addAll(List.of("@s", "@p", "@a", "@r", "@e"));
                return out;
            };
            case "effect" -> () -> ids(BuiltInRegistries.MOB_EFFECT);
            case "item" -> () -> ids(BuiltInRegistries.ITEM);
            case "block" -> () -> ids(BuiltInRegistries.BLOCK);
            case "entity" -> () -> ids(BuiltInRegistries.ENTITY_TYPE);
            case "sound" -> () -> ids(BuiltInRegistries.SOUND_EVENT);
            case "particle" -> () -> ids(BuiltInRegistries.PARTICLE_TYPE);
            case "enchantment" -> () -> {
                ClientPacketListener c = mc.getConnection();
                if (c == null) return List.of();
                return c.registryAccess().registry(Registries.ENCHANTMENT)
                        .map(CommandsTab::ids).orElse(List.of());
            };
            case "dimension" -> () -> {
                ClientPacketListener c = mc.getConnection();
                if (c == null) return List.of();
                return c.levels().stream().map(ResourceKey::location).map(ResourceLocation::toString).sorted().toList();
            };
            case "gamerule" -> () -> {
                List<GameRuleEntry> rules = ClientState.gameRules();
                if (rules != null) return rules.stream().map(GameRuleEntry::id).toList();
                List<String> out = new ArrayList<>();
                GameRules.visitGameRuleTypes(new GameRules.GameRuleTypeVisitor() {
                    @Override
                    public <T extends GameRules.Value<T>> void visit(GameRules.Key<T> key, GameRules.Type<T> type) {
                        out.add(key.getId());
                    }
                });
                return out;
            };
            case "pos" -> () -> List.of("~ ~ ~");
            default -> List::of;
        };
    }

    private static List<String> ids(Registry<?> registry) {
        return registry.keySet().stream().map(ResourceLocation::toString).sorted().toList();
    }

    // ---------------------------------------------------------------- validation & rendering

    @Nullable
    private Component validationError() {
        CommandCatalog.FormDef f = form();
        if (f == null) return currentCommand().isBlank() ? Component.translatable("mcadminpanel.commands.empty") : null;
        for (CommandCatalog.ArgDef a : f.args()) {
            String v = argValues.getOrDefault(a.name(), "").trim();
            if (v.isEmpty()) {
                if (!a.optional()) return Component.translatable("mcadminpanel.commands.missing", a.label());
                continue;
            }
            boolean ok = switch (a.type()) {
                case "int" -> v.matches("-?\\d+");
                case "number" -> v.matches("-?\\d+(\\.\\d+)?");
                case "pos" -> v.matches("([~^]?-?\\d*(\\.\\d+)?\\s+){2}[~^]?-?\\d*(\\.\\d+)?");
                default -> true;
            };
            if (!ok) return Component.translatable("mcadminpanel.commands.invalid", a.label());
        }
        return null;
    }

    @Override
    public void tick() {
        if (runButton != null) runButton.active = selection != null && validationError() == null;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (selection == null) {
            g.drawString(font, Component.translatable("mcadminpanel.commands.select"), rx, y + 4, 0xFFAAAAAA);
            return;
        }
        g.drawString(font, Component.literal(raw ? Component.translatable("mcadminpanel.commands.saved").getString() : "/" + selection)
                .withStyle(ChatFormatting.BOLD, ChatFormatting.YELLOW), rx, y + 2, 0xFFFFFFFF);
        CommandCatalog.CommandDef d = def();
        if (d != null) drawWrapped(g, d.description(), rx, y + 14, rw, 0xFFDDDDDD, 3);

        int previewY = y + h - 20 - 13;
        Component err = validationError();
        String cmd = "/" + currentCommand();
        g.drawString(font, font.plainSubstrByWidth(cmd, rw), rx, previewY, err == null ? 0xFF80FF80 : 0xFFAAAAAA);
        if (err != null && mouseY >= previewY && mouseY < previewY + 10 && mouseX >= rx && mouseX < rx + rw) {
            screen.setTooltipForNextRenderPass(err);
        }
    }
}
