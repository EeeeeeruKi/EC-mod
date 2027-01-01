package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.FreecamFeature;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

/**
 * フリーカメラ（1.12.2 版）。mixin がないので、見えないカメラ用のエンティティを作って、視点の持ち主をそれに替える。
 * その間は自分の体の位置がサーバーに送られないので、地面に立っているときだけ使えるようにする
 * （空中で止まると、サーバーに「飛んでいる」と思われるため）。届かない物に触らないように、クリックも止める。
 */
public final class Freecam {
    public static final KeyBinding KEY = new KeyBinding("key.minecrafttweak.freecam", Keyboard.KEY_F6, "key.categories.minecrafttweak");
    private static boolean wasHeld;
    private static boolean registered;
    private static CameraEntity camera;
    private static int lastHurt;
    private static float yaw, pitch, prevYaw, prevPitch;
    private static boolean turning;

    private Freecam() {
    }

    public static void register() {
        if (!registered) {
            registered = true;
            MinecraftForge.EVENT_BUS.register(new Handler());
            ClientRegistry.registerKeyBinding(KEY);
            ClientCommandHandler.instance.registerCommand(new Command());
        }
    }

    private static void toggle() {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP player = mc.player;
        if (camera != null) {
            stop();
            say("minecrafttweak.freecam.off", TextFormatting.GRAY);
            return;
        }
        if (player == null || player.getHealth() <= 0.0F) {
            return;
        }
        if (!FreecamFeature.on()) {
            say(FreecamFeature.INSTANCE.blockedByServer() ? "minecrafttweak.freecam.blocked" : "minecrafttweak.freecam.disabled", TextFormatting.RED);
            return;
        }
        if (!player.onGround || player.isRiding()) {
            say("minecrafttweak.freecam.ground", TextFormatting.RED);
            return;
        }
        CameraEntity c = new CameraEntity(mc.world);
        c.setLocationAndAngles(player.posX, player.posY + player.getEyeHeight(), player.posZ, player.rotationYaw, player.rotationPitch);
        c.remember();
        lastHurt = player.hurtTime;
        camera = c;
        mc.setRenderViewEntity(c);
        say("minecrafttweak.freecam.on", TextFormatting.GREEN);
    }

    private static void stop() {
        Minecraft mc = Minecraft.getMinecraft();
        camera = null;
        turning = false;
        if (mc.player != null) {
            mc.setRenderViewEntity(mc.player);
        }
    }

    private static void say(String key, TextFormatting color) {
        Minecraft.getMinecraft().ingameGUI.getChatGUI().printChatMessage(Component.translatable(key).withStyle(color).toVanilla());
    }

    public static final class Handler {
        @SubscribeEvent
        public void onTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getMinecraft();
            boolean held = mc.player != null && HeldKeys.held(KEY);
            boolean pressed = held && !wasHeld;
            wasHeld = held;
            if (pressed && mc.currentScreen == null && Display.isActive() && (camera != null || FreecamFeature.INSTANCE.isEnabledLocally())) {
                toggle();
            }
            if (camera == null) {
                return;
            }
            EntityPlayerSP player = mc.player;
            if (player == null || mc.world != camera.world || player.getHealth() <= 0.0F || !FreecamFeature.on()
                    || mc.getRenderViewEntity() != camera) {
                stop();
                return;
            }
            boolean hurt = player.hurtTime > lastHurt;
            lastHurt = player.hurtTime;
            if (hurt && FreecamFeature.INSTANCE.stopOnDamage.get()) {
                stop();
                say("minecrafttweak.freecam.hurt", TextFormatting.YELLOW);
                return;
            }
            camera.remember();
            if (mc.currentScreen != null) {
                return;
            }
            GameSettings s = mc.gameSettings;
            double forward = HeldKeys.axis(HeldKeys.held(s.keyBindForward), HeldKeys.held(s.keyBindBack));
            double left = HeldKeys.axis(HeldKeys.held(s.keyBindLeft), HeldKeys.held(s.keyBindRight));
            double up = HeldKeys.axis(HeldKeys.held(s.keyBindJump), HeldKeys.held(s.keyBindSneak));
            double length = Math.sqrt(forward * forward + left * left + up * up);
            double x = camera.posX, y = camera.posY, z = camera.posZ;
            if (length > 0) {
                double step = FreecamFeature.INSTANCE.limited("speed") / 20.0 / length;
                double sin = Math.sin(Math.toRadians(camera.rotationYaw)), cos = Math.cos(Math.toRadians(camera.rotationYaw));
                x += (left * cos - forward * sin) * step;
                y += up * step;
                z += (forward * cos + left * sin) * step;
            }
            // 体から離れすぎないようにする
            double bx = player.posX, by = player.posY + player.getEyeHeight(), bz = player.posZ;
            double max = FreecamFeature.INSTANCE.limited("distance");
            double far = Math.sqrt((x - bx) * (x - bx) + (y - by) * (y - by) + (z - bz) * (z - bz));
            if (far > max) {
                double k = max / far;
                x = bx + (x - bx) * k;
                y = by + (y - by) * k;
                z = bz + (z - bz) * k;
            }
            camera.setPosition(x, y, z);
        }

        /** マウスで動いた分の向きを、体からカメラに移す。 */
        @SubscribeEvent
        public void onRender(TickEvent.RenderTickEvent event) {
            EntityPlayerSP player = Minecraft.getMinecraft().player;
            if (camera == null || player == null) {
                turning = false;
                return;
            }
            if (event.phase == TickEvent.Phase.START) {
                yaw = player.rotationYaw;
                pitch = player.rotationPitch;
                prevYaw = player.prevRotationYaw;
                prevPitch = player.prevRotationPitch;
                turning = true;
            } else if (turning) {
                turning = false;
                float dy = player.rotationYaw - yaw, dp = player.rotationPitch - pitch;
                camera.rotationYaw += dy;
                camera.prevRotationYaw += dy;
                camera.rotationPitch = Math.max(-90.0F, Math.min(90.0F, camera.rotationPitch + dp));
                camera.prevRotationPitch = camera.rotationPitch;
                player.rotationYaw = yaw;
                player.rotationPitch = pitch;
                player.prevRotationYaw = prevYaw;
                player.prevRotationPitch = prevPitch;
            }
        }

        @SubscribeEvent
        public void onMouse(MouseEvent event) {
            if (camera != null && event.getButton() >= 0) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public void onHand(RenderHandEvent event) {
            if (camera != null) {
                event.setCanceled(true);
            }
        }
    }

    /** カメラ用の見えないエンティティ（ワールドには出さない）。 */
    private static final class CameraEntity extends Entity {
        CameraEntity(World world) {
            super(world);
            noClip = true;
            setSize(0.0F, 0.0F);
        }

        /** なめらかに動いて見えるように、今の場所を「前の tick の場所」として覚える。 */
        void remember() {
            prevPosX = lastTickPosX = posX;
            prevPosY = lastTickPosY = posY;
            prevPosZ = lastTickPosZ = posZ;
        }

        @Override
        public float getEyeHeight() {
            return 0.0F;
        }

        @Override
        protected void entityInit() {
        }

        @Override
        protected void readEntityFromNBT(NBTTagCompound tag) {
        }

        @Override
        protected void writeEntityToNBT(NBTTagCompound tag) {
        }
    }

    private static final class Command extends CommandBase {
        @Override
        public String getName() {
            return "freecam";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/freecam";
        }

        @Override
        public int getRequiredPermissionLevel() {
            return 0;
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
            toggle();
        }
    }
}
