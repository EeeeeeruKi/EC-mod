package com.mcadminpanel.popular;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcadminpanel.popular.ModDefinitions.Format;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Round-trips each supported file format through the parser and writer. */
class ModFileIOTest {
    @TempDir
    Path dir;

    private Path file(String name, String content) throws Exception {
        Path p = dir.resolve(name);
        Files.writeString(p, content, StandardCharsets.UTF_8);
        return p;
    }

    private static Map<String, Object> values(Format f, Path p) throws Exception {
        Map<String, Object> out = new HashMap<>();
        for (ModFileIO.Raw r : ModFileIO.parse(f, p)) out.put(String.join(".", r.path()), r.value());
        return out;
    }

    @Test
    void json() throws Exception {
        Path p = file("sodium-options.json", """
                {
                  "quality": {"weather_quality": "DEFAULT", "enable_vignette": true},
                  "performance": {"chunk_builder_threads": 0, "scale": 1.15},
                  "list": ["a", "b"]
                }
                """);
        Map<String, Object> v = values(Format.JSON, p);
        assertEquals(0L, v.get("performance.chunk_builder_threads"));
        assertEquals(1.15, v.get("performance.scale"));
        assertEquals(true, v.get("quality.enable_vignette"));
        assertEquals("DEFAULT", v.get("quality.weather_quality"));
        assertEquals(List.of("a", "b"), v.get("list"));

        ModFileIO.write(Format.JSON, p, List.of("performance", "chunk_builder_threads"), 4L);
        ModFileIO.write(Format.JSON, p, List.of("quality", "enable_vignette"), false);
        ModFileIO.write(Format.JSON, p, List.of("list"), List.of("c"));
        v = values(Format.JSON, p);
        assertEquals(4L, v.get("performance.chunk_builder_threads"));
        assertEquals(false, v.get("quality.enable_vignette"));
        assertEquals(1.15, v.get("performance.scale"));
        assertEquals(List.of("c"), v.get("list"));
        assertTrue(Files.readString(p).contains("\"chunk_builder_threads\": 4"));
    }

    @Test
    void properties() throws Exception {
        Path p = file("lithium.properties", "# Lithium config\nmixin.ai=false\n");
        assertEquals(false, values(Format.PROPERTIES, p).get("mixin.ai"));
        ModFileIO.write(Format.PROPERTIES, p, List.of("mixin.ai"), true);
        ModFileIO.write(Format.PROPERTIES, p, List.of("mixin.gen"), false);
        String text = Files.readString(p);
        assertTrue(text.startsWith("# Lithium config\n"));
        assertTrue(text.contains("mixin.ai=true\n"));
        assertTrue(text.contains("mixin.gen=false\n"));

        Path missing = dir.resolve("sub/new.properties");
        ModFileIO.write(Format.PROPERTIES, missing, List.of("enableShaders"), false);
        assertEquals(false, values(Format.PROPERTIES, missing).get("enableShaders"));
    }

    @Test
    void ini() throws Exception {
        Path p = file("jei-client.ini", """
                [appearance]
                \t# Centers the search bar
                \tcenterSearch = false
                \tmaxColumns = 9

                [cheating]
                \tgiveMode = MOUSE_PICKUP
                """);
        Map<String, Object> v = values(Format.INI, p);
        assertEquals(false, v.get("appearance.centerSearch"));
        assertEquals(9L, v.get("appearance.maxColumns"));
        assertEquals("MOUSE_PICKUP", v.get("cheating.giveMode"));

        ModFileIO.write(Format.INI, p, List.of("appearance", "centerSearch"), true);
        ModFileIO.write(Format.INI, p, List.of("cheating", "showHiddenIngredients"), true);
        ModFileIO.write(Format.INI, p, List.of("advanced", "catchRenderErrorsEnabled"), false);
        String text = Files.readString(p);
        assertTrue(text.contains("\tcenterSearch = true\n"));
        assertTrue(text.contains("# Centers the search bar"));
        v = values(Format.INI, p);
        assertEquals(true, v.get("cheating.showHiddenIngredients"));
        assertEquals(false, v.get("advanced.catchRenderErrorsEnabled"));
        assertEquals("MOUSE_PICKUP", v.get("cheating.giveMode"));
    }

    @Test
    void colon() throws Exception {
        Path p = file("xaerominimap.txt", "minimap:true\nzoom:2.5\nwaypoint:home:10:64:20\nignoreMe\n");
        Map<String, Object> v = values(Format.COLON, p);
        assertEquals(true, v.get("minimap"));
        assertEquals(2.5, v.get("zoom"));
        assertFalse(v.containsKey("waypoint"));
        ModFileIO.write(Format.COLON, p, List.of("minimap"), false);
        String text = Files.readString(p);
        assertTrue(text.startsWith("minimap:false\n"));
        assertTrue(text.contains("waypoint:home:10:64:20"));
    }

    @Test
    void toml() throws Exception {
        Path p = file("ferritecore-mixin.toml", """
                #Replace the blockstate neighbor table
                replaceNeighborLookup = true
                #Use a slightly more compact representation
                compactFastMap = false
                [client]
                \tmaxHudOverlayFlashAlpha = 0.65
                \tcount = 3
                """);
        Map<String, Object> v = values(Format.TOML, p);
        assertEquals(true, v.get("replaceNeighborLookup"));
        assertEquals(0.65, v.get("client.maxHudOverlayFlashAlpha"));
        assertEquals(3L, v.get("client.count"));

        ModFileIO.write(Format.TOML, p, List.of("replaceNeighborLookup"), false);
        ModFileIO.write(Format.TOML, p, List.of("client", "count"), 5L);
        v = values(Format.TOML, p);
        assertEquals(false, v.get("replaceNeighborLookup"));
        assertEquals(5L, v.get("client.count"));
        assertEquals(false, v.get("compactFastMap"));
        assertTrue(Files.readString(p).contains("Replace the blockstate neighbor table"));
    }

    @Test
    void propertiesEscapes() throws Exception {
        Path p = file("iris.properties", "#Iris config\nshaderPack=My\\ Pack\\u00E9.zip\nenableShaders=true\n");
        assertEquals("My Pack\u00e9.zip", values(Format.PROPERTIES, p).get("shaderPack"));
        ModFileIO.write(Format.PROPERTIES, p, List.of("shaderPack"), "C:\\packs\\\u65e5\u672c.zip");
        String text = Files.readString(p);
        assertTrue(text.contains("shaderPack=C:\\\\packs\\\\\\u65E5\\u672C.zip"), text);
        assertEquals("C:\\packs\\\u65e5\u672c.zip", values(Format.PROPERTIES, p).get("shaderPack"));
        // .cfg files are not Java properties: written as-is
        Path cfg = file("MouseTweaks.cfg", "RMBTweak=1\n");
        ModFileIO.write(Format.PROPERTIES, cfg, List.of("RMBTweak"), 0L);
        assertEquals("RMBTweak=0\n", Files.readString(cfg));
    }

    @Test
    void tomlKeepsInlineComments() throws Exception {
        Path p = file("lambdynlights.toml", "mode = \"fancy\" # fast, fancy\nentities = true # also mobs\n");
        ModFileIO.write(Format.TOML, p, List.of("entities"), false);
        ModFileIO.write(Format.TOML, p, List.of("mode"), "fast");
        String text = Files.readString(p);
        assertTrue(text.contains("entities = false # also mobs"), text);
        assertTrue(text.contains("mode = \"fast\" # fast, fancy"), text);
    }

    @Test
    void detectedNamesMatchOnlyTheMod() {
        java.util.Set<String> create = java.util.Set.of("create");
        assertTrue(ModFileIO.nameMatches("create-client.toml", false, create));
        assertTrue(ModFileIO.nameMatches("create.json", false, create));
        assertTrue(ModFileIO.nameMatches("Create", true, create));
        assertFalse(ModFileIO.nameMatches("create_sa.toml", false, create));
        assertFalse(ModFileIO.nameMatches("createaddition", true, create));
        assertTrue(ModFileIO.nameMatches("NoChatReports", true, java.util.Set.of("nochatreports")));
        assertTrue(ModFileIO.nameMatches("dynamic_fps.json", false, java.util.Set.of("dynamic_fps")));
    }

    @Test
    void json5KeepsCommentsAndMakesBackup() throws Exception {
        String before = """
                // header
                {
                  /* block */
                  unquoted: 1, // trailing
                  'single': {"name": "a // not a comment", "list": [
                    "x"
                  ]},
                }""".replace("},\n}", "}\n}");
        Path p = file("test.json5", before);
        ModFileIO.write(Format.JSON, p, List.of("unquoted"), 7L);
        assertEquals(before.replace("unquoted: 1,", "unquoted: 7,"), Files.readString(p));
        assertEquals(before, Files.readString(dir.resolve("test.json5.mcadminpanel.bak")));
        ModFileIO.write(Format.JSON, p, List.of("single", "list"), List.of("y", "z"));
        String after = Files.readString(p);
        assertTrue(after.startsWith("// header\n"));
        assertTrue(after.contains("/* block */"));
        assertEquals(List.of("y", "z"), values(Format.JSON, p).get("single.list"));
    }

    @Test
    void lineBreaksAreRefused() throws Exception {
        for (Format f : Format.values()) {
            Path p = file("x_" + f, "a=1\n");
            org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                    () -> ModFileIO.write(f, p, List.of("a"), "1\nevil=true"));
            org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                    () -> ModFileIO.write(f, p, List.of("a"), List.of("ok", "b\rc")));
            assertEquals("a=1\n", Files.readString(p));
        }
    }
}
