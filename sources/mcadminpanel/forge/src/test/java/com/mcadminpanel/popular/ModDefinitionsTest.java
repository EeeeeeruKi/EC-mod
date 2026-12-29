package com.mcadminpanel.popular;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The bundled definitions parse and describe the top 100 mods. */
class ModDefinitionsTest {
    private static Map<String, ModDefinitions.ModDef> load() throws Exception {
        Map<String, ModDefinitions.ModDef> byId = new LinkedHashMap<>();
        try (var in = ModDefinitions.class.getResourceAsStream(ModDefinitions.RESOURCE)) {
            assertNotNull(in);
            ModDefinitions.parseInto(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject(),
                    byId, "test");
        }
        return byId;
    }

    @Test
    void bundledDefinitionsParse() throws Exception {
        Map<String, ModDefinitions.ModDef> byId = load();
        assertEquals(100, byId.size());
        boolean[] ranks = new boolean[101];
        for (ModDefinitions.ModDef d : byId.values()) ranks[d.rank()] = true;
        for (int i = 1; i <= 100; i++) assertTrue(ranks[i], "rank " + i);

        ModDefinitions.ModDef jade = byId.get("jade");
        assertEquals(ModDefinitions.Format.JSON, jade.files().get(0).format());
        assertNotNull(jade.entry(List.of("general", "displayTooltip")));
        assertTrue(byId.get("voicechat").files().get(0).onServer());
        assertFalse(byId.get("voicechat").files().get(1).onServer());
        // JEI entries are matched by key name in any section
        assertNotNull(byId.get("jei").entry(List.of("appearance", "centerSearch")));
        assertTrue(byId.get("cloth_config").library());
        assertEquals(ModDefinitions.Side.SERVER, byId.get("veinminer").side());
        assertTrue(byId.get("dynamic_fps").files().isEmpty());
        assertTrue(byId.get("e4mc_minecraft").ids().contains("e4mc"));
    }
}
