package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.LongChatFeature;
import com.eeeeeeruki.minecrafttweak.feature.client.SectionCodesFeature;
import com.eeeeeeruki.minecrafttweak.network.LongChatNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
//#if NEO21
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
//#elif FORGELIKE
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.common.MinecraftForge;
//#else
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
//#endif

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * チャットの文字数を増やす（クライアント側）。
 * チャット欄の上限を設定の文字数にして、256文字を超えたものだけ、ここで送り方を変える（ChatScreenMixin から呼ぶ）。
 */
public final class LongChat {
    public static final int VANILLA = 256;
    /** サーバーにこのmodがないときに、分けて送る残り。 */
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
//#if NEO21
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> onTick());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> QUEUE.clear());
//#elif FORGELIKE
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) {
                onTick();
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> QUEUE.clear());
//#else
        ClientTickEvents.END_CLIENT_TICK.register(mc -> onTick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(QUEUE::clear));
//#endif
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
//#if not FABRIC
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
//#endif
//#if NEO21 and MC>=12005
        return connection != null
                && ((net.neoforged.neoforge.common.extensions.ICommonPacketListener) connection).hasChannel(LongChatNetwork.Message.TYPE);
//#elif NEOFORGE
        return connection != null && net.neoforged.neoforge.network.registration.NetworkRegistry.getInstance().isConnected(connection, LongChatNetwork.ID);
//#elif FORGELIKE
        return connection != null && LongChatNetwork.CHANNEL.isRemotePresent(connection.getConnection());
//#elif FABRIC and MC>=12005
        return Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(LongChatNetwork.Message.TYPE);
//#else
        return Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(LongChatNetwork.ID);
//#endif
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
        Minecraft mc = Minecraft.getInstance();
        if (text == null || mc.player == null || mc.getConnection() == null) {
            return false;
        }
        if (SectionCodesFeature.has(text)) {
            if (canSendSection()) {
                if (addToRecentChat) {
                    mc.gui.getChat().addRecentChat(text);
                }
                boolean section = text.startsWith("/");
                LongChatNetwork.send(section, section ? text.substring(1) : text);
                return true;
            }
            text = SectionCodesFeature.strip(text);
        }
        if (!enabled() || text.length() <= VANILLA) {
            return false;
        }
        if (addToRecentChat) {
            mc.gui.getChat().addRecentChat(text);
        }
        boolean command = text.startsWith("/");
        if (serverSupports()) {
            LongChatNetwork.send(command, command ? text.substring(1) : text);
            return true;
        }
        if (command) {
            mc.gui.getChat().addMessage(Component.translatable("minecrafttweak.longer_chat.command_too_long", text.length())
                    .withStyle(ChatFormatting.RED));
            return true;
        }
        List<String> parts = split(text);
        mc.gui.getChat().addMessage(Component.translatable("minecrafttweak.longer_chat.splitting", parts.size())
                .withStyle(ChatFormatting.GRAY));
        QUEUE.addAll(parts);
        return true;
    }

    /**
     * ほかの機能からチャットに文を送る（長さはなんでもいい）。
     * 256文字以下ならそのまま、長いときは「チャットの文字数を増やす」がオンでサーバーにこのmodがあればまるごと、
     * そうでなければ256文字ずつに分けて1秒ごとに送る。
     */
    public static void sendText(String text) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (connection == null || text == null || text.isBlank()) {
            return;
        }
        text = outgoing(text);
        if (SectionCodesFeature.has(text)) {
            LongChatNetwork.send(false, text);
        } else if (text.length() <= VANILLA) {
            connection.sendChat(text);
        } else if (enabled() && serverSupports()) {
            LongChatNetwork.send(false, text);
        } else {
            QUEUE.addAll(split(text));
        }
    }

    /** 複数の行を順に送る。1行目はすぐ、残りは1秒ごと（1回のチャットには改行を入れられないため）。 */
    public static void sendLines(List<String> lines) {
        if (lines.isEmpty()) {
            return;
        }
        if (!QUEUE.isEmpty()) {
            for (String line : lines) {
                QUEUE.addAll(split(outgoing(line)));
            }
            return;
        }
        sendText(lines.get(0));
        for (String line : lines.subList(1, lines.size())) {
            QUEUE.addAll(split(outgoing(line)));
        }
        cooldown = 20;
    }

    /** 256文字ずつに分ける（できれば空白のところで）。 */
    static List<String> split(String text) {
        List<String> parts = new ArrayList<>();
        String rest = text;
        while (rest.length() > VANILLA) {
            int cut = rest.lastIndexOf(' ', VANILLA);
            if (cut < VANILLA / 2) {
                cut = VANILLA;
                // サロゲートペアの途中で切らない
                if (Character.isHighSurrogate(rest.charAt(cut - 1))) {
                    cut--;
                }
            }
            String part = rest.substring(0, cut).strip();
            if (!part.isEmpty()) {
                parts.add(part);
            }
            rest = rest.substring(cut).strip();
        }
        if (!rest.isEmpty()) {
            parts.add(rest);
        }
        return parts;
    }

    /** 分けたものを1秒に1つずつ送る（速く送りすぎるとサーバーにキックされる）。 */
    private static void onTick() {
        // ほかの人のサーバー（このmodあり）に入っている間は、ときどきホストの設定をたずねる
        Minecraft hostMc = Minecraft.getInstance();
        boolean onServer = hostMc.getConnection() != null && !hostMc.hasSingleplayerServer();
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
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (connection == null || mc.player == null) {
            QUEUE.clear();
            return;
        }
        String next = QUEUE.poll();
        if (SectionCodesFeature.has(next)) {
            LongChatNetwork.send(false, next);
        } else {
            connection.sendChat(next);
        }
        cooldown = 20;
    }
}
