package com.mcadminpanel.network;

import com.mcadminpanel.data.ConfigEntryData;
import com.mcadminpanel.data.GameRuleEntry;
import com.mcadminpanel.data.ModFileState;
import com.mcadminpanel.data.PlayerSnapshot;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/** Server → client packets. */
public final class S2CPayloads {
    private S2CPayloads() {
    }

    /** Sent on login so the client knows which permission level unlocks the panel. */
    public record Hello(int requiredLevel, int sensitiveLevel) implements CustomPacketPayload {
        public static final Type<Hello> TYPE = C2SPayloads.payloadType("hello");
        public static final StreamCodec<RegistryFriendlyByteBuf, Hello> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Hello::requiredLevel,
                ByteBufCodecs.VAR_INT, Hello::sensitiveLevel,
                Hello::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Players(List<PlayerSnapshot> players) implements CustomPacketPayload {
        public static final Type<Players> TYPE = C2SPayloads.payloadType("players");
        public static final StreamCodec<RegistryFriendlyByteBuf, Players> STREAM_CODEC = StreamCodec.composite(
                PlayerSnapshot.STREAM_CODEC.apply(ByteBufCodecs.list()), Players::players,
                Players::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Main inventory (0-35), armor (36-39) and offhand (40) of the focused player. */
    public record Inventory(UUID player, List<ItemStack> items) implements CustomPacketPayload {
        public static final Type<Inventory> TYPE = C2SPayloads.payloadType("inventory");
        public static final StreamCodec<RegistryFriendlyByteBuf, Inventory> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Inventory::player,
                ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list()), Inventory::items,
                Inventory::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record GameRules(List<GameRuleEntry> rules) implements CustomPacketPayload {
        public static final Type<GameRules> TYPE = C2SPayloads.payloadType("gamerules");
        public static final StreamCodec<RegistryFriendlyByteBuf, GameRules> STREAM_CODEC = StreamCodec.composite(
                GameRuleEntry.STREAM_CODEC.apply(ByteBufCodecs.list()), GameRules::rules,
                GameRules::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ServerConfigs(boolean editable, List<ConfigEntryData> entries) implements CustomPacketPayload {
        public static final Type<ServerConfigs> TYPE = C2SPayloads.payloadType("server_configs");
        public static final StreamCodec<RegistryFriendlyByteBuf, ServerConfigs> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, ServerConfigs::editable,
                ConfigEntryData.STREAM_CODEC.apply(ByteBufCodecs.list()), ServerConfigs::entries,
                ServerConfigs::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Outcome of a request, shown in the panel's status line. */
    public record Result(boolean ok, Component message) implements CustomPacketPayload {
        public static final Type<Result> TYPE = C2SPayloads.payloadType("result");
        public static final StreamCodec<RegistryFriendlyByteBuf, Result> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Result::ok,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Result::message,
                Result::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
    /** Config files of popular mods on the server. {@code editable} is false if the server disallows editing. */
    public record ModFiles(boolean editable, List<ModFileState> files) implements CustomPacketPayload {
        public static final Type<ModFiles> TYPE = C2SPayloads.payloadType("mod_files");
        public static final StreamCodec<RegistryFriendlyByteBuf, ModFiles> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, ModFiles::editable,
                ModFileState.STREAM_CODEC.apply(ByteBufCodecs.list()), ModFiles::files,
                ModFiles::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
