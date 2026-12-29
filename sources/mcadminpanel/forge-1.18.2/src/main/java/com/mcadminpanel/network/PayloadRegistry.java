package com.mcadminpanel.network;

import com.mcadminpanel.McAdminPanel;
import com.mcadminpanel.server.ServerHandlers;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class PayloadRegistry {
    public static final String PROTOCOL = "2";

    // acceptMissingOr: players without the mod (or servers without it) can still connect
    public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation(McAdminPanel.MODID, "main"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL))
            .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL))
            .simpleChannel();

    /**
     * Set by the client setup. Keeps client-only classes out of this common class so a dedicated server never loads
     * them.
     */
    public static volatile Consumer<Object> clientHandler = p -> {
    };

    private static int nextId;

    private PayloadRegistry() {
    }

    private static <T> void toServer(Class<T> type, BiConsumer<T, FriendlyByteBuf> writer,
                                     Function<FriendlyByteBuf, T> reader, BiConsumer<T, ServerPlayer> handler) {
        CHANNEL.messageBuilder(type, nextId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(writer).decoder(reader)
                .consumer(onMainThread((T msg, NetworkEvent.Context ctx) -> {
                    ServerPlayer sender = ctx.getSender();
                    if (sender != null) handler.accept(msg, sender);
                }))
                .add();
    }

    private static <T> void toClient(Class<T> type, BiConsumer<T, FriendlyByteBuf> writer,
                                     Function<FriendlyByteBuf, T> reader) {
        CHANNEL.messageBuilder(type, nextId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(writer).decoder(reader)
                .consumer(onMainThread((T msg, NetworkEvent.Context ctx) -> clientHandler.accept(msg)))
                .add();
    }

    private static <T> BiConsumer<T, Supplier<NetworkEvent.Context>> onMainThread(BiConsumer<T, NetworkEvent.Context> handler) {
        return (msg, supplier) -> {
            NetworkEvent.Context ctx = supplier.get();
            ctx.enqueueWork(() -> handler.accept(msg, ctx));
            ctx.setPacketHandled(true);
        };
    }

    public static void register() {
        toServer(C2SPayloads.PanelState.class, C2SPayloads.PanelState::write, C2SPayloads.PanelState::read, ServerHandlers::panelState);
        toServer(C2SPayloads.Request.class, C2SPayloads.Request::write, C2SPayloads.Request::read, ServerHandlers::request);
        toServer(C2SPayloads.PlayerAction.class, C2SPayloads.PlayerAction::write, C2SPayloads.PlayerAction::read, ServerHandlers::playerAction);
        toServer(C2SPayloads.SetGameRule.class, C2SPayloads.SetGameRule::write, C2SPayloads.SetGameRule::read, ServerHandlers::setGameRule);
        toServer(C2SPayloads.SetServerConfig.class, C2SPayloads.SetServerConfig::write, C2SPayloads.SetServerConfig::read, ServerHandlers::setServerConfig);
        toServer(C2SPayloads.SetModFile.class, C2SPayloads.SetModFile::write, C2SPayloads.SetModFile::read, ServerHandlers::setModFile);

        toClient(S2CPayloads.Hello.class, S2CPayloads.Hello::write, S2CPayloads.Hello::read);
        toClient(S2CPayloads.Players.class, S2CPayloads.Players::write, S2CPayloads.Players::read);
        toClient(S2CPayloads.Inventory.class, S2CPayloads.Inventory::write, S2CPayloads.Inventory::read);
        toClient(S2CPayloads.GameRules.class, S2CPayloads.GameRules::write, S2CPayloads.GameRules::read);
        toClient(S2CPayloads.ServerConfigs.class, S2CPayloads.ServerConfigs::write, S2CPayloads.ServerConfigs::read);
        toClient(S2CPayloads.ModFiles.class, S2CPayloads.ModFiles::write, S2CPayloads.ModFiles::read);
        toClient(S2CPayloads.Result.class, S2CPayloads.Result::write, S2CPayloads.Result::read);
    }

    /** True if the player's client has this mod (so it understands our packets). */
    public static boolean hasMod(ServerPlayer player) {
        return CHANNEL.isRemotePresent(player.connection.connection);
    }

    public static boolean remoteHasMod(Connection connection) {
        return CHANNEL.isRemotePresent(connection);
    }

    public static void sendToPlayer(ServerPlayer player, Object message) {
        if (hasMod(player)) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }
}
