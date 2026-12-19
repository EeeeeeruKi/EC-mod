//#file-if FORGELIKE or NEO21
package com.eeeeeeruki.claudeupdater.platform;

import com.eeeeeeruki.claudeupdater.ClaudeUpdater;
import com.eeeeeeruki.claudeupdater.core.Env;
import com.eeeeeeruki.claudeupdater.core.InstalledMod;
import com.eeeeeeruki.claudeupdater.core.Log;
import com.eeeeeeruki.claudeupdater.core.UpdaterCore;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
//#if NEO21
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModInfo;
//#else
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
//#endif
//#if FORGELIKE and MC>=11700
import net.minecraftforge.forgespi.language.IModInfo;
//#elif FORGELIKE
import net.minecraftforge.fml.loading.moddiscovery.ModInfo;
//#endif

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Forge and NeoForge entry point: starts the update check, and on the client the keys, buttons and screens. */
@Mod(ClaudeUpdater.MODID)
public class ForgeEntry {
    private static final Logger LOGGER = LogUtils.getLogger();

//#if NEO21
    public ForgeEntry(IEventBus modBus, ModContainer container) {
//#elif FORGE and MC>=12100
    public ForgeEntry(FMLJavaModLoadingContext context) {
        IEventBus modBus = context.getModEventBus();
//#else
    public ForgeEntry() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
//#endif
        Log.info = s -> LOGGER.info(s);
        Log.warn = s -> LOGGER.warn(s);

        // optional on the other side: clients and servers do not both need it
//#if FORGE and MC<11700
        ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.fml.ExtensionPoint.DISPLAYTEST,
                () -> org.apache.commons.lang3.tuple.Pair.of(() -> net.minecraftforge.fml.network.FMLNetworkConstants.IGNORESERVERONLY, (remote, isServer) -> true));
//#elif FORGE and MC<12002
        ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.fml.IExtensionPoint.DisplayTest.class,
                () -> new net.minecraftforge.fml.IExtensionPoint.DisplayTest(
                        () -> net.minecraftforge.network.NetworkConstants.IGNORESERVERONLY, (remote, isServer) -> true));
//#endif

        Path mods = FMLPaths.MODSDIR.get().toAbsolutePath().normalize();
        Env env = new Env(FMLPaths.GAMEDIR.get().toAbsolutePath().normalize(), mods, ClaudeUpdater.MC_VERSION, ClaudeUpdater.LOADER, selfJar());
        List<InstalledMod> installed = new ArrayList<>();
        Set<String> loaded = new HashSet<>();
        readMods(mods, installed, loaded);
        UpdaterCore.start(env, installed, loaded, FMLEnvironment.dist.isDedicatedServer());

        // /update (dedicated servers and single player worlds)
//#if NEO21
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) ->
                com.eeeeeeruki.claudeupdater.command.UpdateCommand.register(e.getDispatcher()));
//#elif NEOFORGE
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) ->
                com.eeeeeeruki.claudeupdater.command.UpdateCommand.register(e.getDispatcher()));
//#elif FEB7
        net.minecraftforge.event.RegisterCommandsEvent.BUS.addListener((net.minecraftforge.event.RegisterCommandsEvent e) ->
                com.eeeeeeruki.claudeupdater.command.UpdateCommand.register(e.getDispatcher()));
//#else
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.RegisterCommandsEvent e) ->
                com.eeeeeeruki.claudeupdater.command.UpdateCommand.register(e.getDispatcher()));
//#endif

        if (FMLEnvironment.dist == Dist.CLIENT) {
//#if NEO21
            ForgeClient.init(modBus, container);
//#elif FORGE and MC>=12100
            ForgeClient.init(modBus, context);
//#else
            ForgeClient.init(modBus);
//#endif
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
//#if FORGELIKE and MC<11700
        for (ModInfo info : ModList.get().getMods()) {
//#else
        for (IModInfo info : ModList.get().getMods()) {
//#endif
            loaded.add(info.getModId());
            try {
                Path jar = info.getOwningFile().getFile().getFilePath().toAbsolutePath().normalize();
                if (!Files.isRegularFile(jar) || !mods.equals(jar.getParent())) continue;
                installed.add(new InstalledMod(info.getModId(), info.getDisplayName(), info.getVersion().toString(), jar));
            } catch (Throwable ignored) {
            }
        }
    }
}
