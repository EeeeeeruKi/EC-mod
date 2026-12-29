package com.mcadminpanel.client.screen;

import com.mcadminpanel.client.compat.Btn;
import com.mcadminpanel.Txt;
import com.mcadminpanel.client.ClientState;
import com.mcadminpanel.client.ShortcutRegistry;
import com.mcadminpanel.client.screen.tab.CommandsTab;
import com.mcadminpanel.client.screen.tab.GameRulesTab;
import com.mcadminpanel.client.screen.tab.ModConfigsTab;
import com.mcadminpanel.client.screen.tab.PlayersTab;
import com.mcadminpanel.client.screen.tab.ShortcutsTab;
import com.mcadminpanel.config.ClientConfig;
import com.mcadminpanel.network.C2SPayloads;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import com.mcadminpanel.client.compat.GuiGraphics;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Widget;
import com.mcadminpanel.client.compat.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** The admin panel: a header with the quick bar and tab buttons, and the active tab below. */
public class AdminPanelScreen extends Screen {
    public enum Tab {
        PLAYERS("players", PlayersTab::new, true),
        GAMERULES("gamerules", GameRulesTab::new, true),
        MOD_CONFIGS("modconfigs", ModConfigsTab::new, false),
        COMMANDS("commands", CommandsTab::new, false),
        SHORTCUTS("shortcuts", ShortcutsTab::new, false);

        private final String id;
        private final Supplier<PanelTab> factory;
        private final boolean needsServerMod;

        Tab(String id, Supplier<PanelTab> factory, boolean needsServerMod) {
            this.id = id;
            this.factory = factory;
            this.needsServerMod = needsServerMod;
        }

        public String id() {
            return id;
        }

        public Component title() {
            return Txt.translatable("mcadminpanel.tab." + id);
        }
    }

    private static final Map<Tab, PanelTab> TABS = new EnumMap<>(Tab.class);
    private static Tab lastTab = Tab.PLAYERS;

    private static final int MARGIN = 6;
    private static final int QUICKBAR_Y = 17;
    private static final int TABS_Y = 37;
    private static final int CONTENT_Y = 60;

    private Tab current;
    private Optional<UUID> focus = Optional.empty();
    private boolean confirmOpen;

    public AdminPanelScreen(Tab tab) {
        super(Txt.translatable("mcadminpanel.title"));
        this.current = tab;
    }

    /** Opens the panel (or switches tab if already open). {@code tab == null} reopens the last tab. */
    public static void open(@Nullable Tab tab) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientState.canUsePanel()) {
            ClientState.setStatus(Txt.translatable("mcadminpanel.error.no_permission"), false);
            return;
        }
        Tab t = tab != null ? tab : lastTab;
        if (mc.screen instanceof AdminPanelScreen s) {
            s.switchTab(t);
        } else {
            mc.setScreen(new AdminPanelScreen(t));
        }
    }

    public static void clearSessionState() {
        TABS.clear();
    }

    private static PanelTab tab(Tab t) {
        return TABS.computeIfAbsent(t, k -> k.factory.get());
    }

    public void switchTab(Tab t) {
        current = t;
        lastTab = t;
        rebuild();
    }

    public void rebuild() {
        clearWidgets();
        setFocused(null);
        init();
    }

    @Nullable
    private List<FormattedCharSequence> pendingTooltip;

    /** Shows a tooltip on top of everything at the end of this frame. */
    public void setTooltipForNextRenderPass(List<FormattedCharSequence> tooltip) {
        pendingTooltip = tooltip;
    }

    public void renderItemTooltip(PoseStack pose, ItemStack stack, int x, int y) {
        renderTooltip(pose, stack, x, y);
    }

    <T extends GuiEventListener & Widget & NarratableEntry> T addTabWidget(T widget) {
        return addRenderableWidget(widget);
    }

    @Override
    protected void init() {
        onAdded();
        // quick bar
        int qx = MARGIN;
        for (String id : ClientConfig.QUICK_BAR.get()) {
            ShortcutRegistry.Shortcut s = ShortcutRegistry.get(String.valueOf(id));
            if (s == null) continue;
            Component label = s.label().get();
            int bw = Math.min(100, font.width(label) + 10);
            if (qx + bw > width - 30) break;
            addRenderableWidget(Btn.builder(label, b -> s.run()).bounds(qx, QUICKBAR_Y, bw, 16)
                    .tooltip(Tooltip.create(Txt.translatable("mcadminpanel.quickbar.tooltip",
                            s.key().getTranslatedKeyMessage())))
                    .build());
            qx += bw + 2;
        }
        addRenderableWidget(Btn.builder(Txt.literal("×"), b -> onClose())
                .bounds(width - MARGIN - 16, 4, 16, 16).build());

        // tab buttons
        int tabCount = Tab.values().length;
        int tw = Math.min(110, (width - MARGIN * 2 - (tabCount - 1) * 2) / tabCount);
        int tx = MARGIN;
        for (Tab t : Tab.values()) {
            Button b = Btn.builder(t.title(), btn -> switchTab(t)).bounds(tx, TABS_Y, tw, 20).build();
            b.active = t != current;
            addRenderableWidget(b);
            tx += tw + 2;
        }

        if (tabActive()) {
            tab(current).init(this, MARGIN, CONTENT_Y, width - MARGIN * 2, height - CONTENT_Y - 16);
        }
    }

    private boolean addedOnce;

    /** 1.18.2 has no Screen.added(): run once per time the screen is shown, from init(). */
    private void onAdded() {
        if (addedOnce) return;
        addedOnce = true;
        if (confirmOpen) {
            confirmOpen = false;
            return;
        }
        ClientState.sendPanelState(true, focus);
        ClientState.request(C2SPayloads.RequestKind.PLAYERS);
        ClientState.request(C2SPayloads.RequestKind.GAMERULES);
        ClientState.request(C2SPayloads.RequestKind.SERVER_CONFIGS);
        ClientState.request(C2SPayloads.RequestKind.MOD_FILES);
    }

    @Override
    public void removed() {
        super.removed();
        addedOnce = false;
        if (!confirmOpen) ClientState.sendPanelState(false, Optional.empty());
    }

    public void setFocusPlayer(Optional<UUID> player) {
        if (!player.equals(focus)) {
            focus = player;
            ClientState.sendPanelState(true, focus);
        }
    }

    public boolean currentTabNeedsServerMod() {
        return current.needsServerMod;
    }

    /** Shows a yes/no dialog and comes back to the panel afterwards. */
    public void confirm(Component title, Component message, Runnable onYes) {
        if (!ClientConfig.CONFIRM_DANGEROUS.get()) {
            onYes.run();
            return;
        }
        confirmOpen = true;
        minecraft.setScreen(new ConfirmScreen(yes -> {
            confirmOpen = true;
            minecraft.setScreen(this);
            if (yes) onYes.run();
        }, title, message));
    }

    private boolean tabActive() {
        return !current.needsServerMod || ClientState.serverHasMod();
    }

    public void onDataChanged() {
        if (tabActive()) tab(current).onDataChanged();
    }

    @Override
    public void tick() {
        if (tabActive()) tab(current).tick();
    }

    @Override
    public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        pendingTooltip = null;
        GuiGraphics g = new GuiGraphics(pose);
        renderBackground(pose);
        super.render(pose, mouseX, mouseY, partialTick);
        g.drawString(font, title, MARGIN, 5, 0xFFFFFFFF);
        if (!tabActive()) {
            g.drawCenteredString(font, Txt.translatable("mcadminpanel.error.server_missing_mod"),
                    width / 2, CONTENT_Y + 20, 0xFFFF6060);
        } else {
            tab(current).render(g, mouseX, mouseY, partialTick);
        }
        Component status = ClientState.status();
        if (status != null) {
            int color = ClientState.statusOk() ? 0xFF80FF80 : 0xFFFF7070;
            g.drawString(font, font.substrByWidth(status, width - MARGIN * 2).getString(), MARGIN, height - 12, color);
        } else {
            g.drawString(font, Txt.translatable("mcadminpanel.footer.hint",
                    ShortcutRegistry.openPanel().key().getTranslatedKeyMessage()).withStyle(ChatFormatting.DARK_GRAY),
                    MARGIN, height - 12, 0xFF808080);
        }
        // 1.18.2 では CycleButton の説明が自動で出ない
        for (GuiEventListener child : children()) {
            if (child instanceof net.minecraft.client.gui.components.TooltipAccessor a && child.isMouseOver(mouseX, mouseY)
                    && !a.getTooltip().isEmpty()) {
                pendingTooltip = a.getTooltip();
            }
        }
        if (pendingTooltip != null) renderTooltip(pose, pendingTooltip, mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean typing = getFocused() instanceof EditBox || hasFocusedEditBox();
        if (!typing && ShortcutRegistry.openPanel().key().matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        // 1.18.2 の Screen は Tab をフォーカス移動に使うので、先に入力欄の補完へ渡す
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB && getFocused() != null
                && getFocused().keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private boolean hasFocusedEditBox() {
        GuiEventListener f = getFocused();
        while (f instanceof net.minecraft.client.gui.components.events.ContainerEventHandler c && c.getFocused() != null) {
            f = c.getFocused();
            if (f instanceof EditBox e && e.isFocused()) return true;
        }
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
