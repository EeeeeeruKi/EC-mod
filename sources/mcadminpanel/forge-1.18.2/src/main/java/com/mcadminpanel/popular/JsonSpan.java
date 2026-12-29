package com.mcadminpanel.popular;

import com.google.gson.JsonParser;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Finds where a value sits in JSON / JSON5 text, so it can be replaced without touching anything else. */
final class JsonSpan {
    private final String s;
    private final List<String> path;
    private int pos;
    @Nullable
    private int[] found;

    private JsonSpan(String s, List<String> path) {
        this.s = s;
        this.path = path;
    }

    /** {start, end} of the value at {@code path}, or null. The last of duplicate keys wins, as with Gson. */
    @Nullable
    static int[] find(String text, List<String> path) {
        JsonSpan span = new JsonSpan(text, path);
        try {
            span.skip();
            span.value(0);
        } catch (RuntimeException e) {
            return null;
        }
        return span.found;
    }

    /** Reads one value. {@code depth} is how much of the path led here, or -1 if off the path. */
    private void value(int depth) {
        char c = s.charAt(pos);
        if (c == '{') {
            pos++;
            skip();
            while (s.charAt(pos) != '}') {
                String key = key();
                skip();
                if (s.charAt(pos) != ':' && s.charAt(pos) != '=') throw new IllegalStateException();
                pos++;
                skip();
                boolean match = depth >= 0 && depth < path.size() && path.get(depth).equals(key);
                if (match) found = null;
                int start = pos;
                value(match ? depth + 1 : -1);
                if (match && depth == path.size() - 1) found = new int[] {start, pos};
                separator();
            }
            pos++;
        } else if (c == '[') {
            pos++;
            skip();
            while (s.charAt(pos) != ']') {
                value(-1);
                separator();
            }
            pos++;
        } else if (c == '"' || c == '\'') {
            string();
        } else {
            bare();
        }
    }

    private void separator() {
        skip();
        if (s.charAt(pos) == ',' || s.charAt(pos) == ';') {
            pos++;
            skip();
        }
    }

    private String key() {
        int start = pos;
        char c = s.charAt(pos);
        if (c == '"' || c == '\'') {
            string();
            return JsonParser.parseString(s.substring(start, pos)).getAsString();
        }
        bare();
        return s.substring(start, pos);
    }

    private void string() {
        char quote = s.charAt(pos++);
        while (s.charAt(pos) != quote) pos += s.charAt(pos) == '\\' ? 2 : 1;
        pos++;
    }

    private void bare() {
        int start = pos;
        while (pos < s.length() && !Character.isWhitespace(s.charAt(pos)) && ",;:=}]/#".indexOf(s.charAt(pos)) < 0) pos++;
        if (pos == start) throw new IllegalStateException();
    }

    /** Skips whitespace and comments. */
    private void skip() {
        while (pos < s.length()) {
            char c = s.charAt(pos);
            if (Character.isWhitespace(c) || c == '\uFEFF') {
                pos++;
            } else if (c == '#' || s.startsWith("//", pos)) {
                while (pos < s.length() && s.charAt(pos) != '\n') pos++;
            } else if (s.startsWith("/*", pos)) {
                int end = s.indexOf("*/", pos + 2);
                pos = end < 0 ? s.length() : end + 2;
            } else {
                return;
            }
        }
    }
}
