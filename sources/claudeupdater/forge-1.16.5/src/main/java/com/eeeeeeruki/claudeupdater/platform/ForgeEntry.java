package com.eeeeeeruki.claudeupdater.platform;

import com.eeeeeeruki.claudeupdater.ClaudeUpdater;
import com.eeeeeeruki.claudeupdater.core.Env;
import com.eeeeeeruki.claudeupdater.core.InstalledMod;
import com.eeeeeeruki.claudeupdater.core.Log;
import com.eeeeeeruki.claudeupdater.core.UpdaterCore;
import org.apache.logging.log4j.Logger;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.moddiscovery.ModInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Forge and NeoForge entry point: starts the update check, and on the client the keys, buttons and screens. */
@Mod(ClaudeUpdater.MODID)
public class ForgeEntry {
    private static final Logger LOGGER = org.apache.logging.log4j.LogManager.getLogger("claudeupdater");

    public ForgeEntry() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        Log.info = s -> LOGGER.info(s);
        Log.warn = s -> LOGGER.warn(s);

        // optional on the other side: clients and servers do not both need it
        ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.fml.ExtensionPoint.DISPLAYTEST,
                () -> org.apache.commons.lang3.tuple.Pair.of(() -> net.minecraftforge.fml.network.FMLNetworkConstants.IGNORESERVERONLY, (remote, isServer) -> true));

        Path mods = FMLPaths.MODSDIR.get().toAbsolutePath().normalize();
        Env env = new Env(FMLPaths.GAMEDIR.get().toAbsolutePath().normalize(), mods, ClaudeUpdater.MC_VERSION, ClaudeUpdater.LOADER, selfJar());
        List<InstalledMod> installed = new ArrayList<>();
        Set<String> loaded = new HashSet<>();
        readMods(mods, installed, loaded);
        UpdaterCore.start(env, installed, loaded, FMLEnvironment.dist.isDedicatedServer());

        // /update (dedicated servers and single player worlds)
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.RegisterCommandsEvent e) ->
                com.eeeeeeruki.claudeupdater.command.UpdateCommand.register(e.getDispatcher()));

        if (FMLEnvironment.dist == Dist.CLIENT) {
            ForgeClient.init(modBus);
        }
    }

    private static Path selfJar() {
        try {
            return ModList.get().getModFileById(ClaudeUpdater.MODID).getFile().getFilePath();
        } catch (Throwable t) {
            LOGGER.warn("Claude MOD Updater: could not find its own jar: " + t);
            return null;
        }
    }

    /** Every loaded mod ID, and the mods whose jar sits directly in the mods folder (not the loader, not jar-in-jar). */
    private static void readMods(Path mods, List<InstalledMod> installed, Set<String> loaded) {
        for (ModInfo info : ModList.get().getMods()) {
            loaded.add(info.getModId());
            try {
                Path jar = ((net.minecraftforge.fml.loading.moddiscovery.ModFileInfo) info.getOwningFile()).getFile().getFilePath().toAbsolutePath().normalize();
                if (!Files.isRegularFile(jar) || !mods.equals(jar.getParent())) continue;
                installed.add(new InstalledMod(info.getModId(), info.getDisplayName(), info.getVersion().toString(), jar));
            } catch (Throwable ignored) {
            }
        }
    }
}
