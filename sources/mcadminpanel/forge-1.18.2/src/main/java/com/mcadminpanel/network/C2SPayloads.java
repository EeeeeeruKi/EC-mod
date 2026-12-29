package com.mcadminpanel.network;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

/** Client → server packets. Every one of them is permission-checked on the server. */
public final class C2SPayloads {
    private C2SPayloads() {
    }

    static void writeStrings(FriendlyByteBuf buf, List<String> list, int maxLength) {
        buf.writeVarInt(list.size());
        for (String s : list) buf.writeUtf(s, maxLength);
    }

    static List<String> readStrings(FriendlyByteBuf buf, int maxCount, int maxLength) {
        int n = buf.readVarInt();
        if (n < 0 || n > maxCount) throw new IllegalArgumentException("Too many entries: " + n);
        List<String> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(buf.readUtf(maxLength));
        return out;
    }

    /** The panel was opened/closed, and which player (if any) is focused for inventory updates. */
    public record PanelState(boolean open, Optional<UUID> focus) {
        public void write(FriendlyByteBuf buf) {
            buf.writeBoolean(open);
            buf.writeOptional(focus, FriendlyByteBuf::writeUUID);
        }

        public static PanelState read(FriendlyByteBuf buf) {
            return new PanelState(buf.readBoolean(), buf.readOptional(FriendlyByteBuf::readUUID));
        }
    }

    public enum RequestKind {
        GAMERULES, SERVER_CONFIGS, PLAYERS, MOD_FILES
    }

    public record Request(RequestKind kind) {
        public void write(FriendlyByteBuf buf) {
            buf.writeVarInt(kind.ordinal());
        }

        public static Request read(FriendlyByteBuf buf) {
            RequestKind[] values = RequestKind.values();
            return new Request(values[Math.floorMod(buf.readVarInt(), values.length)]);
        }
    }

    /** An action on a player; see {@code PlayerService} for the list of actions and argument formats. */
    public record PlayerAction(UUID target, String action, String arg) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUUID(target);
            buf.writeUtf(action, 64);
            buf.writeUtf(arg, 512);
        }

        public static PlayerAction read(FriendlyByteBuf buf) {
            return new PlayerAction(buf.readUUID(), buf.readUtf(64), buf.readUtf(512));
        }
    }

    /** Sets a gamerule. {@code value} may be {@code "toggle"} for boolean rules. */
    public record SetGameRule(String id, String value) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(id, 256);
            buf.writeUtf(value, 64);
        }

        public static SetGameRule read(FriendlyByteBuf buf) {
            return new SetGameRule(buf.readUtf(256), buf.readUtf(64));
        }
    }

    public record SetServerConfig(String fileName, List<String> path, String value) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(fileName, 512);
            writeStrings(buf, path, 256);
            buf.writeUtf(value, Short.MAX_VALUE);
        }

        public static SetServerConfig read(FriendlyByteBuf buf) {
            return new SetServerConfig(buf.readUtf(512), readStrings(buf, 32, 256), buf.readUtf(Short.MAX_VALUE));
        }
    }

    /** Changes one value in a popular mod's config file on the server. */
    public record SetModFile(String modId, String fileName, List<String> path, String value) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(modId, 256);
            buf.writeUtf(fileName, 512);
            writeStrings(buf, path, 256);
            buf.writeUtf(value, Short.MAX_VALUE);
        }

        public static SetModFile read(FriendlyByteBuf buf) {
            return new SetModFile(buf.readUtf(256), buf.readUtf(512), readStrings(buf, 32, 256), buf.readUtf(Short.MAX_VALUE));
        }
    }
}
