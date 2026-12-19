//#file-if FABRIC
package com.eeeeeeruki.claudeupdater.platform;

import com.eeeeeeruki.claudeupdater.ClaudeUpdater;
import com.eeeeeeruki.claudeupdater.core.Env;
import com.eeeeeeruki.claudeupdater.core.InstalledMod;
import com.eeeeeeruki.claudeupdater.core.Log;
import com.eeeeeeruki.claudeupdater.core.UpdaterCore;
import com.mojang.logging.LogUtils;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Fabric main entry point (both sides): starts the update check. Keys, buttons and screens are in FabricClient. */
public class FabricEntry implements ModInitializer {
    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public void onInitialize() {
        Log.info = s -> LOGGER.info(s);
        Log.warn = s -> LOGGER.warn(s);

        FabricLoader fl = FabricLoader.getInstance();
        Path game = fl.getGameDir().toAbsolutePath().normalize();
        Path mods = game.resolve("mods").normalize();
        Path self = null;
        ModContainer me = fl.getModContainer(ClaudeUpdater.MODID).orElse(null);
        if (me != null && me.getOrigin().getKind() == ModOrigin.Kind.PATH && !me.getOrigin().getPaths().isEmpty()) {
            self = me.getOrigin().getPaths().get(0);
        }
        Env env = new Env(game, mods, ClaudeUpdater.MC_VERSION, ClaudeUpdater.LOADER, self);
        Set<String> loaded = new HashSet<>();
        for (ModContainer c : fl.getAllMods()) {
            loaded.add(c.getMetadata().getId());
            loaded.addAll(c.getMetadata().getProvides()); // e.g. Fabric API also answers to "fabric"
        }
        UpdaterCore.start(env, installedMods(fl, mods), loaded, fl.getEnvironmentType() == EnvType.SERVER);

        // /update (dedicated servers and single player worlds)
//#if MC>=11900
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                com.eeeeeeruki.claudeupdater.command.UpdateCommand.register(dispatcher));
//#else
        net.fabricmc.fabric.api.command.v1.CommandRegistrationCallback.EVENT.register((dispatcher, dedicated) ->
                com.eeeeeeruki.claudeupdater.command.UpdateCommand.register(dispatcher));
//#endif
    }

    private static List<InstalledMod> installedMods(FabricLoader fl, Path mods) {
        List<InstalledMod> out = new ArrayList<>();
        for (ModContainer c : fl.getAllMods()) {
            try {
                if (c.getContainingMod().isPresent()) continue; // jar-in-jar library
                if (c.getOrigin().getKind() != ModOrigin.Kind.PATH) continue;
                for (Path p : c.getOrigin().getPaths()) {
                    Path jar = p.toAbsolutePath().normalize();
                    // only jars sitting directly in the mods folder
                    if (!Files.isRegularFile(jar) || !mods.equals(jar.getParent())) continue;
                    out.add(new InstalledMod(c.getMetadata().getId(), c.getMetadata().getName(),
                            c.getMetadata().getVersion().getFriendlyString(), jar));
                }
            } catch (Throwable ignored) {
            }
        }
        return out;
    }
}
