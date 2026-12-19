//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.chat;

import com.eeeeeeruki.minecrafttweak.feature.client.ChatExtrasFeature;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * チャットの見た目を変える（クライアントだけ。ログや、ほかの人の画面はそのまま）。
 * **太字** / *斜体* / 行の頭の「-# 」（灰色の補足）/ URL をクリックで開く / 文の途中のコマンドを緑（間違いは赤）。
 */
public final class ChatFormat {
    private ChatFormat() {
    }

    private static final Pattern BOLD = Pattern.compile("\\*\\*(?=[^\\s*])([^\\u0000]+?)(?<=[^\\s*])\\*\\*");
    private static final Pattern ITALIC = Pattern.compile("\\*(?=[^\\s*])([^*]+?)(?<=[^\\s*])\\*");
    // URL は英数字と記号（ASCII）だけ。すぐ後ろに日本語が続いても（「https://…を見て」）そこで切れる
    private static final Pattern URL = Pattern.compile("https?://[!-~&&[^<>\"'()]]+");
    /** リンクの色（青）。 */
    private static final net.minecraft.network.chat.TextColor LINK_COLOR = net.minecraft.network.chat.TextColor.fromRgb(0x5599FF);

    /**
     * 変えるところがなければ、そのまま返す。
     * body は「プレイヤーが書いた文」（名前などの飾りを除いた部分。分からなければ null で、全部を文として見る）。
     */
    private static final java.util.regex.Pattern DISGUISED = java.util.regex.Pattern.compile("^<[^<>\\s]{1,40}> ");

    /** 「<名前> 本文」の形なら本文の始まり、違えば -1。 */
    private static int disguisedBodyStart(String text) {
        java.util.regex.Matcher m = DISGUISED.matcher(text);
        return m.find() ? m.end() : -1;
    }

    public static Component transform(Component original, String body, boolean playerChat) {
        boolean md = ChatExtrasFeature.option(ChatExtrasFeature.INSTANCE.markdown);
        boolean links = ChatExtrasFeature.option(ChatExtrasFeature.INSTANCE.links);
        boolean cmdsOption = ChatExtrasFeature.option(ChatExtrasFeature.INSTANCE.commands);
        // No Chat Reports などで、プレイヤーのチャットがシステムメッセージ（「<名前> 本文」）として届くこともある
        int disguised = !playerChat && cmdsOption ? disguisedBodyStart(original.getString()) : -1;
        boolean cmds = cmdsOption && (playerChat || disguised >= 0);
        if (!md && !links && !cmds) {
            return original;
        }
        StringBuilder text = new StringBuilder();
        List<Style> styles = new ArrayList<>();
//#if MC>=260400
        original.visitUnbounded((style, part) -> {
//#else
        original.visit((style, part) -> {
//#endif
            text.append(part);
            for (int i = 0; i < part.length(); i++) {
                styles.add(style);
            }
            return Optional.empty();
        }, Style.EMPTY);
        String s = text.toString();
        if (!(s.contains("*") || s.contains("-#") || s.contains("http") || s.contains("/"))) {
            return original;
        }
        int n = s.length();
        int bodyStart = 0;
        if (body != null && !body.isEmpty()) {
            int at = s.lastIndexOf(body);
            if (at >= 0) {
                bodyStart = at;
            }
        }
        if (!playerChat && disguised >= 0) {
            bodyStart = disguised;
        }
        Style[] st = styles.toArray(new Style[0]);
        boolean[] removed = new boolean[n];
        boolean changed = false;

        if (md) {
            // 行の頭の「-# 」: その行を灰色に（Discord の小さい補足の代わり）
            int from = bodyStart;
            while (true) {
                int p = s.indexOf("-#", from);
                if (p < 0) {
                    break;
                }
                from = p + 2;
                boolean head = p == bodyStart || s.charAt(p - 1) == '\n'
                        || (p >= 2 && (s.startsWith(": ", p - 2) || s.startsWith("> ", p - 2)));
                if (!head || p + 2 >= n || s.charAt(p + 2) != ' ') {
                    continue;
                }
                int end = s.indexOf('\n', p);
                if (end < 0) {
                    end = n;
                }
                removed[p] = removed[p + 1] = removed[p + 2] = true;
                for (int k = p + 3; k < end; k++) {
                    st[k] = st[k].withColor(ChatFormatting.GRAY);
                }
                changed = true;
            }
            // **太字**
            char[] head = s.toCharArray();
            for (int k = 0; k < bodyStart; k++) {
                head[k] = '\u0000'; // 名前などの飾りの部分では探さない
            }
            String work = new String(head);
            Matcher m = BOLD.matcher(work);
            StringBuilder marked = new StringBuilder(work);
            while (m.find()) {
                if (inClick(st, m.start(), m.end())) {
                    continue;
                }
                removed[m.start()] = removed[m.start() + 1] = removed[m.end() - 1] = removed[m.end() - 2] = true;
                for (int k = m.start(1); k < m.end(1); k++) {
                    st[k] = st[k].withBold(true);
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
                    st[k] = st[k].withItalic(true);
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
                    URI uri = new URI(url);
                    if (uri.getHost() == null) {
                        continue;
                    }
                } catch (Exception e) {
                    continue;
                }
//#if MC>=12105
                ClickEvent click = new ClickEvent.OpenUrl(URI.create(url));
//#else
                ClickEvent click = new ClickEvent(ClickEvent.Action.OPEN_URL, url);
//#endif
                HoverEvent hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("chat.link.open"));
                for (int k = m.start(); k < m.start() + url.length(); k++) {
                    st[k] = st[k].withClickEvent(click).withHoverEvent(hover).withUnderlined(true).withColor(LINK_COLOR);
                }
                changed = true;
            }
        }

        if (cmds) {
            int from = bodyStart + 1;
            while (from < n) {
                int p = s.indexOf('/', from);
                if (p < 0) {
                    break;
                }
                from = p + 1;
                // 文の途中で、すぐ後ろが英字のもの。前は空白か、日本語などの文字（「見て/spawn」）。
                // 「and/or」のように前が英数字のものはコマンドにしない
                if (p <= bodyStart || p + 1 >= n || !Character.isLetter(s.charAt(p + 1)) || removed[p] || inClick(st, p, p + 1)) {
                    continue;
                }
                char before = s.charAt(p - 1);
                if (!Character.isWhitespace(before) && before < 0x80) {
                    continue;
                }
                int end = s.indexOf('\n', p);
                if (end < 0) {
                    end = n;
                }
                // コマンド名のすぐ後ろに日本語などが続くとき（「/spawnで戻れる」）は、名前のところまでにする
                int name = p + 1;
                while (name < end && name < n && isCommandNameChar(s.charAt(name))) {
                    name++;
                }
                if (name < end && s.charAt(name) >= 0x80 && !Character.isWhitespace(s.charAt(name))) {
                    end = name;
                }
                // 印として消した文字は飛ばして、コマンドの文字だけにする
                StringBuilder cmd = new StringBuilder();
                for (int k = p + 1; k < end; k++) {
                    if (!removed[k]) {
                        cmd.append(s.charAt(k));
                    }
                }
                String command = cmd.toString().strip();
                if (command.isEmpty()) {
                    continue;
                }
                Component error = check(command);
                ClickEvent click = new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, "/" + command);
                MutableComponent tip = Component.empty();
                if (error != null) {
                    tip.append(error).append("\n");
                }
                tip.append(Component.translatable("minecrafttweak.chat_extras.command_copy").withStyle(ChatFormatting.GRAY));
                HoverEvent hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT, tip);
                ChatFormatting color = error == null ? ChatFormatting.GREEN : ChatFormatting.RED;
                for (int k = p; k < end; k++) {
                    st[k] = st[k].withColor(color).withClickEvent(click).withHoverEvent(hover);
                }
                changed = true;
                from = end;
            }
        }

        if (!changed) {
            return original;
        }
        MutableComponent out = Component.empty();
        StringBuilder run = new StringBuilder();
        Style runStyle = null;
        for (int k = 0; k < n; k++) {
            if (removed[k]) {
                continue;
            }
            if (runStyle != null && !runStyle.equals(st[k])) {
                out.append(Component.literal(run.toString()).setStyle(runStyle));
                run.setLength(0);
            }
            runStyle = st[k];
            run.append(s.charAt(k));
        }
        if (runStyle != null && run.length() > 0) {
            out.append(Component.literal(run.toString()).setStyle(runStyle));
        }
        return out;
    }

    private static boolean isCommandNameChar(char c) {
        return c < 0x80 && (Character.isLetterOrDigit(c) || c == '_' || c == ':' || c == '.' || c == '-');
    }

    private static boolean inClick(Style[] st, int from, int to) {
        for (int k = Math.max(0, from); k < Math.min(st.length, to); k++) {
            if (st[k].getClickEvent() != null) {
                return true;
            }
        }
        return false;
    }

    /** コマンドを、自分の画面にあるコマンドの一覧で確かめる。正しければ null、間違いならバニラのエラーの文。 */
    private static Component check(String command) {
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        if (c == null) {
            return null;
        }
        try {
//#if MC>=260400
            var parse = c.commandSuggestions().parse(command, c.getSuggestionsProvider()).parseResults();
//#else
            var parse = c.getCommands().parse(command, c.getSuggestionsProvider());
//#endif
            CommandSyntaxException e = Commands.getParseException(parse);
            if (e != null) {
                MutableComponent msg = ComponentUtils.fromMessage(e.getRawMessage()).copy().withStyle(ChatFormatting.RED);
                if (e.getInput() != null && e.getCursor() >= 0) {
                    int at = Math.min(e.getInput().length(), e.getCursor());
                    msg.append(Component.literal("\n" + e.getInput().substring(Math.max(0, at - 10), at)).withStyle(ChatFormatting.GRAY))
                            .append(Component.literal(e.getInput().substring(at)).withStyle(ChatFormatting.RED, ChatFormatting.UNDERLINE))
                            .append(Component.translatable("command.context.here").withStyle(ChatFormatting.RED, ChatFormatting.ITALIC));
                }
                return msg;
            }
            if (parse.getContext().getCommand() == null) {
                return Component.translatable("command.unknown.command").withStyle(ChatFormatting.RED);
            }
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
