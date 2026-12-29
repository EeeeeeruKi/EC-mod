package com.mcadminpanel.client.screen.tab;

import com.mcadminpanel.McAdminPanel;
import com.mcadminpanel.client.ClientState;
import com.mcadminpanel.client.CommandRunner;
import com.mcadminpanel.client.JsonSources;
import com.mcadminpanel.client.L10n;
import com.mcadminpanel.client.modconfig.ConfigOverlays;
import com.mcadminpanel.client.screen.PanelTab;
import com.mcadminpanel.client.widget.PanelList;
import com.mcadminpanel.data.ConfigEntryData;
import com.mcadminpanel.data.ModFileState;
import com.mcadminpanel.modconfig.ConfigIntrospector;
import com.mcadminpanel.network.C2SPayloads;
import com.mcadminpanel.popular.ModDefinitions;
import com.mcadminpanel.popular.ModDefinitions.CategoryDef;
import com.mcadminpanel.popular.ModDefinitions.EntryDef;
import com.mcadminpanel.popular.ModDefinitions.FileDef;
import com.mcadminpanel.popular.ModDefinitions.ModDef;
import com.mcadminpanel.popular.ModFileIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.config.ModConfig;
import org.jetbrains.annotations.Nullable;

/**
 * Settings of every mod in one place: Forge configs of all installed mods (detected automatically), plus the own
 * config files (JSON / properties / ini / TOML) of the 100 most downloaded mods on Modrinth. Those files can be edited
 * locally, or on the server for mods that run there.
 */
public class ModConfigsTab extends PanelTab {
    private static final int LIST_WIDTH = 150;
    private static final int GREEN = 0xFF80E080;
    private static final int GRAY = 0xFFAAAAAA;
    private static final int NOTE = 0xFFE0C060;
    private static final int WARN = 0xFFFF8080;

    private enum ListMode {
        INSTALLED, POPULAR
    }

    private String modFilter = "";
    private String entryFilter = "";
    private ListMode listMode = ListMode.INSTALLED;
    @Nullable
    private String selectedMod;
    /** Per mod: true = edit the server's files, false = this PC. Missing = the mod's default. */
    private final Map<String, Boolean> scopeChoice = new HashMap<>();
    private final Map<String, List<ModFileState>> localFiles = new HashMap<>();

    private PanelList modList;
    private PanelList entryList;
    private int entryTextWidth = 200;
    private Map<String, List<ConfigEntryData>> byMod = Map.of();
    @Nullable
    private List<ConfigEntryData> lastServerList;
    @Nullable
    private List<ModFileState> lastServerFiles;

    @Override
    protected void build() {
        collect();

        EditBox search = add(new EditBox(font, x, y, LIST_WIDTH, 16, Component.translatable("mcadminpanel.search")));
        search.setHint(Component.translatable("mcadminpanel.configs.search_mods").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(modFilter);
        search.setResponder(v -> {
            modFilter = v;
            rebuildMods();
        });
        add(CycleButton.<ListMode>builder(m -> Component.translatable("mcadminpanel.configs.list." + m.name().toLowerCase(Locale.ROOT)))
                .withValues(ListMode.values()).withInitialValue(listMode).displayOnlyValue()
                .withTooltip(m -> Tooltip.create(Component.translatable("mcadminpanel.configs.list.tooltip")))
                .create(x, y + 20, LIST_WIDTH, 18, Component.translatable("mcadminpanel.configs.list"), (b, v) -> {
                    listMode = v;
                    rebuildMods();
                }));
        modList = add(new PanelList(mc, x, y + 42, LIST_WIDTH, h - 42));

        int rx = x + LIST_WIDTH + 8;
        int rw = w - LIST_WIDTH - 8;
        entryTextWidth = Math.max(60, rw - 20);
        EditBox entrySearch = add(new EditBox(font, rx, y, Math.max(80, rw - 2 * 82 - 4), 16, Component.translatable("mcadminpanel.search")));
        entrySearch.setHint(Component.translatable("mcadminpanel.configs.search_entries").withStyle(ChatFormatting.DARK_GRAY));
        entrySearch.setValue(entryFilter);
        entrySearch.setResponder(v -> {
            entryFilter = v;
            rebuildEntries();
        });
        add(Button.builder(Component.translatable("mcadminpanel.configs.reload"), b -> reloadAll())
                .bounds(rx + rw - 164, y - 1, 80, 18)
                .tooltip(Tooltip.create(Component.translatable("mcadminpanel.configs.reload.tooltip"))).build());
        add(Button.builder(Component.translatable("mcadminpanel.configs.open_folder"), b -> openFolder(JsonSources.userDir(ConfigOverlays.FOLDER).getParent()))
                .bounds(rx + rw - 82, y - 1, 82, 18)
                .tooltip(Tooltip.create(Component.translatable("mcadminpanel.configs.open_folder.tooltip"))).build());

        entryList = add(new PanelList(mc, rx, y + 22, rw, h - 22));
        rebuildMods();
        rebuildEntries();
    }

    private void reloadAll() {
        ConfigOverlays.reload();
        ModDefinitions.reload();
        localFiles.clear();
        ClientState.request(C2SPayloads.RequestKind.SERVER_CONFIGS);
        ClientState.request(C2SPayloads.RequestKind.MOD_FILES);
        collect();
        rebuildMods();
        rebuildEntries();
    }

    private void openLink(String url) {
        mc.setScreen(new ConfirmLinkScreen(yes -> {
            if (yes) Util.getPlatform().openUri(url);
            mc.setScreen(screen);
        }, url, true));
    }

    private void openFolder(Path dir) {
        try {
            Files.createDirectories(dir);
            Util.getPlatform().openFile(dir.toFile());
        } catch (IOException e) {
            McAdminPanel.LOGGER.warn("Could not open {}: {}", dir, e.toString());
        }
    }

    // ---------------------------------------------------------------- data

    private void collect() {
        List<ConfigEntryData> all = new ArrayList<>();
        all.addAll(ConfigIntrospector.collect(ModConfig.Type.CLIENT));
        all.addAll(ConfigIntrospector.collect(ModConfig.Type.COMMON));
        List<ConfigEntryData> server = ClientState.serverConfigs();
        lastServerList = server;
        lastServerFiles = ClientState.serverModFiles();
        if (server != null) {
            boolean editable = ClientState.serverConfigsEditable() && ClientState.canUseSensitive();
            for (ConfigEntryData e : server) {
                boolean own = e.modId().equals(com.mcadminpanel.McAdminPanel.MODID);
                all.add(editable && !own ? e : e.readOnly());
            }
        } else {
            // no mod on the server: show the synced copy, but it cannot be changed from here
            for (ConfigEntryData e : ConfigIntrospector.collect(ModConfig.Type.SERVER)) all.add(e.readOnly());
        }
        Map<String, List<ConfigEntryData>> map = new TreeMap<>();
        for (ConfigEntryData e : all) map.computeIfAbsent(e.modId(), k -> new ArrayList<>()).add(e);
        byMod = map;
    }

    /** The definition of a popular mod, looked up by any of its mod ids. */
    @Nullable
    private static ModDef defOf(String modId) {
        for (ModDef d : ModDefinitions.all()) {
            if (d.ids().contains(modId)) return d;
        }
        return null;
    }

    private Component modName(String modId) {
        Component overlayName = ConfigOverlays.get(modId).map(o -> o.name).orElse(null);
        if (overlayName != null) return overlayName;
        ModDef def = defOf(modId);
        Component defName = def == null ? null : L10n.of(def.name());
        if (defName != null) return defName;
        return ModList.get().getModContainerById(modId)
                .map(c -> (Component) Component.literal(c.getModInfo().getDisplayName()))
                .orElse(Component.literal(modId));
    }

    /** Connected to a dedicated (or LAN) server that has this mod, so its files can be edited remotely. */
    private boolean remoteServer() {
        return !mc.hasSingleplayerServer() && ClientState.serverHasMod();
    }

    private boolean canUseServer(ModDef def) {
        return def.side().onServer() && !def.library() && remoteServer();
    }

    private boolean usesServer(ModDef def) {
        return canUseServer(def) && scopeChoice.getOrDefault(def.id(), def.side() == ModDefinitions.Side.SERVER);
    }

    private List<ModFileState> localFiles(ModDef def) {
        return localFiles.computeIfAbsent(def.id(), id -> ModFileIO.read(def));
    }

    @Nullable
    private List<ModFileState> serverFiles(ModDef def) {
        List<ModFileState> all = ClientState.serverModFiles();
        if (all == null) return null;
        List<ModFileState> out = new ArrayList<>();
        for (ModFileState s : all) {
            if (s.modId().equals(def.id())) out.add(s);
        }
        return out;
    }

    private String serverVersion(ModDef def) {
        List<ModFileState> files = serverFiles(def);
        if (files == null) return "";
        for (ModFileState s : files) {
            if (s.installed()) return s.modVersion();
        }
        return "";
    }

    private boolean installedHere(ModDef def) {
        return !ModFileIO.installedVersion(def).isEmpty();
    }

    private boolean installedOnServer(ModDef def) {
        return remoteServer() && def.side().onServer() && !serverVersion(def).isEmpty();
    }

    // ---------------------------------------------------------------- left list

    private void rebuildMods() {
        String f = modFilter.toLowerCase(Locale.ROOT).trim();
        List<String> ids = new ArrayList<>();
        if (listMode == ListMode.POPULAR) {
            for (ModDef d : ModDefinitions.all()) ids.add(ModFileIO.installedId(d));
        } else {
            Set<String> set = new LinkedHashSet<>(byMod.keySet());
            for (ModDef d : ModDefinitions.all()) {
                if (d.library()) continue;
                if (installedHere(d) || installedOnServer(d)) set.add(ModFileIO.installedId(d));
            }
            ids.addAll(set);
            ids.sort(Comparator.comparing(id -> modName(id).getString().toLowerCase(Locale.ROOT)));
        }
        List<PanelList.Row> rows = new ArrayList<>();
        for (String id : ids) {
            Component name = modName(id);
            if (!f.isEmpty() && !id.contains(f) && !name.getString().toLowerCase(Locale.ROOT).contains(f)) continue;
            ModDef def = defOf(id);
            MutableComponent label = Component.empty();
            if (def != null && listMode == ListMode.POPULAR) {
                boolean on = installedHere(def) || installedOnServer(def);
                label.append(Component.literal(def.rank() + ". ").withStyle(ChatFormatting.DARK_GRAY));
                label.append(Component.literal(on ? "● " : "○ ").withStyle(on ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
                label.append(name.copy().withStyle(on ? ChatFormatting.WHITE : ChatFormatting.GRAY));
            } else {
                boolean friendly = ConfigOverlays.get(id).isPresent() || def != null && !def.entries().isEmpty();
                if (friendly) label.append(Component.literal("✦ ").withStyle(ChatFormatting.AQUA));
                label.append(name);
            }
            rows.add(new PanelList.ButtonRow(label, () -> id.equals(selectedMod), () -> {
                selectedMod = id;
                rebuildEntries();
            }));
        }
        if (rows.isEmpty()) rows.add(new PanelList.TextRow(font, Component.translatable("mcadminpanel.no_results"), GRAY));
        modList.setRows(rows);
    }

    // ---------------------------------------------------------------- right list

    /** A line of already-wrapped text. */
    private static final class LineRow extends PanelList.Row {
        private final Font font;
        private final FormattedCharSequence text;
        private final int color;

        LineRow(Font font, FormattedCharSequence text, int color) {
            this.font = font;
            this.text = text;
            this.color = color;
        }

        @Override
        public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                           boolean hovering, float partialTick) {
            g.drawString(font, text, left + 2, top + (height - 8) / 2, color);
        }
    }

    private void wrap(List<PanelList.Row> rows, Component text, int color) {
        for (FormattedCharSequence line : font.split(text, entryTextWidth)) rows.add(new LineRow(font, line, color));
    }

    private void rebuildEntries() {
        List<PanelList.Row> rows = new ArrayList<>();
        String id = selectedMod;
        if (id == null) {
            wrap(rows, Component.translatable("mcadminpanel.configs.select"), GRAY);
            entryList.setRows(rows);
            return;
        }
        ModDef def = defOf(id);
        Optional<ModContainer> container = ModList.get().getModContainerById(id).map(c -> (ModContainer) c);
        boolean server = def != null && usesServer(def);

        MutableComponent title = Component.empty();
        if (def != null) title.append("#" + def.rank() + "  ");
        rows.add(new PanelList.HeaderRow(font, title.append(modName(id))));
        if (def != null) addPopularInfo(rows, def, container.orElse(null), server);
        else rows.add(actionsRow(null, container.orElse(null), false));

        int before = rows.size();
        addSpecEntries(rows, id, def);
        boolean files = def != null && addFileSections(rows, def, container.isPresent(), server);
        if (rows.size() == before && !files && (def == null || !def.library())) {
            wrap(rows, Component.translatable("mcadminpanel.configs.no_settings"), GRAY);
        }
        entryList.setRows(rows);
    }

    private void addPopularInfo(List<PanelList.Row> rows, ModDef def, @Nullable ModContainer container, boolean server) {
        Component summary = L10n.of(def.summary());
        if (summary != null) wrap(rows, summary, GRAY);
        if (container != null) {
            wrap(rows, Component.translatable("mcadminpanel.popular.installed_here",
                    container.getModInfo().getVersion().toString()), GREEN);
        } else {
            wrap(rows, Component.translatable("mcadminpanel.popular.not_installed_here"), GRAY);
        }
        if (remoteServer() && def.side().onServer() && !def.library() && ClientState.serverModFiles() != null) {
            String sv = serverVersion(def);
            wrap(rows, sv.isEmpty() ? Component.translatable("mcadminpanel.popular.not_installed_server")
                    : Component.translatable("mcadminpanel.popular.installed_server", sv), sv.isEmpty() ? GRAY : GREEN);
        }
        rows.add(actionsRow(def, container, server));
        if (canUseServer(def)) {
            CycleButton<Boolean> scope = CycleButton.<Boolean>builder(v -> Component.translatable(
                            v ? "mcadminpanel.popular.scope.server" : "mcadminpanel.popular.scope.local"))
                    .withValues(Boolean.FALSE, Boolean.TRUE).withInitialValue(server).displayOnlyValue()
                    .create(0, 0, 110, 18, Component.translatable("mcadminpanel.popular.scope"), (b, v) -> {
                        scopeChoice.put(def.id(), v);
                        rebuildEntries();
                    });
            rows.add(new PanelList.WidgetRow(font, Component.translatable("mcadminpanel.popular.scope"),
                    tooltip(font, List.of(Component.translatable("mcadminpanel.popular.scope.tooltip"))), scope));
        }
        Component note = L10n.of(def.note());
        if (note != null) wrap(rows, note, NOTE);
        if (def.library()) wrap(rows, Component.translatable("mcadminpanel.popular.library"), GRAY);
        else if (container == null && !installedOnServer(def)) {
            wrap(rows, Component.translatable("mcadminpanel.popular.get_it"), GRAY);
        }
    }

    private PanelList.Row actionsRow(@Nullable ModDef def, @Nullable ModContainer container, boolean server) {
        List<AbstractWidget> buttons = new ArrayList<>();
        if (def != null) {
            buttons.add(Button.builder(Component.literal("Modrinth"), b -> openLink(def.modrinthUrl()))
                    .size(60, 18).tooltip(Tooltip.create(Component.literal(def.modrinthUrl()))).build());
        }
        if (container != null) {
            Optional<ConfigScreenHandler.ConfigScreenFactory> factory =
                    container.getCustomExtension(ConfigScreenHandler.ConfigScreenFactory.class);
            if (factory.isPresent()) {
                buttons.add(Button.builder(Component.translatable("mcadminpanel.popular.mod_screen"), b -> {
                    Screen s = factory.get().screenFunction().apply(mc, screen);
                    if (s != null) mc.setScreen(s);
                }).size(90, 18).tooltip(Tooltip.create(Component.translatable("mcadminpanel.popular.mod_screen.tooltip"))).build());
            }
        }
        if (def != null && !server && container != null) {
            List<FileDef> files = ModFileIO.filesFor(def);
            Path file = files.isEmpty() ? null : ModFileIO.safePath(ModFileIO.resolve(files.get(0)));
            if (file != null) {
                buttons.add(Button.builder(Component.translatable("mcadminpanel.popular.open_file"), b -> openFolder(file.getParent()))
                        .size(60, 18).tooltip(Tooltip.create(Component.translatable("mcadminpanel.popular.open_file.tooltip"))).build());
            }
        }
        return new PanelList.WidgetRow(font, Component.empty(), null, buttons.toArray(AbstractWidget[]::new));
    }

    // ---------------------------------------------------------------- NeoForge configs

    private record Group(String key, Component title, int order) {
    }

    private boolean matchesFilter(ConfigEntryData e, Component label) {
        String f = entryFilter.toLowerCase(Locale.ROOT).trim();
        return f.isEmpty() || e.dottedPath().toLowerCase(Locale.ROOT).contains(f)
                || label.getString().toLowerCase(Locale.ROOT).contains(f);
    }

    private void addSpecEntries(List<PanelList.Row> rows, String modId, @Nullable ModDef def) {
        List<ConfigEntryData> entries = byMod.get(modId);
        if (entries == null || entries.isEmpty()) return;
        ConfigOverlays.ModOverlay overlay = ConfigOverlays.get(modId).orElse(null);
        Map<Group, List<ConfigEntryData>> groups = new LinkedHashMap<>();
        Map<String, Group> groupByKey = new LinkedHashMap<>();
        for (ConfigEntryData e : entries) {
            ConfigOverlays.EntryInfo info = overlay == null ? null : overlay.entries.get(e.dottedPath());
            if (info != null && info.hidden()) continue;
            EntryDef d = def == null ? null : def.entry(e.path());
            if (d != null && d.hidden()) continue;
            Component label = specLabel(e, info, d);
            if (!matchesFilter(e, label)) continue;
            groups.computeIfAbsent(specGroup(e, info, overlay, d, def, groupByKey), k -> new ArrayList<>()).add(e);
        }
        List<Group> ordered = new ArrayList<>(groups.keySet());
        ordered.sort(Comparator.comparingInt(Group::order));
        for (Group g : ordered) {
            rows.add(new PanelList.HeaderRow(font, g.title()));
            List<ConfigEntryData> list = groups.get(g);
            list.sort(Comparator.comparingInt(e -> specOrder(e, overlay, def)));
            for (ConfigEntryData e : list) {
                ConfigOverlays.EntryInfo info = overlay == null ? null : overlay.entries.get(e.dottedPath());
                EntryDef d = def == null ? null : def.entry(e.path());
                rows.add(entryRow(e, specLabel(e, info, d), specTooltip(e, info, d), true, e.editable(),
                        v -> applySpec(e, v)));
            }
        }
    }

    private static int specOrder(ConfigEntryData e, @Nullable ConfigOverlays.ModOverlay overlay, @Nullable ModDef def) {
        ConfigOverlays.EntryInfo i = overlay == null ? null : overlay.entries.get(e.dottedPath());
        if (i != null) return i.order();
        EntryDef d = def == null ? null : def.entry(e.path());
        return d == null ? Integer.MAX_VALUE : d.order();
    }

    private Group specGroup(ConfigEntryData e, @Nullable ConfigOverlays.EntryInfo info,
                            @Nullable ConfigOverlays.ModOverlay overlay, @Nullable EntryDef d, @Nullable ModDef def,
                            Map<String, Group> cache) {
        if (info != null && info.category() != null && overlay != null && overlay.categories.containsKey(info.category())) {
            ConfigOverlays.Category c = overlay.categories.get(info.category());
            return cache.computeIfAbsent("cat:" + c.id(), k -> new Group(k, c.name(), c.order()));
        }
        if (d != null && d.category() != null && def != null) {
            for (int i = 0; i < def.categories().size(); i++) {
                CategoryDef c = def.categories().get(i);
                if (!c.id().equals(d.category())) continue;
                int order = i;
                return cache.computeIfAbsent("def:" + c.id(),
                        k -> new Group(k, L10n.orElse(c.name(), Component.literal(c.id())), order));
            }
        }
        String section = e.path().size() > 1 ? String.join(".", e.path().subList(0, e.path().size() - 1)) : "";
        String key = e.type() + ":" + e.fileName() + ":" + section;
        int typeOrder = switch (e.type()) {
            case "SERVER" -> 1000;
            case "COMMON" -> 2000;
            case "CLIENT" -> 3000;
            default -> 4000;
        };
        Component title = Component.translatable("mcadminpanel.configs.type." + e.type().toLowerCase(Locale.ROOT))
                .append(section.isEmpty() ? Component.empty() : Component.literal(" › " + section));
        return cache.computeIfAbsent(key, k -> new Group(k, title, typeOrder + cache.size()));
    }

    private static Component specLabel(ConfigEntryData e, @Nullable ConfigOverlays.EntryInfo info, @Nullable EntryDef d) {
        if (info != null && info.label() != null) return info.label();
        Component c = d == null ? null : L10n.of(d.label());
        if (c != null) return c;
        Component tr = L10n.ifExists(e.translationKey());
        if (tr != null) return tr;
        return Component.literal(humanize(e.path().get(e.path().size() - 1)));
    }

    private List<Component> specTooltip(ConfigEntryData e, @Nullable ConfigOverlays.EntryInfo info, @Nullable EntryDef d) {
        List<Component> tip = new ArrayList<>();
        tip.add(specLabel(e, info, d).copy().withStyle(ChatFormatting.YELLOW));
        Component desc = info != null ? info.description() : null;
        if (desc == null && d != null) desc = L10n.of(d.description());
        if (desc == null) desc = L10n.ifExists(e.translationKey() + ".tooltip");
        if (desc != null) tip.add(desc);
        else if (!e.comment().isBlank()) tip.add(Component.literal(e.comment()).withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal(e.dottedPath() + "  (" + e.fileName() + ")").withStyle(ChatFormatting.DARK_GRAY));
        addValueInfo(tip, e, true);
        String rec = info != null && info.recommended() != null ? info.recommended() : d != null ? d.recommended() : null;
        if (rec != null) tip.add(Component.translatable("mcadminpanel.configs.recommended", rec).withStyle(ChatFormatting.AQUA));
        if (!e.restart().equals("NONE")) {
            tip.add(Component.translatable("mcadminpanel.configs.restart." + e.restart().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.RED));
        }
        if (!e.editable()) tip.add(Component.translatable("mcadminpanel.configs.readonly").withStyle(ChatFormatting.RED));
        return tip;
    }

    private void applySpec(ConfigEntryData e, String value) {
        if (!e.editable()) return;
        if (e.type().equals(ModConfig.Type.SERVER.name())) {
            ClientState.send(new C2SPayloads.SetServerConfig(e.fileName(), e.path(), value));
            return;
        }
        ConfigIntrospector.ApplyResult result = ConfigIntrospector.apply(e.fileName(), e.path(), value, null);
        ClientState.setStatus(result.message(), result.ok());
        collect();
        rebuildEntries();
    }

    // ---------------------------------------------------------------- mod files

    /** Adds the sections for the mod's own config files. Returns true if anything was shown. */
    private boolean addFileSections(List<PanelList.Row> rows, ModDef def, boolean installedLocally, boolean server) {
        if (def.library()) return false;
        boolean installed = server ? !serverVersion(def).isEmpty() : installedLocally;
        if (!installed) return false;
        List<ModFileState> files = server ? serverFiles(def) : localFiles(def);
        if (files == null) {
            rows.add(new PanelList.TextRow(font, Component.translatable("mcadminpanel.loading"), GRAY));
            return true;
        }
        if (files.isEmpty()) return false;
        boolean editable = true;
        if (server && !ClientState.serverModFilesEditable()) {
            wrap(rows, Component.translatable("mcadminpanel.popular.error.disabled"), WARN);
            editable = false;
        } else if (server && !ClientState.canUseSensitive()) {
            wrap(rows, Component.translatable("mcadminpanel.popular.need_sensitive"), WARN);
            editable = false;
        }
        for (ModFileState state : files) {
            FileDef fileDef = ModFileIO.fileFor(def, state.fileName());
            rows.add(new PanelList.HeaderRow(font, Component.translatable("mcadminpanel.popular.file", state.fileName())
                    .withStyle(ChatFormatting.GRAY)));
            if (!state.exists()) {
                wrap(rows, Component.translatable("mcadminpanel.popular.file_missing"), GRAY);
                continue;
            }
            if (state.entries().isEmpty()) {
                wrap(rows, Component.translatable("mcadminpanel.popular.file_empty"), GRAY);
                continue;
            }
            if (fileDef != null && fileDef.reloadCommand() != null) {
                String cmd = fileDef.reloadCommand();
                Button run = Button.builder(Component.translatable("mcadminpanel.popular.run"), b -> CommandRunner.run(cmd))
                        .size(60, 18).build();
                rows.add(new PanelList.WidgetRow(font, Component.translatable("mcadminpanel.popular.reload_command", "/" + cmd),
                        tooltip(font, List.of(Component.translatable("mcadminpanel.popular.reload_command.tooltip"))), run));
            } else if (fileDef == null || fileDef.restart()) {
                wrap(rows, Component.translatable(server ? "mcadminpanel.popular.restart_server"
                        : "mcadminpanel.popular.restart_game"), NOTE);
            }
            addFileEntries(rows, def, state, editable, server);
        }
        return true;
    }

    private void addFileEntries(List<PanelList.Row> rows, ModDef def, ModFileState state, boolean editable, boolean server) {
        Map<String, Integer> catOrder = new HashMap<>();
        Map<String, Component> catName = new HashMap<>();
        for (int i = 0; i < def.categories().size(); i++) {
            CategoryDef c = def.categories().get(i);
            catOrder.put(c.id(), i);
            catName.put(c.id(), L10n.orElse(c.name(), Component.literal(c.id())));
        }
        Map<String, Group> groups = new HashMap<>();
        Map<Group, List<ConfigEntryData>> byGroup = new LinkedHashMap<>();
        for (ConfigEntryData e : state.entries()) {
            EntryDef info = def.entry(e.path());
            if (info != null && info.hidden()) continue;
            if (!matchesFilter(e, fileLabel(e, info))) continue;
            Group g;
            if (info != null && info.category() != null && catOrder.containsKey(info.category())) {
                String cid = info.category();
                g = groups.computeIfAbsent("cat:" + cid, k -> new Group(k, catName.get(cid), catOrder.get(cid)));
            } else if (!def.categories().isEmpty() || e.path().size() < 2) {
                g = groups.computeIfAbsent("other", k -> new Group(k, Component.translatable(def.categories().isEmpty()
                        ? "mcadminpanel.popular.group.settings" : "mcadminpanel.popular.group.other"), 10_000));
            } else {
                String section = String.join(".", e.path().subList(0, e.path().size() - 1));
                g = groups.computeIfAbsent("sec:" + section, k -> new Group(k, Component.literal(section), 1000 + groups.size()));
            }
            byGroup.computeIfAbsent(g, k -> new ArrayList<>()).add(e);
        }
        List<Group> ordered = new ArrayList<>(byGroup.keySet());
        ordered.sort(Comparator.comparingInt(Group::order));
        for (Group g : ordered) {
            rows.add(new PanelList.HeaderRow(font, g.title()));
            List<ConfigEntryData> list = byGroup.get(g);
            list.sort(Comparator.comparingInt((ConfigEntryData e) -> {
                EntryDef i = def.entry(e.path());
                return i == null ? Integer.MAX_VALUE : i.order();
            }));
            for (ConfigEntryData e : list) {
                EntryDef info = def.entry(e.path());
                boolean knownDefault = !"FILE".equals(e.type()) || info != null && info.defaultValue() != null;
                boolean ok = editable && e.editable();
                rows.add(entryRow(e, fileLabel(e, info), fileTooltip(e, info, ok, knownDefault), knownDefault, ok,
                        v -> applyFile(def, e, v, server)));
            }
        }
        if (byGroup.isEmpty()) rows.add(new PanelList.TextRow(font, Component.translatable("mcadminpanel.no_results"), GRAY));
    }

    private static Component fileLabel(ConfigEntryData e, @Nullable EntryDef info) {
        Component c = info == null ? null : L10n.of(info.label());
        if (c != null) return c;
        Component tr = L10n.ifExists(e.translationKey());
        if (tr != null) return tr;
        return Component.literal(humanize(e.path().get(e.path().size() - 1)));
    }

    private List<Component> fileTooltip(ConfigEntryData e, @Nullable EntryDef info, boolean editable, boolean knownDefault) {
        List<Component> tip = new ArrayList<>();
        tip.add(fileLabel(e, info).copy().withStyle(ChatFormatting.YELLOW));
        Component desc = info == null ? null : L10n.of(info.description());
        if (desc != null) tip.add(desc);
        tip.add(Component.literal(e.dottedPath() + "  (config/" + e.fileName() + ")").withStyle(ChatFormatting.DARK_GRAY));
        addValueInfo(tip, e, knownDefault);
        if (info != null && info.recommended() != null) {
            tip.add(Component.translatable("mcadminpanel.configs.recommended", info.recommended()).withStyle(ChatFormatting.AQUA));
        }
        if (!editable) tip.add(Component.translatable("mcadminpanel.configs.readonly").withStyle(ChatFormatting.RED));
        return tip;
    }

    private void applyFile(ModDef def, ConfigEntryData e, String value, boolean server) {
        if (server) {
            ClientState.send(new C2SPayloads.SetModFile(def.id(), e.fileName(), e.path(), value));
            return;
        }
        ConfigIntrospector.ApplyResult result = ModFileIO.apply(def, e.fileName(), e.path(), value);
        ClientState.setStatus(result.message(), result.ok());
        localFiles.remove(def.id());
        rebuildEntries();
    }

    // ---------------------------------------------------------------- shared

    private static void addValueInfo(List<Component> tip, ConfigEntryData e, boolean knownDefault) {
        if (!e.min().isEmpty() || !e.max().isEmpty()) {
            tip.add(Component.translatable("mcadminpanel.configs.range", e.min().isEmpty() ? "-" : e.min(),
                    e.max().isEmpty() ? "-" : e.max()).withStyle(ChatFormatting.GRAY));
        }
        if (!e.enumValues().isEmpty()) {
            tip.add(Component.translatable("mcadminpanel.configs.values", String.join(", ", e.enumValues())).withStyle(ChatFormatting.GRAY));
        }
        if (knownDefault) tip.add(Component.translatable("mcadminpanel.default", e.defaultValue()).withStyle(ChatFormatting.GRAY));
    }

    /** "maxEntityCount" / "max_entity_count" / "mixin.ai" → "Max entity count" / "Mixin ai". */
    private static String humanize(String key) {
        String s = key.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replace('_', ' ').replace('-', ' ').replace('.', ' ')
                .toLowerCase(Locale.ROOT).trim();
        return s.isEmpty() ? key : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private PanelList.Row entryRow(ConfigEntryData e, Component label, List<Component> tip, boolean knownDefault,
                                   boolean editable, Consumer<String> apply) {
        if (knownDefault && e.isModified()) label = label.copy().withStyle(ChatFormatting.GOLD);
        List<AbstractWidget> widgets = new ArrayList<>();
        if (knownDefault) {
            Button reset = Button.builder(Component.literal("↺"), b -> apply.accept(e.defaultValue())).size(18, 18)
                    .tooltip(Tooltip.create(Component.translatable("mcadminpanel.reset_default"))).build();
            reset.active = editable && e.isModified();
            widgets.add(reset);
        }
        switch (e.kind()) {
            case BOOL -> {
                CycleButton<Boolean> b = CycleButton.onOffBuilder(Boolean.parseBoolean(e.value())).displayOnlyValue()
                        .create(0, 0, 50, 18, label, (btn, v) -> apply.accept(String.valueOf(v)));
                b.active = editable;
                widgets.add(b);
            }
            case ENUM -> {
                int widest = 0;
                for (String v : e.enumValues()) widest = Math.max(widest, font.width(v));
                CycleButton<String> b = CycleButton.<String>builder(Component::literal).withValues(e.enumValues())
                        .withInitialValue(e.value()).displayOnlyValue()
                        .create(0, 0, Math.min(140, Math.max(70, widest + 12)), 18, label, (btn, v) -> apply.accept(v));
                b.active = editable;
                widgets.add(b);
            }
            default -> {
                boolean wide = e.kind() == ConfigEntryData.Kind.STRING || e.kind() == ConfigEntryData.Kind.LIST
                        || e.kind() == ConfigEntryData.Kind.OTHER;
                EditBox box = new EditBox(font, 0, 0, wide ? 130 : 70, 16, label);
                box.setMaxLength(32767);
                box.setValue(e.value());
                box.moveCursorToStart();
                box.setEditable(editable);
                if (e.kind() == ConfigEntryData.Kind.LIST) {
                    box.setTooltip(Tooltip.create(Component.translatable("mcadminpanel.configs.list_hint")));
                }
                Button ok = Button.builder(Component.literal("✔"), b -> apply.accept(box.getValue())).size(18, 18)
                        .tooltip(Tooltip.create(Component.translatable("mcadminpanel.apply"))).build();
                ok.active = editable;
                widgets.add(box);
                widgets.add(ok);
            }
        }
        return new PanelList.WidgetRow(font, label, tooltip(font, tip), widgets.toArray(AbstractWidget[]::new));
    }

    @Override
    public void onDataChanged() {
        if (ClientState.serverConfigs() != lastServerList || ClientState.serverModFiles() != lastServerFiles) {
            collect();
            rebuildMods();
            rebuildEntries();
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }
}
