package com.mcadminpanel.network;

import com.mcadminpanel.server.ServerHandlers;
import java.util.function.Consumer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class PayloadRegistry {
    public static final String PROTOCOL = "1";

    /**
     * Set by the client setup. Keeps client-only classes out of this common class so a dedicated server never loads
     * them.
     */
    public static volatile Consumer<CustomPacketPayload> clientHandler = p -> {
    };

    private PayloadRegistry() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        // optional(): players without the mod (or servers without it) can still connect
        PayloadRegistrar r = event.registrar(PROTOCOL).optional();

        r.playToServer(C2SPayloads.PanelState.TYPE, C2SPayloads.PanelState.STREAM_CODEC, ServerHandlers::panelState);
        r.playToServer(C2SPayloads.Request.TYPE, C2SPayloads.Request.STREAM_CODEC, ServerHandlers::request);
        r.playToServer(C2SPayloads.PlayerAction.TYPE, C2SPayloads.PlayerAction.STREAM_CODEC, ServerHandlers::playerAction);
        r.playToServer(C2SPayloads.SetGameRule.TYPE, C2SPayloads.SetGameRule.STREAM_CODEC, ServerHandlers::setGameRule);
        r.playToServer(C2SPayloads.SetServerConfig.TYPE, C2SPayloads.SetServerConfig.STREAM_CODEC, ServerHandlers::setServerConfig);
        r.playToServer(C2SPayloads.SetModFile.TYPE, C2SPayloads.SetModFile.STREAM_CODEC, ServerHandlers::setModFile);

        r.playToClient(S2CPayloads.Hello.TYPE, S2CPayloads.Hello.STREAM_CODEC, PayloadRegistry::toClient);
        r.playToClient(S2CPayloads.Players.TYPE, S2CPayloads.Players.STREAM_CODEC, PayloadRegistry::toClient);
        r.playToClient(S2CPayloads.Inventory.TYPE, S2CPayloads.Inventory.STREAM_CODEC, PayloadRegistry::toClient);
        r.playToClient(S2CPayloads.GameRules.TYPE, S2CPayloads.GameRules.STREAM_CODEC, PayloadRegistry::toClient);
        r.playToClient(S2CPayloads.ServerConfigs.TYPE, S2CPayloads.ServerConfigs.STREAM_CODEC, PayloadRegistry::toClient);
        r.playToClient(S2CPayloads.ModFiles.TYPE, S2CPayloads.ModFiles.STREAM_CODEC, PayloadRegistry::toClient);
        r.playToClient(S2CPayloads.Result.TYPE, S2CPayloads.Result.STREAM_CODEC, PayloadRegistry::toClient);
    }

    private static void toClient(CustomPacketPayload payload, IPayloadContext ctx) {
        clientHandler.accept(payload);
    }
}
