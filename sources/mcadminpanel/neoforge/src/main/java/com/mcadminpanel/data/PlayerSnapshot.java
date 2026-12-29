package com.mcadminpanel.data;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Read-only view of an online player, pushed to open panels. */
public record PlayerSnapshot(
        UUID id,
        String name,
        float health,
        float maxHealth,
        int food,
        float saturation,
        int xpLevel,
        int gameMode,
        String dimension,
        double x,
        double y,
        double z,
        int ping,
        int opLevel,
        boolean mayFly,
        boolean flying,
        boolean invulnerable,
        List<Effect> effects) {

    public record Effect(String id, int amplifier, int duration) {
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, PlayerSnapshot> STREAM_CODEC = StreamCodec.of(
            (buf, s) -> {
                buf.writeUUID(s.id);
                buf.writeUtf(s.name);
                buf.writeFloat(s.health);
                buf.writeFloat(s.maxHealth);
                buf.writeVarInt(s.food);
                buf.writeFloat(s.saturation);
                buf.writeVarInt(s.xpLevel);
                buf.writeVarInt(s.gameMode);
                buf.writeUtf(s.dimension);
                buf.writeDouble(s.x);
                buf.writeDouble(s.y);
                buf.writeDouble(s.z);
                buf.writeVarInt(s.ping);
                buf.writeVarInt(s.opLevel);
                buf.writeBoolean(s.mayFly);
                buf.writeBoolean(s.flying);
                buf.writeBoolean(s.invulnerable);
                buf.writeVarInt(s.effects.size());
                for (Effect e : s.effects) {
                    buf.writeUtf(e.id);
                    buf.writeVarInt(e.amplifier);
                    buf.writeVarInt(e.duration);
                }
            },
            buf -> {
                UUID id = buf.readUUID();
                String name = buf.readUtf();
                float health = buf.readFloat();
                float maxHealth = buf.readFloat();
                int food = buf.readVarInt();
                float saturation = buf.readFloat();
                int xp = buf.readVarInt();
                int gameMode = buf.readVarInt();
                String dim = buf.readUtf();
                double x = buf.readDouble();
                double y = buf.readDouble();
                double z = buf.readDouble();
                int ping = buf.readVarInt();
                int op = buf.readVarInt();
                boolean mayFly = buf.readBoolean();
                boolean flying = buf.readBoolean();
                boolean invuln = buf.readBoolean();
                int n = buf.readVarInt();
                List<Effect> effects = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    effects.add(new Effect(buf.readUtf(), buf.readVarInt(), buf.readVarInt()));
                }
                return new PlayerSnapshot(id, name, health, maxHealth, food, saturation, xp, gameMode, dim,
                        x, y, z, ping, op, mayFly, flying, invuln, effects);
            });
}
