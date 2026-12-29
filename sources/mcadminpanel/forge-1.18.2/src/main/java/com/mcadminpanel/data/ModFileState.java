package com.mcadminpanel.data;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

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

    public static void write(FriendlyByteBuf buf, ModFileState s) {
        buf.writeUtf(s.modId);
        buf.writeUtf(s.fileName);
        buf.writeUtf(s.modVersion);
        buf.writeBoolean(s.exists);
        buf.writeCollection(s.entries, ConfigEntryData::write);
    }

    public static ModFileState read(FriendlyByteBuf buf) {
        return new ModFileState(buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readBoolean(),
                buf.readList(ConfigEntryData::read));
    }

    public boolean installed() {
        return !modVersion.isEmpty();
    }
}
