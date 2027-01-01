package com.eeeeeeruki.minecrafttweak.server;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 「gamemode=0, tp=1」の形の指定を読む。読めないところは使わない。 */
public final class CommandRules {
    private CommandRules() {
    }

    public static Map<String, Integer> parse(String spec) {
        if (spec == null || spec.trim().isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Integer> map = new LinkedHashMap<String, Integer>();
        for (String part : spec.split("[,、;]")) {
            String[] kv = part.split("[=＝]");
            if (kv.length != 2) {
                continue;
            }
            String name = kv[0].trim();
            if (name.startsWith("/")) {
                name = name.substring(1);
            }
            String level = kv[1].trim();
            if (!name.isEmpty() && level.length() == 1 && level.charAt(0) >= '0' && level.charAt(0) <= '4') {
                map.put(name, level.charAt(0) - '0');
            }
        }
        return map;
    }

    /** 権限を配るコマンドは、下げられない（上げるだけ）。 */
    public static boolean raiseOnly(String name) {
        return "op".equals(name) || "deop".equals(name);
    }
}
