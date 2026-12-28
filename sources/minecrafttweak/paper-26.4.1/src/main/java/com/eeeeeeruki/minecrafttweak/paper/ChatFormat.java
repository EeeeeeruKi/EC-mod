package com.eeeeeeruki.minecrafttweak.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextDecoration;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * チャットの文を書きかえる（サーバー側）。mod 版の ChatFormat のうち、サーバーでできる部分。
 * **太字** / *斜体* / 行の頭の「-# 」（灰色の補足）/ URL をクリックで開ける形に。
 * twEEk を入れていない人の画面にも出る。コマンドの色付けは、プレイヤーの画面でしかできないので mod 版だけ。
 */
final class ChatFormat {
    private ChatFormat() {
    }

    private static final Pattern BOLD = Pattern.compile("\\*\\*(?=[^\\s*])([^\\u0000]+?)(?<=[^\\s*])\\*\\*");
    private static final Pattern ITALIC = Pattern.compile("\\*(?=[^\\s*])([^*]+?)(?<=[^\\s*])\\*");
    // URL は ASCII の文字だけ。すぐ後ろに日本語が続いてもそこで切れる（mod 版と同じ）
    private static final Pattern URL = Pattern.compile("https?://[!-~&&[^<>\"'()]]+");

    private record Seg(String text, Style style) {
    }

    /** 文字だけの部品を、親の見た目を引きついで平らにする。文字以外の部品があれば false。 */
    private static boolean flatten(Component c, Style parent, List<Seg> out) {
        if (!(c instanceof TextComponent t)) {
            return false;
        }
        Style style = parent.merge(c.style());
        if (!t.content().isEmpty()) {
            out.add(new Seg(t.content(), style));
        }
        for (Component child : c.children()) {
            if (!flatten(child, style, out)) {
                return false;
            }
        }
        return true;
    }

    /** 変えるところがなければ、そのまま返す。 */
    static Component transform(Component original, boolean markdown, boolean links) {
        if (!markdown && !links) {
            return original;
        }
        List<Seg> segs = new ArrayList<>();
        if (!flatten(original, Style.empty(), segs)) {
            return original;
        }
        StringBuilder text = new StringBuilder();
        List<Style> styles = new ArrayList<>();
        for (Seg seg : segs) {
            text.append(seg.text());
            for (int i = 0; i < seg.text().length(); i++) {
                styles.add(seg.style());
            }
        }
        String s = text.toString();
        if (!(s.contains("*") || s.contains("-#") || s.contains("http"))) {
            return original;
        }
        int n = s.length();
        Style[] st = styles.toArray(new Style[0]);
        boolean[] removed = new boolean[n];
        boolean changed = false;

        if (markdown) {
            // 行の頭の「-# 」: その行を灰色に
            int from = 0;
            while (true) {
                int p = s.indexOf("-#", from);
                if (p < 0) {
                    break;
                }
                from = p + 2;
                boolean head = p == 0 || s.charAt(p - 1) == '\n';
                if (!head || p + 2 >= n || s.charAt(p + 2) != ' ') {
                    continue;
                }
                int end = s.indexOf('\n', p);
                if (end < 0) {
                    end = n;
                }
                removed[p] = removed[p + 1] = removed[p + 2] = true;
                for (int k = p + 3; k < end; k++) {
                    st[k] = st[k].color(NamedTextColor.GRAY);
                }
                changed = true;
            }
            // **太字**
            Matcher m = BOLD.matcher(s);
            StringBuilder marked = new StringBuilder(s);
            while (m.find()) {
                if (inClick(st, m.start(), m.end())) {
                    continue;
                }
                removed[m.start()] = removed[m.start() + 1] = removed[m.end() - 1] = removed[m.end() - 2] = true;
                for (int k = m.start(1); k < m.end(1); k++) {
                    st[k] = st[k].decoration(TextDecoration.BOLD, true);
                }
                for (int k : new int[]{m.start(), m.start() + 1, m.end() - 2, m.end() - 1}) {
                    marked.setCharAt(k, '\u0000');
                }
                changed = true;
            }
            // *斜体*（太字の印はもう使ったので、\u0000 にしてから探す）
            m = ITALIC.matcher(marked);
            while (m.find()) {
                if (inClick(st, m.start(), m.end())) {
                    continue;
                }
                removed[m.start()] = removed[m.end() - 1] = true;
                for (int k = m.start(1); k < m.end(1); k++) {
                    st[k] = st[k].decoration(TextDecoration.ITALIC, true);
                }
                changed = true;
            }
        }

        if (links) {
            Matcher m = URL.matcher(s);
            while (m.find()) {
                String url = m.group();
                // 文の終わりの句読点はリンクに入れない
                while (!url.isEmpty() && ".,!?。、！？)".indexOf(url.charAt(url.length() - 1)) >= 0) {
                    url = url.substring(0, url.length() - 1);
                }
                if (url.length() < 10 || inClick(st, m.start(), m.start() + url.length())) {
                    continue;
                }
                try {
                    if (new URI(url).getHost() == null) {
                        continue;
                    }
                } catch (Exception e) {
                    continue;
                }
                ClickEvent click = ClickEvent.openUrl(url);
                HoverEvent<Component> hover = HoverEvent.showText(Component.translatable("chat.link.open"));
                for (int k = m.start(); k < m.start() + url.length(); k++) {
                    st[k] = st[k].clickEvent(click).hoverEvent(hover).decoration(TextDecoration.UNDERLINED, true)
                            .color(net.kyori.adventure.text.format.TextColor.color(0x5599FF));
                }
                changed = true;
            }
        }

        if (!changed) {
            return original;
        }
        TextComponent.Builder out = Component.text();
        StringBuilder run = new StringBuilder();
        Style runStyle = null;
        for (int k = 0; k < n; k++) {
            if (removed[k]) {
                continue;
            }
            if (runStyle != null && !runStyle.equals(st[k])) {
                out.append(Component.text(run.toString(), runStyle));
                run.setLength(0);
            }
            runStyle = st[k];
            run.append(s.charAt(k));
        }
        if (runStyle != null && run.length() > 0) {
            out.append(Component.text(run.toString(), runStyle));
        }
        return out.build();
    }

    private static boolean inClick(Style[] st, int from, int to) {
        for (int k = Math.max(0, from); k < Math.min(st.length, to); k++) {
            if (st[k].clickEvent() != null) {
                return true;
            }
        }
        return false;
    }
}
