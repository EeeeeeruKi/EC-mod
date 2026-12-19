package com.eeeeeeruki.claudeupdater.platform;

import com.eeeeeeruki.claudeupdater.ClaudeUpdater;
import com.eeeeeeruki.claudeupdater.core.Env;
import com.eeeeeeruki.claudeupdater.core.InstalledMod;
import com.eeeeeeruki.claudeupdater.core.Log;
import com.eeeeeeruki.claudeupdater.core.UpdaterCore;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.ModContainer;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.network.NetworkCheckHandler;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Forge 1.12.2 entry point. */
@Mod(modid = ClaudeUpdater.MODID, name = "Claude MOD Updater", version = "@@MOD_VERSION@@",
        acceptedMinecraftVersions = "[1.12.2]",
        guiFactory = "com.eeeeeeruki.claudeupdater.client.LegacyGuiFactory")
public class LegacyEntry {
    private static final Logger LOGGER = LogManager.getLogger("claudeupdater");

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        Log.info = s -> LOGGER.info(s);
        Log.warn = s -> LOGGER.warn(s);

        Path game = event.getModConfigurationDirectory().getParentFile().toPath().toAbsolutePath().normalize();
        Path mods = game.resolve("mods").normalize();
        Path self = event.getSourceFile() != null ? event.getSourceFile().toPath().toAbsolutePath().normalize() : null;
        Env env = new Env(game, mods, ClaudeUpdater.MC_VERSION, ClaudeUpdater.LOADER, self);

        List<InstalledMod> installed = new ArrayList<>();
        Set<String> loaded = new HashSet<>(Loader.instance().getIndexedModList().keySet());
        for (ModContainer c : Loader.instance().getModList()) {
            try {
                File src = c.getSource();
                if (src == null || !src.isFile()) continue;
                Path jar = src.toPath().toAbsolutePath().normalize();
                if (!Files.isRegularFile(jar) || !mods.equals(jar.getParent())) continue;
                installed.add(new InstalledMod(c.getModId(), c.getName(), c.getVersion(), jar));
            } catch (Throwable ignored) {
            }
        }
        UpdaterCore.start(env, installed, loaded, event.getSide().isServer());

        if (event.getSide().isClient()) com.eeeeeeruki.claudeupdater.client.LegacyClient.init();
    }

    /** /update (dedicated servers and single player worlds). */
    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new com.eeeeeeruki.claudeupdater.command.UpdateCommand());
    }

    /** Optional on the other side: clients and servers do not both need it. */
    @NetworkCheckHandler
    public boolean checkRemote(Map<String, String> mods, Side side) {
        return true;
    }
}
