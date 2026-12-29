package com.mcadminpanel.server;

import com.mcadminpanel.data.GameRuleEntry;
import com.mcadminpanel.network.S2CPayloads;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;

public final class GameRuleService {
    private GameRuleService() {
    }

    /** All registered rule keys (vanilla and modded), by id. */
    private static Map<String, GameRules.Key<?>> keys() {
        Map<String, GameRules.Key<?>> keys = new LinkedHashMap<>();
        GameRules.visitGameRuleTypes(new GameRules.GameRuleTypeVisitor() {
            @Override
            public <T extends GameRules.Value<T>> void visit(GameRules.Key<T> key, GameRules.Type<T> type) {
                keys.put(key.getId(), key);
            }
        });
        return keys;
    }

    public static S2CPayloads.GameRules list(MinecraftServer server) {
        GameRules rules = server.getGameRules();
        List<GameRuleEntry> out = new ArrayList<>();
        for (GameRules.Key<?> key : keys().values()) {
            GameRules.Value<?> value = rules.getRule(key);
            out.add(new GameRuleEntry(key.getId(), key.getCategory().name(),
                    value instanceof GameRules.BooleanValue, value.serialize()));
        }
        return new S2CPayloads.GameRules(out);
    }

    public static void set(ServerPlayer actor, String id, String rawValue) {
        if (!PermissionGuard.require(actor, false, "gamerule:" + id)) return;
        MinecraftServer server = actor.server;
        GameRules.Key<?> key = keys().get(id);
        if (key == null) {
            AdminLog.failure(actor, Component.translatable("mcadminpanel.error.unknown_gamerule", id));
            return;
        }
        GameRules.Value<?> value = server.getGameRules().getRule(key);
        String v = rawValue.trim();
        if (value instanceof GameRules.BooleanValue b) {
            boolean newValue;
            if (v.equalsIgnoreCase("toggle")) newValue = !b.get();
            else if (v.equalsIgnoreCase("true")) newValue = true;
            else if (v.equalsIgnoreCase("false")) newValue = false;
            else {
                AdminLog.failure(actor, Component.translatable("mcadminpanel.error.bad_value", v));
                return;
            }
            b.set(newValue, server);
        } else if (value instanceof GameRules.IntegerValue i) {
            try {
                i.set(Integer.parseInt(v), server);
            } catch (NumberFormatException e) {
                AdminLog.failure(actor, Component.translatable("mcadminpanel.error.bad_value", v));
                return;
            }
        } else {
            AdminLog.failure(actor, Component.translatable("mcadminpanel.error.unsupported_gamerule", id));
            return;
        }
        String newValue = value.serialize();
        AdminLog.success(actor, "gamerule " + id + " = " + newValue,
                Component.translatable("commands.gamerule.set", id, newValue));
        PanelWatchers.broadcast(server, list(server));
    }
}
