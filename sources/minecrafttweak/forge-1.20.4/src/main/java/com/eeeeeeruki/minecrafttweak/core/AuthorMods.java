package com.eeeeeeruki.minecrafttweak.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 意見箱で選べる「作者のMOD」（いま入っているものだけ）。 */
public final class AuthorMods {
    private AuthorMods() {
    }

    public static final class Mod {
        public final String id, name, version;

        Mod(String id, String name, String version) {
            this.id = id;
            this.name = name;
            this.version = version;
        }
    }

    /** jar の作者の欄に名前がない版もあるので、id でも見分ける */
    private static final Set<String> IDS = new HashSet<>(Arrays.asList(
            "minecrafttweak", "claudeupdater", "mcadminpanel", "recipecraft", "emcgui", "callai", "geminitell", "famished",
            "tonsofadv", "compacttoasts", "hyperponder", "layeredarmor", "ponderererer", "moremekaponder", "picpop",
            "hijikiaddon", "skyriders", "moreae2block", "mentionmod", "modrinthdl"));

    private static boolean mine(String id, String authors) {
        if (IDS.contains(id)) {
            return true;
        }
        String a = authors.toLowerCase(Locale.ROOT);
        return a.contains("eeeeeeruki") || a.contains("ゑるき");
    }

    /** このMODが先頭。残りは名前の順。 */
    public static List<Mod> installed() {
        List<Mod> list = new ArrayList<>();
        try {
            collect(list);
        } catch (Throwable t) {
            // 一覧が読めなくても、このMODの報告はできるように
        }
        list.sort((a, b) -> a.id.equals("minecrafttweak") ? (b.id.equals("minecrafttweak") ? 0 : -1)
                : b.id.equals("minecrafttweak") ? 1 : a.name.compareToIgnoreCase(b.name));
        if (list.isEmpty() || !list.get(0).id.equals("minecrafttweak")) {
            list.add(0, new Mod("minecrafttweak", "minEcraft twEEk", "26.12.26"));
        }
        return list;
    }

    private static void add(List<Mod> list, String id, String name, String version, String authors) {
        if (mine(id, authors)) {
            list.add(new Mod(id, id.equals("minecrafttweak") ? "minEcraft twEEk" : name.replaceAll("§.", "").trim(), version));
        }
    }

    private static void collect(List<Mod> list) {
        for (net.minecraftforge.forgespi.language.IModInfo i : net.minecraftforge.fml.ModList.get().getMods()) {
            String authors = "";
            if (i instanceof net.minecraftforge.fml.loading.moddiscovery.ModInfo) {
                authors = authors(((net.minecraftforge.fml.loading.moddiscovery.ModInfo) i).getConfigElement("authors").orElse(""));
            }
            add(list, i.getModId(), i.getDisplayName(), i.getVersion().toString(), authors);
        }
    }

    private static String authors(Object value) {
        return String.valueOf(value);
    }
}
