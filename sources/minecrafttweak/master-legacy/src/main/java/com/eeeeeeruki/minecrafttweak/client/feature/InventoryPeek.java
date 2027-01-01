package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.InventoryPeekFeature;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiRepair;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.MovementInput;
import net.minecraftforge.client.event.InputUpdateEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

/**
 * 押している間だけ開くインベントリと、画面を開いたままの移動（1.12.2 版）。
 * mixin がないので、半透明の画面は GuiInventory をもとに自分で作る。クリエイティブの画面は、後ろを暗くしないだけで枠はそのまま。
 */
public final class InventoryPeek {
    public static final KeyBinding KEY = new KeyBinding("key.minecrafttweak.inventory_peek_hold", Keyboard.KEY_TAB, "key.categories.minecrafttweak");
    private static final float MIN_LIST_SCALE = 0.4F;
    private static boolean registered;
    private static boolean peeking;
    private static boolean wasHeld;
    private static boolean sneaking;

    private InventoryPeek() {
    }

    public static void init(IEventBus bus) {
        if (!registered) {
            registered = true;
            ClientRegistry.registerKeyBinding(KEY);
            MinecraftForge.EVENT_BUS.register(new Handler());
        }
    }

    public static final class Handler {
        @SubscribeEvent
        public void onTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.player == null) {
                peeking = false;
                wasHeld = false;
                return;
            }
            boolean held = HeldKeys.held(KEY);
            boolean pressed = held && !wasHeld;
            wasHeld = held;
            if (peeking) {
                if (!(mc.currentScreen instanceof PeekInventory) && !(mc.currentScreen instanceof PeekCreative)) {
                    peeking = false;
                } else if (!held) {
                    peeking = false;
                    mc.player.closeScreen();
                }
                return;
            }
            // 馬などに乗っているときの画面はサーバーが開くので、ここでは開かない
            if (pressed && mc.currentScreen == null && Display.isActive() && !mc.player.isSpectator()
                    && !mc.playerController.isRidingHorse() && InventoryPeekFeature.on()) {
                peeking = true;
                mc.displayGuiScreen(mc.playerController.isInCreativeMode() ? new PeekCreative(mc.player) : new PeekInventory(mc.player));
            }
        }

        /** 移動の入力ができたあと。画面を開いている間は、キーボードの状態から作り直す。 */
        @SubscribeEvent
        public void onInput(InputUpdateEvent event) {
            Minecraft mc = Minecraft.getMinecraft();
            MovementInput in = event.getMovementInput();
            if (mc.currentScreen == null) {
                sneaking = in.sneak;
                return;
            }
            if (!(event.getEntityPlayer() instanceof EntityPlayerSP) || !moving(mc)) {
                return;
            }
            EntityPlayerSP player = (EntityPlayerSP) event.getEntityPlayer();
            GameSettings s = mc.gameSettings;
            in.forwardKeyDown = HeldKeys.held(s.keyBindForward);
            in.backKeyDown = HeldKeys.held(s.keyBindBack);
            in.leftKeyDown = HeldKeys.held(s.keyBindLeft);
            in.rightKeyDown = HeldKeys.held(s.keyBindRight);
            in.moveForward = HeldKeys.axis(in.forwardKeyDown, in.backKeyDown);
            in.moveStrafe = HeldKeys.axis(in.leftKeyDown, in.rightKeyDown);
            in.jump = HeldKeys.held(s.keyBindJump);
            in.sneak = sneaking && !player.isRiding() && !player.capabilities.isFlying;
            if (in.sneak) {
                in.moveForward *= 0.3F;
                in.moveStrafe *= 0.3F;
            } else if (in.moveForward >= 0.8F && HeldKeys.held(s.keyBindSprint) && !player.isSprinting() && !player.isHandActive()
                    && !player.collidedHorizontally && (player.getFoodStats().getFoodLevel() > 6 || player.capabilities.allowFlying)) {
                player.setSprinting(true);
            }
        }
    }

    /** いまの画面を開いたまま動けるか（文字を入力する画面では動かない）。 */
    private static boolean moving(Minecraft mc) {
        GuiScreen screen = mc.currentScreen;
        if (!(screen instanceof GuiContainer) || !InventoryPeekFeature.on() || screen instanceof GuiRepair
                || !(peeking ? InventoryPeekFeature.INSTANCE.move.get() : InventoryPeekFeature.INSTANCE.moveAlways.get())) {
            return false;
        }
        if (screen instanceof GuiInventory) {
            return !((GuiInventory) screen).func_194310_f().isVisible(); // レシピ本には検索欄がある
        }
        return !(screen instanceof GuiContainerCreative)
                || ((GuiContainerCreative) screen).getSelectedTabIndex() != CreativeTabs.SEARCH.getTabIndex();
    }

    private static float alpha() {
        return InventoryPeekFeature.INSTANCE.opacity.get() / 100.0F;
    }

    /** 同じキーで出るプレイヤー一覧を、小さくしてインベントリの上に描く。 */
    private static void drawList(GuiScreen screen, int panelHeight) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!HeldKeys.held(mc.gameSettings.keyBindPlayerList) || mc.isIntegratedServerRunning() && mc.player.connection.getPlayerInfoMap().size() <= 1) {
            return;
        }
        int players = Math.min(mc.player.connection.getPlayerInfoMap().size(), 80);
        int rows = players;
        for (int columns = 1; rows > 20; ) {
            columns++;
            rows = (players + columns - 1) / columns;
        }
        float space = (screen.height - panelHeight) / 2.0F - 2.0F;
        float scale = Math.max(MIN_LIST_SCALE, Math.min(InventoryPeekFeature.INSTANCE.listSize.get() / 100.0F, space / (14.0F + rows * 9.0F)));
        Scoreboard board = mc.world.getScoreboard();
        GlStateManager.pushMatrix();
        GlStateManager.translate(screen.width / 2.0F * (1.0F - scale), 0.0F, 0.0F);
        GlStateManager.scale(scale, scale, 1.0F);
        mc.ingameGUI.getTabList().renderPlayerlist(screen.width, board, board.getObjectiveInDisplaySlot(0));
        GlStateManager.popMatrix();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 後ろを暗くせず、枠を半透明で描くインベントリ。 */
    private static final class PeekInventory extends GuiInventory {
        PeekInventory(EntityPlayer player) {
            super(player);
        }

        @Override
        public void drawDefaultBackground() {
            drawList(this, ySize);
        }

        @Override
        protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.color(1.0F, 1.0F, 1.0F, alpha());
            mc.getTextureManager().bindTexture(INVENTORY_BACKGROUND);
            drawTexturedModalRect(guiLeft, guiTop, 0, 0, xSize, ySize);
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.disableBlend();
            drawEntityOnScreen(guiLeft + 51, guiTop + 75, 30, guiLeft + 51 - mouseX, guiTop + 75 - 50 - mouseY, mc.player);
        }
    }

    /** 後ろを暗くしないクリエイティブの画面。 */
    private static final class PeekCreative extends GuiContainerCreative {
        PeekCreative(EntityPlayer player) {
            super(player);
        }

        @Override
        public void drawDefaultBackground() {
            drawList(this, 236);
        }
    }
}
