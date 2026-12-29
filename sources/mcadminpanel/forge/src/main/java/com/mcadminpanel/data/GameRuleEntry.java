package com.mcadminpanel.data;

import net.minecraft.network.FriendlyByteBuf;

/** One gamerule as seen by the server. {@code category} is the {@code GameRules.Category} enum name. */
public record GameRuleEntry(String id, String category, boolean bool, String value) {
    public static void write(FriendlyByteBuf buf, GameRuleEntry e) {
        buf.writeUtf(e.id);
        buf.writeUtf(e.category);
        buf.writeBoolean(e.bool);
        buf.writeUtf(e.value);
    }

    public static GameRuleEntry read(FriendlyByteBuf buf) {
        return new GameRuleEntry(buf.readUtf(), buf.readUtf(), buf.readBoolean(), buf.readUtf());
    }

    public String descriptionId() {
        return "gamerule." + id;
    }
}
