package com.mcadminpanel.network;

import com.mcadminpanel.data.ConfigEntryData;
import com.mcadminpanel.data.GameRuleEntry;
import com.mcadminpanel.data.ModFileState;
import com.mcadminpanel.data.PlayerSnapshot;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Server → client packets. */
public final class S2CPayloads {
    private S2CPayloads() {
    }

    /** Sent on login so the client knows which permission level unlocks the panel. */
    public record Hello(int requiredLevel, int sensitiveLevel) {
        public void write(FriendlyByteBuf buf) {
            buf.writeVarInt(requiredLevel);
            buf.writeVarInt(sensitiveLevel);
        }

        public static Hello read(FriendlyByteBuf buf) {
            return new Hello(buf.readVarInt(), buf.readVarInt());
        }
    }

    public record Players(List<PlayerSnapshot> players) {
        public void write(FriendlyByteBuf buf) {
            buf.writeCollection(players, PlayerSnapshot::write);
        }

        public static Players read(FriendlyByteBuf buf) {
            return new Players(buf.readList(PlayerSnapshot::read));
        }
    }

    /** Main inventory (0-35), armor (36-39) and offhand (40) of the focused player. */
    public record Inventory(UUID player, List<ItemStack> items) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUUID(player);
            buf.writeCollection(items, FriendlyByteBuf::writeItem);
        }

        public static Inventory read(FriendlyByteBuf buf) {
            return new Inventory(buf.readUUID(), buf.readList(FriendlyByteBuf::readItem));
        }
    }

    public record GameRules(List<GameRuleEntry> rules) {
        public void write(FriendlyByteBuf buf) {
            buf.writeCollection(rules, GameRuleEntry::write);
        }

        public static GameRules read(FriendlyByteBuf buf) {
            return new GameRules(buf.readList(GameRuleEntry::read));
        }
    }

    public record ServerConfigs(boolean editable, List<ConfigEntryData> entries) {
        public void write(FriendlyByteBuf buf) {
            buf.writeBoolean(editable);
            buf.writeCollection(entries, ConfigEntryData::write);
        }

        public static ServerConfigs read(FriendlyByteBuf buf) {
            return new ServerConfigs(buf.readBoolean(), buf.readList(ConfigEntryData::read));
        }
    }

    /** Config files of popular mods on the server. {@code editable} is false if the server disallows editing. */
    public record ModFiles(boolean editable, List<ModFileState> files) {
        public void write(FriendlyByteBuf buf) {
            buf.writeBoolean(editable);
            buf.writeCollection(files, ModFileState::write);
        }

        public static ModFiles read(FriendlyByteBuf buf) {
            return new ModFiles(buf.readBoolean(), buf.readList(ModFileState::read));
        }
    }

    /** Outcome of a request, shown in the panel's status line. */
    public record Result(boolean ok, Component message) {
        public void write(FriendlyByteBuf buf) {
            buf.writeBoolean(ok);
            buf.writeComponent(message);
        }

        public static Result read(FriendlyByteBuf buf) {
            return new Result(buf.readBoolean(), buf.readComponent());
        }
    }
}
