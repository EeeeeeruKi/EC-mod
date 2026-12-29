package com.mcadminpanel.data;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One config file of a popular mod as read from disk.
 *
 * @param modId      definition id (the mod id)
 * @param fileName   path relative to the config folder
 * @param modVersion installed version of the mod on the side that read the file, or "" if not installed
 * @param exists     whether the file exists
 * @param entries    values found in the file (plus defined defaults for formats where missing keys are allowed)
 */
public record ModFileState(String modId, String fileName, String modVersion, boolean exists,
                           List<ConfigEntryData> entries) {

    public static final StreamCodec<FriendlyByteBuf, ModFileState> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ModFileState::modId,
            ByteBufCodecs.STRING_UTF8, ModFileState::fileName,
            ByteBufCodecs.STRING_UTF8, ModFileState::modVersion,
            ByteBufCodecs.BOOL, ModFileState::exists,
            ConfigEntryData.STREAM_CODEC.apply(ByteBufCodecs.list()), ModFileState::entries,
            ModFileState::new);

    public boolean installed() {
        return !modVersion.isEmpty();
    }
}
