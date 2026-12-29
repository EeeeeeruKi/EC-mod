package com.mcadminpanel.client.command;

import com.mcadminpanel.Txt;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mcadminpanel.McAdminPanel;
import com.mcadminpanel.client.JsonSources;
import com.mcadminpanel.client.L10n;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Descriptions and argument forms for commands, loaded from {@code commands/*.json}.
 *
 * <pre>{@code
 * {
 *   "categories": [ {"id": "player", "name": {"en_us": "Players", "ja_jp": "プレイヤー"}} ],
 *   "commands": [ {
 *     "name": "gamemode", "category": "player",
 *     "description": {"en_us": "...", "ja_jp": "..."},
 *     "forms": [ {
 *       "label": {"ja_jp": "変更"},
 *       "template": "gamemode {mode} {target}",
 *       "args": [
 *         {"name": "mode", "type": "choice", "options": ["survival", "creative"], "label": {"ja_jp": "モード"}},
 *         {"name": "target", "type": "player", "optional": true}
 *       ]
 *     } ]
 *   } ]
 * }
 * }</pre>
 * Argument types: player, text, greedy, int, number, bool, choice, pos, effect, item, block, entity, enchantment,
 * dimension, gamerule, sound, particle.
 */
public final class CommandCatalog {
    public static final String FOLDER = "commands";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-zA-Z0-9_]+)}");

    public record ArgDef(String name, String type, boolean optional, String defaultValue, Component label,
                         List<String> options, @Nullable Component hint) {
    }

    public record FormDef(Component label, String template, List<ArgDef> args) {
        /**
         * Fills the template. Empty optional arguments are dropped; an argument after a dropped one would shift
         * position, so everything after the first empty optional argument is dropped too.
         */
        public String build(Map<String, String> values) {
            StringBuilder out = new StringBuilder();
            Matcher m = PLACEHOLDER.matcher(template);
            int last = 0;
            while (m.find()) {
                String v = values.getOrDefault(m.group(1), "").trim();
                if (v.isEmpty()) {
                    out.append(template, last, m.start());
                    return collapse(out.toString());
                }
                out.append(template, last, m.start()).append(v);
                last = m.end();
            }
            out.append(template.substring(last));
            return collapse(out.toString());
        }

        private static String collapse(String s) {
            return s.replaceAll("\\s+", " ").trim();
        }

        public boolean isComplete(Map<String, String> values) {
            for (ArgDef a : args) {
                if (!a.optional() && values.getOrDefault(a.name(), "").isBlank()) return false;
            }
            return true;
        }
    }

    public record CommandDef(String name, String category, Component description, List<FormDef> forms) {
    }

    public record Category(String id, Component name) {
    }

    private static Map<String, CommandDef> commands;
    private static Map<String, Category> categories;

    private CommandCatalog() {
    }

    public static void reload() {
        Map<String, CommandDef> cmds = new LinkedHashMap<>();
        Map<String, Category> cats = new LinkedHashMap<>();
        for (JsonObject json : JsonSources.load(FOLDER)) {
            try {
                if (json.has("categories")) {
                    for (JsonElement el : json.getAsJsonArray("categories")) {
                        JsonObject c = el.getAsJsonObject();
                        String id = c.get("id").getAsString();
                        cats.put(id, new Category(id, L10n.orElse(c.get("name"), Txt.literal(id))));
                    }
                }
                if (json.has("commands")) {
                    for (JsonElement el : json.getAsJsonArray("commands")) {
                        CommandDef def = parseCommand(el.getAsJsonObject());
                        cmds.put(def.name(), def);
                    }
                }
            } catch (RuntimeException ex) {
                McAdminPanel.LOGGER.warn("Invalid command catalog: {}", ex.toString());
            }
        }
        commands = cmds;
        categories = cats;
    }

    private static CommandDef parseCommand(JsonObject o) {
        String name = o.get("name").getAsString();
        List<FormDef> forms = new ArrayList<>();
        if (o.has("forms")) {
            for (JsonElement f : o.getAsJsonArray("forms")) {
                JsonObject fo = f.getAsJsonObject();
                List<ArgDef> args = new ArrayList<>();
                if (fo.has("args")) {
                    for (JsonElement a : fo.getAsJsonArray("args")) {
                        args.add(parseArg(a.getAsJsonObject()));
                    }
                }
                String template = fo.get("template").getAsString();
                forms.add(new FormDef(L10n.orElse(fo.get("label"), Txt.literal(template)), template, args));
            }
        }
        return new CommandDef(name,
                o.has("category") ? o.get("category").getAsString() : "other",
                L10n.orElse(o.get("description"), Txt.empty()),
                forms);
    }

    private static ArgDef parseArg(JsonObject a) {
        String name = a.get("name").getAsString();
        List<String> options = new ArrayList<>();
        if (a.has("options")) {
            for (JsonElement e : a.getAsJsonArray("options")) options.add(e.getAsString());
        }
        return new ArgDef(
                name,
                a.has("type") ? a.get("type").getAsString() : "text",
                a.has("optional") && a.get("optional").getAsBoolean(),
                a.has("default") ? a.get("default").getAsString() : "",
                L10n.orElse(a.get("label"), Txt.literal(name)),
                options,
                L10n.of(a.get("hint")));
    }

    public static Map<String, CommandDef> commands() {
        if (commands == null) reload();
        return commands;
    }

    @Nullable
    public static CommandDef get(String name) {
        return commands().get(name);
    }

    public static Map<String, Category> categories() {
        if (categories == null) reload();
        return categories;
    }
}
