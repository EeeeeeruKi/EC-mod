//#file-if AFK
package com.eeeeeeruki.minecrafttweak.client.afk;

import com.eeeeeeruki.minecrafttweak.feature.world.AfkFeature;
import com.eeeeeeruki.minecrafttweak.network.AfkNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** AFKモードのクライアント側。操作を止める・復帰の入力を見る・表示・ほかの人の半透明の度合い。 */
public final class AfkClient {
    public static final KeyMapping KEY = new KeyMapping("key.minecrafttweak.afk",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.minecrafttweak");
    private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId(8000L);

    private static final class Entry {
        boolean away;
        int elapsed;
        int total;
        float opacity;
    }

    private static final Map<UUID, Entry> PLAYERS = new HashMap<>();
    private static final IntSet HELD = new IntOpenHashSet();
    private static int heldTicks;
    private static boolean stopSent;
    private static boolean suppressing;
    /** 最後に操作してからの tick（自動でAFKモードにするため）。 */
    private static int idleTicks;
    private static double lastMouseX;
    private static double lastMouseY;
    private static float lastYaw;
    private static float lastPitch;

    private AfkClient() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(KEY));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, AfkClient::onTick);
        NeoForge.EVENT_BUS.addListener(AfkClient::onKey);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, AfkClient::onMovement);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (InputEvent.InteractionKeyMappingTriggered e) -> {
            if (self() != null) {
                e.setSwingHand(false);
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (InputEvent.MouseScrollingEvent e) -> {
            if (self() != null) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderHandEvent e) -> {
            if (selfAway()) {
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Post e) -> drawHud(e.getGuiGraphics()));
        NeoForge.EVENT_BUS.addListener(AfkClient::onPause);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            PLAYERS.clear();
            resetHeld();
            suppressing = false;
            idleTicks = 0;
        });
        // 操作したら、自動でAFKモードにするまでの時間を数え直す（画面を開いているときの操作も数える）
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, (InputEvent.Key e) -> idleTicks = 0);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, (InputEvent.MouseButton.Pre e) -> idleTicks = 0);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, (InputEvent.MouseScrollingEvent e) -> idleTicks = 0);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, (ScreenEvent.KeyPressed.Pre e) -> idleTicks = 0);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, (ScreenEvent.CharacterTyped.Pre e) -> idleTicks = 0);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, (ScreenEvent.MouseScrolled.Pre e) -> idleTicks = 0);
    }

    // ---------------------------------------------------------------- 状態

    public static void onState(AfkNetwork.State s) {
        Minecraft mc = Minecraft.getInstance();
        boolean mine = mc.player != null && mc.player.getUUID().equals(s.player());
        Entry before = PLAYERS.get(s.player());
        if (s.state() == AfkNetwork.OFF) {
            PLAYERS.remove(s.player());
            if (mine && before != null) {
                resetHeld();
                if (before.away) {
                    mc.gui.getChat().addMessage(Component.translatable("minecrafttweak.afk.back", time(s.elapsed() / 20)).withStyle(ChatFormatting.GRAY));
                }
            }
            return;
        }
        Entry e = new Entry();
        e.away = s.state() == AfkNetwork.AWAY;
        e.elapsed = s.elapsed();
        e.total = Math.max(1, s.total());
        e.opacity = s.opacity() / 100f;
        PLAYERS.put(s.player(), e);
        if (!mine) {
            return;
        }
        if (before == null) {
            resetHeld();
            if (mc.screen instanceof AbstractContainerScreen<?>) {
                mc.player.closeContainer();
            }
        }
        if (e.away && (before == null || !before.away) && AfkFeature.get(AfkFeature.INSTANCE.notice, true)) {
            Component text = Component.translatable("minecrafttweak.afk.now");
            mc.gui.getChat().addMessage(text.copy().withStyle(ChatFormatting.YELLOW));
            SystemToast.addOrUpdate(mc.getToasts(), TOAST, Component.translatable("minecrafttweak.feature.afk"), text);
        }
    }

    private static Entry self() {
        Minecraft mc = Minecraft.getInstance();
        return PLAYERS.isEmpty() || mc.player == null ? null : PLAYERS.get(mc.player.getUUID());
    }

    public static boolean selfAway() {
        Entry e = self();
        return e != null && e.away;
    }

    /** クライアントのワールドの、AFK状態のプレイヤーか。 */
    public static boolean isAwayOnClient(Entity entity) {
        if (PLAYERS.isEmpty() || !(entity instanceof Player) || !entity.level().isClientSide) {
            return false;
        }
        Entry e = PLAYERS.get(entity.getUUID());
        return e != null && e.away;
    }

    /** どれくらい見えるか（1 = ふつう）。 */
    static float opacity(Entity entity) {
        if (PLAYERS.isEmpty() || !(entity instanceof Player)) {
            return 1f;
        }
        Entry e = PLAYERS.get(entity.getUUID());
        if (e == null) {
            return 1f;
        }
        return e.away ? e.opacity : 1f - (1f - e.opacity) * Math.min(1f, (float) e.elapsed / e.total);
    }

    private static void send(boolean start) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null && mc.getConnection().hasChannel(AfkNetwork.Request.TYPE)) {
            PacketDistributor.sendToServer(new AfkNetwork.Request(start));
        } else if (mc.player != null) {
            mc.player.displayClientMessage(Component.translatable("minecrafttweak.afk.no_server"), true);
        }
    }

    // ---------------------------------------------------------------- 入力

    private static void onTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        if (!mc.isPaused()) {
            for (Entry e : PLAYERS.values()) {
                e.elapsed++;
            }
        }
        Entry me = self();
        while (KEY.consumeClick()) {
            if (mc.screen == null && AfkFeature.on()) {
                send(me == null);
            }
        }
        if (me == null) {
            if (suppressing) {
                suppressing = false;
                KeyMapping.setAll(); // 押したままのキーを、すぐ効くように戻す
            }
            autoStart(mc);
            return;
        }
        idleTicks = 0;
        suppressing = true;
        if (mc.screen != null) {
            resetHeld();
            return;
        }
        for (KeyMapping key : mc.options.keyMappings) {
            if (!allowed(mc.options, key)) {
                key.setDown(false);
                while (key.consumeClick()) {
                    // 押したことにしない
                }
            }
        }
        if (HELD.isEmpty()) {
            heldTicks = 0;
        } else if (++heldTicks >= AfkFeature.holdSeconds() * 20 && !stopSent) {
            stopSent = true;
            send(false);
        }
    }

    /** 操作がないまま決めた時間がたったら、自動でAFKモード（待機状態）を始める。 */
    private static void autoStart(Minecraft mc) {
        LocalPlayer p = mc.player;
        double mx = mc.mouseHandler.xpos();
        double my = mc.mouseHandler.ypos();
        boolean moved = mx != lastMouseX || my != lastMouseY
                // 乗り物に乗っているときは、乗り物が向きを変えるので見ない
                || !p.isPassenger() && (p.getYRot() != lastYaw || p.getXRot() != lastPitch)
                || p.input.leftImpulse != 0 || p.input.forwardImpulse != 0 || p.input.jumping
                || keyHeld(mc.options);
        lastMouseX = mx;
        lastMouseY = my;
        lastYaw = p.getYRot();
        lastPitch = p.getXRot();
        int minutes = AfkFeature.on() ? AfkFeature.autoMinutes() : 0;
        if (moved || minutes <= 0) {
            idleTicks = 0;
            return;
        }
        if (mc.isPaused() || ++idleTicks < minutes * 1200) {
            return;
        }
        if (!p.isAlive() || p.isSpectator() || p.isSleeping() || p.isFallFlying()
                || mc.getConnection() == null || !mc.getConnection().hasChannel(AfkNetwork.Request.TYPE)) {
            return;
        }
        idleTicks = 0; // 始められなかったときは、また同じ時間がたってから
        send(true);
    }

    /** 押しっぱなしのキーがあるか（放置で掘る・釣るなどは、操作しているあつかい）。切りかえ式のしゃがむ・走るは数えない。 */
    private static boolean keyHeld(Options o) {
        for (KeyMapping key : o.keyMappings) {
            if (key.isDown() && !(key == o.keyShift && o.toggleCrouch().get()) && !(key == o.keySprint && o.toggleSprint().get())) {
                return true;
            }
        }
        return false;
    }

    /** AFKモードのあいだも使えるキー（チャット・タブ・視点の切りかえなど）。 */
    private static boolean allowed(Options o, KeyMapping key) {
//#if MENTION
        if (key == com.eeeeeeruki.minecrafttweak.mention.client.MentionKey.OPEN) {
            return true;
        }
//#endif
        return key == KEY || key == o.keyChat || key == o.keyCommand || key == o.keyPlayerList
                || key == o.keyScreenshot || key == o.keyTogglePerspective || key == o.keyFullscreen;
    }

    /** AFKモードを始めたあとに押したキーだけを数える（マウスは数えない）。 */
    private static void onKey(InputEvent.Key event) {
        if (self() == null) {
            return;
        }
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            HELD.remove(event.getKey());
        } else if (event.getAction() == GLFW.GLFW_PRESS && Minecraft.getInstance().screen == null
                && !KEY.matches(event.getKey(), event.getScanCode())) {
            HELD.add(event.getKey());
        }
    }

    private static void resetHeld() {
        HELD.clear();
        heldTicks = 0;
        stopSent = false;
    }

    private static void onMovement(MovementInputUpdateEvent event) {
        if (self() == null || event.getEntity() != Minecraft.getInstance().player) {
            return;
        }
        Input in = event.getInput();
        in.leftImpulse = 0;
        in.forwardImpulse = 0;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    // ---------------------------------------------------------------- 表示

    private static void drawHud(GuiGraphics g) {
        Entry e = self();
        Minecraft mc = Minecraft.getInstance();
        if (e == null || mc.options.hideGui) {
            return;
        }
        int x = g.guiWidth() / 2;
        int y = g.guiHeight() / 2 + 24;
        Component title = e.away
                ? Component.translatable("minecrafttweak.afk.hud_away", clock(e.elapsed / 20))
                : Component.translatable("minecrafttweak.afk.hud_wait", clock(Math.max(0, (e.total - e.elapsed + 19) / 20)));
        g.drawCenteredString(mc.font, title, x, y, e.away ? 0xFFFFD84A : 0xFFFFFFFF);
        g.drawCenteredString(mc.font, Component.translatable("minecrafttweak.afk.hud_hint",
                AfkFeature.holdSeconds()), x, y + 12, 0xFFAAAAAA);
        if (heldTicks > 4) { // 長押しの進み具合
            int w = Math.min(100, heldTicks * 100 / Math.max(1, AfkFeature.holdSeconds() * 20));
            g.fill(x - 50, y + 25, x + 50, y + 27, 0x80000000);
            g.fill(x - 50, y + 25, x - 50 + w, y + 27, 0xFFFFD84A);
        }
    }

    private static void onPause(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen) || self() == null) {
            return;
        }
        int top = Integer.MAX_VALUE;
        for (GuiEventListener l : event.getListenersList()) {
            if (l instanceof Button b) {
                top = Math.min(top, b.getY());
            }
        }
        if (top == Integer.MAX_VALUE) {
            return; // F3+Esc の、ボタンのない画面
        }
        event.addListener(Button.builder(Component.translatable("minecrafttweak.afk.return"), b -> {
            send(false);
            Minecraft.getInstance().setScreen(null);
        }).bounds(event.getScreen().width / 2 - 102, Math.max(0, top - 24), 204, 20).build());
    }

    private static String clock(int seconds) {
        return seconds >= 3600
                ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private static String time(int seconds) {
        int m = seconds / 60;
        return m > 0 ? I18n.get("minecrafttweak.afk.min_sec", m, seconds % 60) : I18n.get("minecrafttweak.afk.sec", seconds);
    }
}
