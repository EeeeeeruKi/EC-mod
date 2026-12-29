package com.mcadminpanel.data;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** One gamerule as seen by the server. {@code category} is the {@code GameRules.Category} enum name. */
public record GameRuleEntry(String id, String category, boolean bool, String value) {
    public static final StreamCodec<ByteBuf, GameRuleEntry> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, GameRuleEntry::id,
            ByteBufCodecs.STRING_UTF8, GameRuleEntry::category,
            ByteBufCodecs.BOOL, GameRuleEntry::bool,
            ByteBufCodecs.STRING_UTF8, GameRuleEntry::value,
            GameRuleEntry::new);

    public String descriptionId() {
        return "gamerule." + id;
    }
}
