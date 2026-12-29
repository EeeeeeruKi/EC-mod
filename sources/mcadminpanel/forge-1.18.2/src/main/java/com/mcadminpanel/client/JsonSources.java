package com.mcadminpanel.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mcadminpanel.McAdminPanel;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Loads JSON definition files from two places: {@code assets/mcadminpanel/<folder>/*.json} (bundled, overridable by
 * resource packs) and {@code config/mcadminpanel/<folder>/*.json} (added by the user). Later files win.
 */
public final class JsonSources {
    private JsonSources() {
    }

    public static List<JsonObject> load(String folder) {
        List<JsonObject> out = new ArrayList<>();
        var manager = Minecraft.getInstance().getResourceManager();
        manager.listResources(folder, name -> name.endsWith(".json")).stream()
                .filter(rl -> rl.getNamespace().equals(McAdminPanel.MODID))
                .sorted().forEach(rl -> {
                    try (Resource res = manager.getResource(rl);
                         Reader reader = new java.io.InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8)) {
                        out.add(JsonParser.parseReader(reader).getAsJsonObject());
                    } catch (Exception ex) {
                        McAdminPanel.LOGGER.warn("Failed to read {}: {}", rl, ex.toString());
                    }
                });

        Path dir = FMLPaths.CONFIGDIR.get().resolve(McAdminPanel.MODID).resolve(folder);
        if (Files.isDirectory(dir)) {
            try (Stream<Path> files = Files.list(dir)) {
                files.filter(p -> p.toString().endsWith(".json")).sorted().forEach(p -> {
                    try (Reader reader = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                        out.add(JsonParser.parseReader(reader).getAsJsonObject());
                    } catch (Exception ex) {
                        McAdminPanel.LOGGER.warn("Failed to read {}: {}", p, ex.toString());
                    }
                });
            } catch (IOException ex) {
                McAdminPanel.LOGGER.warn("Failed to list {}: {}", dir, ex.toString());
            }
        }
        return out;
    }

    public static Path userDir(String folder) {
        return FMLPaths.CONFIGDIR.get().resolve(McAdminPanel.MODID).resolve(folder);
    }
}
