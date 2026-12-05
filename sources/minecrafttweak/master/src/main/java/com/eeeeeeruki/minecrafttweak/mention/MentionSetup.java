//#file-if MENTION
package com.eeeeeeruki.minecrafttweak.mention;

import com.eeeeeeruki.minecrafttweak.mention.client.MentionKey;
import com.eeeeeeruki.minecrafttweak.mention.client.MentionSuggestions;
import com.eeeeeeruki.minecrafttweak.mention.client.ReplyClient;
import com.eeeeeeruki.minecrafttweak.mention.network.MentionNetwork;
import net.minecraft.server.level.ServerPlayer;
//#if NEOFORGE
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
//#else
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
//#endif

/** メンションの準備（前の Mention Mod の MentionMod クラス）。 */
public final class MentionSetup {
    private static boolean done;
    private static boolean clientDone;

    private MentionSetup() {
    }

    public static void init(IEventBus modBus) {
        if (done) {
            return;
        }
        done = true;
//#if NEOFORGE
        modBus.addListener(MentionNetwork::register);
        NeoForge.EVENT_BUS.addListener(ServerChatHandler::onChat);
        NeoForge.EVENT_BUS.addListener(MentionSetup::onLogout);
        NeoForge.EVENT_BUS.addListener(MentionSetup::onLogin);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> ServerChatHandler.resetAi());
//#else
        MentionNetwork.register();
        MinecraftForge.EVENT_BUS.addListener(ServerChatHandler::onChat);
        MinecraftForge.EVENT_BUS.addListener(MentionSetup::onLogout);
        MinecraftForge.EVENT_BUS.addListener(MentionSetup::onLogin);
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> ServerChatHandler.resetAi());
//#endif
    }

    public static void initClient(IEventBus modBus) {
        if (clientDone) {
            return;
        }
        clientDone = true;
        ReplyClient.init();
        MentionKey.init(modBus);
        MentionSuggestions.init();
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && com.eeeeeeruki.minecrafttweak.feature.client.MentionFeature.on()) {
            MentionNetwork.sendFeatures(sp, CallAiBridge.available());
        }
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            MentionNetwork.broadcastReplyStatus(sp.getServer(), sp.getUUID(), false);
        }
    }
}
