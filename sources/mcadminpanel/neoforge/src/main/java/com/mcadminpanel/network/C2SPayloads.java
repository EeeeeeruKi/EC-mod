package com.mcadminpanel.network;

import com.mcadminpanel.McAdminPanel;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client → server packets. Every one of them is permission-checked on the server. */
public final class C2SPayloads {
    private C2SPayloads() {
    }

    static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAdminPanel.MODID, path));
    }

    /** The panel was opened/closed, and which player (if any) is focused for inventory updates. */
    public record PanelState(boolean open, Optional<UUID> focus) implements CustomPacketPayload {
        public static final Type<PanelState> TYPE = payloadType("panel_state");
        public static final StreamCodec<RegistryFriendlyByteBuf, PanelState> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, PanelState::open,
                UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs::optional), PanelState::focus,
                PanelState::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public enum RequestKind {
        GAMERULES, SERVER_CONFIGS, PLAYERS, MOD_FILES
    }

    public record Request(RequestKind kind) implements CustomPacketPayload {
        public static final Type<Request> TYPE = payloadType("request");
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT.map(i -> RequestKind.values()[Math.floorMod(i, RequestKind.values().length)], Enum::ordinal),
                Request::kind,
                Request::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** An action on a player; see {@code PlayerService} for the list of actions and argument formats. */
    public record PlayerAction(UUID target, String action, String arg) implements CustomPacketPayload {
        public static final Type<PlayerAction> TYPE = payloadType("player_action");
        public static final StreamCodec<RegistryFriendlyByteBuf, PlayerAction> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PlayerAction::target,
                ByteBufCodecs.stringUtf8(64), PlayerAction::action,
                ByteBufCodecs.stringUtf8(512), PlayerAction::arg,
                PlayerAction::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Sets a gamerule. {@code value} may be {@code "toggle"} for boolean rules. */
    public record SetGameRule(String id, String value) implements CustomPacketPayload {
        public static final Type<SetGameRule> TYPE = payloadType("set_gamerule");
        public static final StreamCodec<RegistryFriendlyByteBuf, SetGameRule> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(256), SetGameRule::id,
                ByteBufCodecs.stringUtf8(64), SetGameRule::value,
                SetGameRule::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SetServerConfig(String fileName, List<String> path, String value) implements CustomPacketPayload {
        public static final Type<SetServerConfig> TYPE = payloadType("set_server_config");
        public static final StreamCodec<RegistryFriendlyByteBuf, SetServerConfig> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(512), SetServerConfig::fileName,
                ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(32)), SetServerConfig::path,
                ByteBufCodecs.stringUtf8(Short.MAX_VALUE), SetServerConfig::value,
                SetServerConfig::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
    /** Changes one value in a popular mod's config file on the server. */
    public record SetModFile(String modId, String fileName, List<String> path, String value) implements CustomPacketPayload {
        public static final Type<SetModFile> TYPE = payloadType("set_mod_file");
        public static final StreamCodec<RegistryFriendlyByteBuf, SetModFile> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(256), SetModFile::modId,
                ByteBufCodecs.stringUtf8(512), SetModFile::fileName,
                ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(32)), SetModFile::path,
                ByteBufCodecs.stringUtf8(Short.MAX_VALUE), SetModFile::value,
                SetModFile::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
