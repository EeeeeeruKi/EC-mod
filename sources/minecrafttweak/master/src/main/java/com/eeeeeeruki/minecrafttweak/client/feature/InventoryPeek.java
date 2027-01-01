//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.InventoryPeekFeature;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
//#if NEO21
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
//#elif FORGELIKE
//#if MC>=11900
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
//#endif
import net.minecraftforge.common.MinecraftForge;
//#else
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//#endif

/**
 * 押している間だけ開くインベントリと、画面を開いたままの移動（移動のキーは HeldKeys が答える）。
 * キーは「押した」の知らせではなく、押されているかを毎 tick 見る。Fabric や古い版では、同じキー（Tab のプレイヤー一覧）に
 * 割り当てたものの片方にしか知らせが来ないため。
 */
public final class InventoryPeek {
    public static final KeyMapping KEY = new KeyMapping("key.minecrafttweak.inventory_peek_hold",
//#if MC>=260300
            InputConstants.Type.KEYBOARD, InputConstants.KEY_TAB, KeyMapping.Category.INVENTORY);
//#elif MC>=12109
            InputConstants.Type.KEYSYM, 258, KeyMapping.Category.INVENTORY);
//#else
            InputConstants.Type.KEYSYM, 258, "key.categories.minecrafttweak");
//#endif
    /** 文字の入力欄が最後に「入力できる状態」で描かれてから、この時間は入力中とみなす。 */
    private static final long TYPING_MILLIS = 250L;
    /** これより小さくすると読めないので、ここで止める（人数がとても多いときは、一覧の下がインベントリに隠れる）。 */
    private static final float MIN_LIST_SCALE = 0.4F;

    private static boolean peeking;
    private static boolean wasHeld;
    /** 画面を開く前にスニークしていたか（Shift はアイテムの移動にも使うので、開く前の状態を続ける）。 */
    private static boolean sneaking;
    private static long lastTyping = -1_000_000L;
    /** 枠を描いている深さ。1以上の間だけ、画像を半透明で描く（mixin/peek/PeekBlitMixin）。 */
    private static int panel;

    private InventoryPeek() {
    }

    public static void init(IEventBus modBus) {
//#if NEO21
        modBus.addListener(InventoryPeek::onRegister);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> onTick());
//#elif FORGELIKE
//#if FORGE and MC>=12111
        RegisterKeyMappingsEvent.BUS.addListener(InventoryPeek::onRegister);
//#else
        modBus.addListener(InventoryPeek::onRegister);
//#endif
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent e) -> {
            if (e.phase == net.minecraftforge.event.TickEvent.Phase.END) onTick();
        });
//#else
//#if MC>=260100
        net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(KEY);
        net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(Freecam.KEY);
        net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(QuickChat.KEY);
//#else
        net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(KEY);
        net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(Freecam.KEY);
        net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(QuickChat.KEY);
//#endif
        ClientTickEvents.END_CLIENT_TICK.register(mc -> onTick());
//#endif
    }
//#if NEO21 or FORGELIKE

//#if MC>=11900
    private static void onRegister(RegisterKeyMappingsEvent event) {
        event.register(KEY);
        event.register(Freecam.KEY);
        event.register(QuickChat.KEY);
    }
//#else
    // 1.19 より前の Forge は、クライアントの準備のときに登録する
    private static void onRegister(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
//#if MC>=11700
        net.minecraftforge.client.ClientRegistry.registerKeyBinding(KEY);
        net.minecraftforge.client.ClientRegistry.registerKeyBinding(Freecam.KEY);
        net.minecraftforge.client.ClientRegistry.registerKeyBinding(QuickChat.KEY);
//#else
        net.minecraftforge.fml.client.registry.ClientRegistry.registerKeyBinding(KEY);
        net.minecraftforge.fml.client.registry.ClientRegistry.registerKeyBinding(Freecam.KEY);
        net.minecraftforge.fml.client.registry.ClientRegistry.registerKeyBinding(QuickChat.KEY);
//#endif
    }
//#endif
//#endif

    private static void onTick() {
        Minecraft mc = Minecraft.getInstance();
        panel = 0;
        if (mc.player == null) {
            peeking = false;
            wasHeld = false;
            return;
        }
        if (mc.screen == null) {
            sneaking = mc.options.keyShift.isDown();
        }
        boolean held = HeldKeys.held(KEY);
        boolean pressed = held && !wasHeld;
        wasHeld = held;
        if (peeking) {
            if (!(mc.screen instanceof InventoryScreen) && !(mc.screen instanceof CreativeModeInventoryScreen)) {
                peeking = false; // E キーで閉じた、別の画面に変わった など
            } else if (!held) {
                peeking = false;
                mc.player.closeContainer();
            }
            return;
        }
        // 馬などに乗っているときの画面はサーバーが開くので、ここでは開かない
        if (pressed && mc.screen == null && mc.isWindowActive() && mc.gameMode != null && !mc.player.isSpectator()
                && !mc.gameMode.isServerControlledInventory() && InventoryPeekFeature.on()) {
            peeking = true;
            mc.setScreen(new InventoryScreen(mc.player));
        }
    }

    /** 開いている間は、押しっぱなしのキーで画面のボタンが選ばれたり押されたりしないようにする。 */
//#if MC>=12109
    public static boolean swallows(net.minecraft.client.input.KeyEvent event) {
        return peeking && KEY.matches(event) || moving() && Minecraft.getInstance().options.keyJump.matches(event);
    }
//#else
    public static boolean swallows(int keyCode, int scanCode) {
        return peeking && KEY.matches(keyCode, scanCode) || moving() && Minecraft.getInstance().options.keyJump.matches(keyCode, scanCode);
    }
//#endif

    // ---------------------------------------------------------------- 半透明

    public static boolean peeking(Object screen) {
        return peeking && Minecraft.getInstance().screen == screen;
    }

    /** 枠を描き始める（半透明にする画面のときだけ）。 */
    public static void startPanel(Object screen) {
        if (screen == null ? peeking && Minecraft.getInstance().screen instanceof InventoryScreen : peeking(screen)) {
            panel++;
        }
    }

    public static void endPanel(Object screen) {
        if (panel > 0) {
            panel--;
        }
    }

    public static boolean drawingPanel() {
        return panel > 0;
    }

    public static float alpha() {
        try {
            return InventoryPeekFeature.INSTANCE.opacity.get() / 100.0F;
        } catch (Exception e) {
            return 1.0F;
        }
    }

    /** 色の濃さを、枠の濃さに合わせて下げる（1.21.2 から。画像ごとに色を渡して描く版）。 */
    public static int fade(int argb) {
        int a = Math.round((argb >>> 24) * alpha());
        return (a << 24) | (argb & 0xFFFFFF);
    }

    // ---------------------------------------------------------------- プレイヤー一覧

    private static boolean sameKeyAsList() {
        return KEY.saveString().equals(Minecraft.getInstance().options.keyPlayerList.saveString());
    }

    /** インベントリを開いている間も、プレイヤー一覧のキーを押していれば一覧を出す。 */
    public static boolean listHeld(KeyMapping list) {
        Screen screen = Minecraft.getInstance().screen;
        // 同じキーを使っていると、一覧のほうに「押した」が届かない版があるので、画面がないときも自分で見る
        return (screen != null ? peeking(screen) : sameKeyAsList()) && HeldKeys.held(list);
    }

    /** プレイヤー一覧の大きさ。同じキーで開くときだけ小さくし、インベントリの上に収まらなければさらに縮める。 */
    public static float listScale(Component header, Component footer) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !InventoryPeekFeature.on() || !peeking && !sameKeyAsList()) {
            return 1.0F;
        }
        int width = mc.getWindow().getGuiScaledWidth(), height = mc.getWindow().getGuiScaledHeight();
//#if MC>=11903
        int players = Math.min(mc.player.connection.getListedOnlinePlayers().size(), 80);
//#else
        int players = Math.min(mc.player.connection.getOnlinePlayers().size(), 80);
//#endif
        int rows = players;
        for (int columns = 1; rows > 20; ) {
            columns++;
            rows = (players + columns - 1) / columns;
        }
        int lines = rows + lines(mc, header, width) + lines(mc, footer, width);
        int listHeight = 14 + lines * 9;
        // クリエイティブの画面は、上にタブとページの切り替えボタンがある分だけ高い
        int space = (height - (mc.player.isCreative() ? 236 : 166)) / 2 - 2;
        float size = InventoryPeekFeature.INSTANCE.listSize.get() / 100.0F;
        return Math.max(MIN_LIST_SCALE, Math.min(size, space / (float) listHeight));
    }

    private static int lines(Minecraft mc, Component text, int width) {
        return text == null ? 0 : mc.font.split(text, width - 50).size();
    }

    // ---------------------------------------------------------------- 移動

    /** 入力欄が、文字を入力できる状態で描かれた。 */
    public static void onTextField() {
        lastTyping = System.nanoTime() / 1_000_000L;
    }

    /** いまの画面を開いたまま動けるか（文字を入力しているときは動かない）。 */
    public static boolean moving() {
        return Minecraft.getInstance().screen instanceof AbstractContainerScreen && InventoryPeekFeature.on()
                && (peeking ? InventoryPeekFeature.INSTANCE.move.get() : InventoryPeekFeature.INSTANCE.moveAlways.get())
                && System.nanoTime() / 1_000_000L - lastTyping >= TYPING_MILLIS;
    }

    /** 開く前のスニークを続けるか。乗り物から降りたり、飛んでいて下がり続けたりしないようにする。 */
    static boolean keepsSneaking() {
        net.minecraft.client.player.LocalPlayer player = Minecraft.getInstance().player;
        return sneaking && !player.isPassenger() && !player.getAbilities().flying;
    }
}
