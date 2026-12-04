//#file-if FABRIC
package com.eeeeeeruki.minecrafttweak.platform;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** ローダーごとに違う「場所」や「MODの一覧」を引くところ（Fabric 版）。 */
public final class Platform {
    private Platform() {
    }

    public static final String LOADER = "fabric";

    public static Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    public static Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    public static Path modsDir() {
        return gameDir().resolve("mods");
    }

    public static boolean isClient() {
        return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
    }

    public static boolean isLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    public static String modVersion(String modId) {
        return FabricLoader.getInstance().getModContainer(modId)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    /** 入っているMOD（id・表示名・jarの場所）。jarの中に入っているMODは場所が null。 */
    public record ModFile(String id, String name, Path path) {
    }

    public static List<ModFile> mods() {
        List<ModFile> list = new ArrayList<>();
        for (ModContainer c : FabricLoader.getInstance().getAllMods()) {
            Path path = null;
            try {
                if (c.getOrigin().getKind() == ModOrigin.Kind.PATH && !c.getOrigin().getPaths().isEmpty()) {
                    path = c.getOrigin().getPaths().get(0);
                }
            } catch (Throwable ignored) {
                // 場所が分からないMOD
            }
            list.add(new ModFile(c.getMetadata().getId(), c.getMetadata().getName(), path));
        }
        return list;
    }
}
