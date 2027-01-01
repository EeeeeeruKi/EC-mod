//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.FreecamFeature;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.ChatFormatting;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
//#if NEO21
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;
//#elif FORGELIKE
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.common.MinecraftForge;
//#else
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//#endif

/**
 * フリーカメラ。三人称の状態にしておき（体が見えて、手が消える）、カメラの場所と向きだけを差しかえる（mixin/freecam）。
 * 視点の持ち主は自分のままなので、体の位置の送信・攻撃や設置の届く範囲はふつうのまま変わらない。
 * 移動のキーは HeldKeys が体に渡さず、ここでカメラを動かすのに使う。
 */
public final class Freecam {
    /** オン/オフを切り替えるキー（登録は InventoryPeek と一緒にする）。 */
    public static final KeyMapping KEY = new KeyMapping("key.minecrafttweak.freecam",
//#if MC>=260300
            InputConstants.Type.KEYBOARD, InputConstants.KEY_F6, KeyMapping.Category.MISC);
//#elif MC>=12109
            InputConstants.Type.KEYSYM, 295, KeyMapping.Category.MISC);
//#else
            InputConstants.Type.KEYSYM, 295, "key.categories.minecrafttweak");
//#endif

    private static boolean wasHeld;
    private static boolean active;
    private static Object level;
    private static CameraType before;
    private static Vec3 old = Vec3.ZERO;
    private static Vec3 now = Vec3.ZERO;
    private static float yaw;
    private static float pitch;
    private static long tickNanos;
    private static int lastHurt;

    private Freecam() {
    }

    public static void register() {
//#if NEO21
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> onTick());
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> registerCommand(e.getDispatcher()));
//#elif FORGELIKE
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent e) -> {
            if (e.phase == net.minecraftforge.event.TickEvent.Phase.END) onTick();
        });
//#if MC<11700
        // 1.16 の Forge にはクライアントのコマンドがないので、チャットに打った「/freecam」を先に受け取る
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.ClientChatEvent e) -> {
            if (e.getMessage().trim().equals("/freecam")) {
                e.setCanceled(true);
                toggle();
            }
        });
//#else
        MinecraftForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> registerCommand(e.getDispatcher()));
//#endif
//#else
        ClientTickEvents.END_CLIENT_TICK.register(mc -> onTick());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> registerCommand(dispatcher));
//#endif
    }

//#if not FABRIC
    private static void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("freecam").executes(ctx -> toggle()));
    }
//#else
    private static void registerCommand(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(ClientCommandManager.literal("freecam").executes(ctx -> toggle()));
    }
//#endif

    public static boolean active() {
        return active;
    }

    private static int toggle() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (active) {
            stop();
            say("minecrafttweak.freecam.off", ChatFormatting.GRAY);
            return 1;
        }
        if (player == null || !player.isAlive()) {
            return 0;
        }
        if (!FreecamFeature.on()) {
            say(FreecamFeature.INSTANCE.blockedByServer() ? "minecrafttweak.freecam.blocked" : "minecrafttweak.freecam.disabled", ChatFormatting.RED);
            return 0;
        }
        now = player.getEyePosition(1.0F);
        old = now;
        yaw = player.getYRot();
//#if MC>=11700
        pitch = player.getXRot();
//#else
        pitch = player.xRot;
//#endif
        tickNanos = System.nanoTime();
        lastHurt = player.hurtTime;
        level = mc.level;
        before = mc.options.getCameraType();
        active = true;
        hold(mc);
        say("minecrafttweak.freecam.on", ChatFormatting.GREEN);
        return 1;
    }

    /** 動いている間、毎 tick そろえておくもの（途中で F5 を押しても、体が見える状態を続ける）。 */
    private static void hold(Minecraft mc) {
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
//#if MC<260100
        mc.smartCull = false; // 壁の中に入っても、まわりのブロックが消えないようにする
//#endif
    }

    private static void stop() {
        if (!active) {
            return;
        }
        active = false;
        Minecraft mc = Minecraft.getInstance();
        mc.options.setCameraType(before == null ? CameraType.FIRST_PERSON : before);
//#if MC<260100
        mc.smartCull = true;
//#endif
        level = null;
    }

    private static void onTick() {
        Minecraft mc = Minecraft.getInstance();
        // ほかの機能のキーと重なっていても動くように、押されているかを自分で見る
        boolean held = mc.player != null && HeldKeys.held(KEY);
        boolean pressed = held && !wasHeld;
        wasHeld = held;
        if (pressed && mc.screen == null && mc.isWindowActive() && (active || FreecamFeature.INSTANCE.isEnabledLocally())) {
            toggle();
        }
        if (!active) {
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.level != level || !player.isAlive() || !FreecamFeature.on()) {
            stop();
            return;
        }
        boolean hurt = player.hurtTime > lastHurt;
        lastHurt = player.hurtTime;
        if (hurt && FreecamFeature.INSTANCE.stopOnDamage.get()) {
            stop();
            say("minecrafttweak.freecam.hurt", ChatFormatting.YELLOW);
            return;
        }
        hold(mc);
        old = now;
        tickNanos = System.nanoTime();
        if (mc.screen != null) {
            return;
        }
        Options o = mc.options;
        double forward = axis(HeldKeys.held(o.keyUp), HeldKeys.held(o.keyDown));
        double left = axis(HeldKeys.held(o.keyLeft), HeldKeys.held(o.keyRight));
        double up = axis(HeldKeys.held(o.keyJump), HeldKeys.held(o.keyShift));
        double length = Math.sqrt(forward * forward + left * left + up * up);
        if (length > 0) {
            double step = FreecamFeature.INSTANCE.limited("speed") / 20.0 / length;
            double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
            now = now.add((left * cos - forward * sin) * step, up * step, (forward * cos + left * sin) * step);
        }
        // 体から離れすぎないようにする（体が乗り物で動いたときも、ついていく）
        Vec3 body = player.getEyePosition(1.0F);
        Vec3 offset = now.subtract(body);
        double max = FreecamFeature.INSTANCE.limited("distance");
        double far = offset.length();
        if (far > max) {
            now = body.add(offset.scale(max / far));
        }
    }

    private static double axis(boolean plus, boolean minus) {
        return plus == minus ? 0 : plus ? 1 : -1;
    }

    private static void say(String key, ChatFormatting color) {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.getChat().addMessage(Component.translatable(key).withStyle(color));
    }

    // ---------------------------------------------------------------- mixin から

    /** マウスを動かしたとき。体の代わりにカメラの向きを変えたら true。 */
    public static boolean turn(Object entity, double yawMove, double pitchMove) {
        if (!active || entity != Minecraft.getInstance().player) {
            return false;
        }
        yaw += (float) yawMove * 0.15F;
        pitch = Math.max(-90.0F, Math.min(90.0F, pitch + (float) pitchMove * 0.15F));
        return true;
    }

    public static Vec3 position() {
        double t = Math.min(1.0, (System.nanoTime() - tickNanos) / 50_000_000.0);
        return old.add(now.subtract(old).scale(t));
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }
}
