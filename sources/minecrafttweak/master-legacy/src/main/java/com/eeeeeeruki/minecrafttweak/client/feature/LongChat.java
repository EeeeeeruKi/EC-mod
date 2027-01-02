package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.LongChatFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.SectionCodesFeature;
import com.eeeeeeruki.minecrafttweak.legacy.ClientEvents;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.legacy.Net;
import com.eeeeeeruki.minecrafttweak.legacy.Reflect;
import com.eeeeeeruki.minecrafttweak.network.LongChatNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 256文字より長いチャット・コマンドを送れるようにする（1.12.2 版）。
 * チャット欄の文字数の上限は、チャットの画面ができたあとに入力欄を書きかえて増やす。
 * サーバーにこのmodがあればまるごと送り、なければチャットは256文字ずつに分けて1秒ごとに送る。
 */
public final class LongChat {
    public static final int VANILLA = 256;
    private static final Field INPUT = Reflect.field(GuiChat.class, "field_146415_a", "inputField");
    private static final Deque<String> QUEUE = new ArrayDeque<>();
    private static int cooldown;
    private static boolean registered;

    private LongChat() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        MinecraftForge.EVENT_BUS.register(new Handler());
        ClientEvents.onSend(text -> onSend(text, true));
    }

    public static final class Handler {
        @SubscribeEvent
        public void onTick(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END) {
                LongChat.onTick();
            }
        }

        @SubscribeEvent
        public void onLogout(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
            QUEUE.clear();
        }

        @SubscribeEvent
        public void onScreenInit(GuiScreenEvent.InitGuiEvent.Post event) {
            if (event.getGui() instanceof GuiChat) {
                Object field = Reflect.get(INPUT, event.getGui());
                if (field instanceof GuiTextField) {
                    ((GuiTextField) field).setMaxStringLength(maxLength());
                }
            }
        }
    }

    public static boolean enabled() {
        return LongChatFeature.INSTANCE != null && LongChatFeature.INSTANCE.isEnabled();
    }

    /** チャット欄に入れられる文字数。 */
    public static int maxLength() {
        if (!enabled()) {
            return VANILLA;
        }
        try {
            return Math.max(VANILLA, Math.min(LongChatNetwork.MAX, (int) com.eeeeeeruki.minecrafttweak.core.HostSettings.number(
                    LongChatFeature.INSTANCE.id(), "max_length", LongChatFeature.INSTANCE.maxLength.get())));
        } catch (Exception e) {
            return VANILLA;
        }
    }

    public static boolean serverSupports() {
        return Minecraft.getMinecraft().getConnection() != null && Net.serverHasMod;
    }

    private static void addMessage(Component text) {
        Minecraft.getMinecraft().ingameGUI.getChatGUI().printChatMessage(text.toVanilla());
    }

    /** 「§」の入った文を、いまのサーバーに送れるか（セクションの有効化）。 */
    private static boolean canSendSection() {
        return SectionCodesFeature.on() && serverSupports();
    }

    /** 送る前の文。「§」を送れないサーバーなら、取っておく（ふつうのチャットで送るとキックされるため）。 */
    public static String outgoing(String text) {
        return SectionCodesFeature.has(text) && !canSendSection() ? SectionCodesFeature.strip(text) : text;
    }

    /** 送るとき。「§」の入った文か、256文字を超えていて、こちらで送ったなら true（バニラでは送らない）。 */
    public static boolean onSend(String text, boolean addToRecentChat) {
        Minecraft mc = Minecraft.getMinecraft();
        if (text == null || mc.player == null || mc.getConnection() == null) {
            return false;
        }
        if (SectionCodesFeature.has(text)) {
            if (canSendSection()) {
                if (addToRecentChat) {
                    mc.ingameGUI.getChatGUI().addToSentMessages(text);
                }
                boolean section = text.startsWith("/");
                LongChatNetwork.send(section, section ? text.substring(1) : text);
                return true;
            }
            text = SectionCodesFeature.strip(text);
            if (!enabled() || text.length() <= VANILLA) {
                if (addToRecentChat) {
                    mc.ingameGUI.getChatGUI().addToSentMessages(text);
                }
                if (!text.trim().isEmpty()) {
                    mc.player.sendChatMessage(text);
                }
                return true;
            }
        }
        if (!enabled() || text.length() <= VANILLA) {
            return false;
        }
        if (addToRecentChat) {
            mc.ingameGUI.getChatGUI().addToSentMessages(text);
        }
        boolean command = text.startsWith("/");
        if (serverSupports()) {
            LongChatNetwork.send(command, command ? text.substring(1) : text);
            return true;
        }
        if (command) {
            addMessage(Component.translatable("minecrafttweak.longer_chat.command_too_long", text.length()).withStyle(TextFormatting.RED));
            return true;
        }
        List<String> parts = split(text);
        addMessage(Component.translatable("minecrafttweak.longer_chat.splitting", parts.size()).withStyle(TextFormatting.GRAY));
        QUEUE.addAll(parts);
        return true;
    }

    /** 複数の行を順に送る。1行目はすぐ、残りは1秒ごと（1回のチャットには改行を入れられないため）。 */
    public static void sendLines(java.util.List<String> lines) {
        if (lines.isEmpty()) {
            return;
        }
        if (QUEUE.isEmpty()) {
            sendText(lines.get(0));
            lines = lines.subList(1, lines.size());
            cooldown = 20;
        }
        for (String line : lines) {
            QUEUE.addAll(split(line));
        }
    }

    /**
     * ほかの機能からチャットに文を送る（長さはなんでもいい）。
     * 256文字以下ならそのまま、長いときはサーバーにこのmodがあればまるごと、なければ256文字ずつに分けて1秒ごとに送る。
     */
    public static void sendText(String text) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getConnection() == null || mc.player == null || text == null || text.trim().isEmpty()) {
            return;
        }
        text = outgoing(text);
        if (SectionCodesFeature.has(text)) {
            LongChatNetwork.send(false, text);
        } else if (text.length() <= VANILLA) {
            mc.player.sendChatMessage(text);
        } else if (enabled() && serverSupports()) {
            LongChatNetwork.send(false, text);
        } else {
            QUEUE.addAll(split(text));
        }
    }

    /** 256文字ずつに分ける（できれば空白のところで）。 */
    static List<String> split(String text) {
        List<String> parts = new ArrayList<>();
        String rest = text;
        while (rest.length() > VANILLA) {
            int cut = rest.lastIndexOf(' ', VANILLA);
            if (cut < VANILLA / 2) {
                cut = VANILLA;
                if (Character.isHighSurrogate(rest.charAt(cut - 1))) {
                    cut--;
                }
            }
            String part = rest.substring(0, cut).trim();
            if (!part.isEmpty()) {
                parts.add(part);
            }
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) {
            parts.add(rest);
        }
        return parts;
    }

    /** 分けたものを1秒に1つずつ送る（速く送りすぎるとサーバーにキックされる）。 */
    private static void onTick() {
        // ほかの人のサーバー（このmodあり）に入っている間は、ときどきホストの設定をたずねる
        Minecraft hostMc = Minecraft.getMinecraft();
        boolean onServer = hostMc.getConnection() != null && !hostMc.isIntegratedServerRunning();
        com.eeeeeeruki.minecrafttweak.core.HostSettings.setRemote(onServer);
        boolean remote = onServer && ChatImages.serverSupportsFiles();
        if (com.eeeeeeruki.minecrafttweak.core.HostSettings.shouldRequest(remote)) {
            com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork.sendRequest(com.eeeeeeruki.minecrafttweak.core.HostSettings.REQUEST_ID);
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (QUEUE.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getConnection() == null || mc.player == null) {
            QUEUE.clear();
            return;
        }
        mc.player.sendChatMessage(QUEUE.poll());
        cooldown = 20;
    }
}
