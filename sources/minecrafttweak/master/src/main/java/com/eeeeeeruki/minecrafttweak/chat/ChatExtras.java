//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.chat;

import com.eeeeeeruki.minecrafttweak.core.HostSettings;
import com.eeeeeeruki.minecrafttweak.feature.client.ChatExtrasFeature;
import com.eeeeeeruki.minecrafttweak.mixin.chatx.ChatxComponentAccess;
import com.eeeeeeruki.minecrafttweak.mixin.chatx.ChatxScreenAccess;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
//#if MC>=260100
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
//#endif
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import com.mojang.blaze3d.platform.InputConstants;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * チャットの追加機能（クライアント）。
 * - どのメッセージを誰が送ったかを覚える（削除のため。サーバーと同じ「送った人・salt・時刻」で見分ける）。
 * - チャットの文字をドラッグで選ぶ・コピーする。
 * - 右クリックのメニュー（コピー・ペースト・返信・削除・その人のメッセージをすべて削除）。
 * - サーバーから「消して」が届いたら、そのメッセージを「[〇〇のメッセージは削除されました]」にする（ログはそのまま）。
 */
public final class ChatExtras {
    private ChatExtras() {
    }

    /** サーバーとのやりとりの印（チャットの画像の送り道を借りる） */
    public static final String DATA_ID = ChatKeys.DATA_ID;

    /** 1つのメッセージについて覚えておくこと */
    public static final class Info {
        UUID sender;
        String name;
        String key;
        /** 見た目を変える前の文字（システムメッセージを消すときに使う） */
        String plain;
        /** プレイヤーが書いた文（名前などの飾りを除いた部分） */
        String body;
        /** システムメッセージ（「<名前> 本文」）として届いたプレイヤーのチャット（No Chat Reports など） */
        boolean disguised;
        boolean deleted;
    }

    private static final Map<GuiMessage, Info> INFO = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<GuiMessage.Line, GuiMessage> OWNER = Collections.synchronizedMap(new WeakHashMap<>());
    private static Info pendingPlayer;
    private static Info adding;
    private static GuiMessage.Line firstBefore;

    /** マウスやキーは mixin/chatx/ChatxScreenMixin から（どのローダーでも同じ場所で受け取るため）。 */
    public static void init() {
    }

    // ---------------------------------------------------------------- 誰のメッセージか

    /** プレイヤーのチャットを画面に出す前（ChatListener から）。 */
    public static void beginPlayer(PlayerChatMessage message, String name) {
        Info info = new Info();
        info.sender = ChatKeys.sender(message);
        info.name = name;
        info.key = ChatKeys.key(message);
        info.body = ChatKeys.body(message);
        pendingPlayer = info;
    }

    public static void endPlayer() {
        pendingPlayer = null;
    }

    public static String key(UUID sender, long salt, long time) {
        return ChatKeys.key(sender, salt, time);
    }

    /** ChatComponent.addMessage の頭。見た目を変えたものを返す。 */
    public static Component onAdd(Component content) {
        Info info = pendingPlayer != null ? pendingPlayer : new Info();
        pendingPlayer = null;
        info.plain = content.getString();
        if (info.key == null && info.sender == null) {
            fillDisguised(info);
        }
        adding = info;
        if (!ChatExtrasFeature.on()) {
            return content;
        }
        try {
            return ChatFormat.transform(content, info.body, info.key != null);
        } catch (RuntimeException e) {
            return content;
        }
    }

    private static final java.util.regex.Pattern DISGUISED = java.util.regex.Pattern.compile("^<([^<>\\s]{1,40})> ");

    /** 「<名前> 本文」の形で、その名前の人がいま入っていれば、その人のチャットとして覚える。 */
    private static void fillDisguised(Info info) {
        if (info.plain == null) {
            return;
        }
        java.util.regex.Matcher m = DISGUISED.matcher(info.plain);
        if (!m.find()) {
            return;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getConnection() == null) {
                return;
            }
            net.minecraft.client.multiplayer.PlayerInfo p = mc.getConnection().getPlayerInfo(m.group(1));
            if (p == null) {
                return;
            }
//#if MC>=12109
            info.sender = p.getProfile().id();
//#else
            info.sender = p.getProfile().getId();
//#endif
            info.name = m.group(1);
            info.body = info.plain.substring(m.end());
            info.disguised = true;
        } catch (RuntimeException ignored) {
        }
    }

    /** ChatComponent.addMessage の終わり（いちばん新しいメッセージに、覚えたことを付ける）。 */
    public static void afterAdd(List<GuiMessage> all) {
        if (adding != null && !all.isEmpty()) {
            INFO.put(all.get(0), adding);
        }
        adding = null;
    }

    public static void beforeDisplay(List<GuiMessage.Line> trimmed) {
        firstBefore = trimmed.isEmpty() ? null : trimmed.get(0);
    }

    /** 行を足し終わった: 新しく足された行（前のいちばん上の行より手前）は、このメッセージの行。 */
    public static void afterDisplay(GuiMessage message, List<GuiMessage.Line> trimmed) {
        for (GuiMessage.Line line : trimmed) {
            if (line == firstBefore) {
                break;
            }
            OWNER.put(line, message);
        }
        firstBefore = null;
    }

    private static ChatComponent chat() {
        return Minecraft.getInstance().gui.getChat();
    }

    private static ChatxComponentAccess access() {
        return (ChatxComponentAccess) chat();
    }

    /** チャットの大きさ（設定の「チャットの大きさ」）。版で ChatComponent の呼び方が違うので、設定から直接読む。 */
    private static double scale() {
        return Minecraft.getInstance().options.chatScale().get();
    }

    /** チャットの幅（画面の点）。 */
    private static int widthPx() {
        return ChatComponent.getWidth(Minecraft.getInstance().options.chatWidth().get());
    }

    /** OP レベル（1 以上・4）を持っているか。26.x は権限の書き方が変わった。 */
    private static boolean hasLevel(int level) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return false;
        }
//#if MC>=260400
        return mc.player.permissions().hasPermission(level >= 4
                ? net.minecraft.server.permissions.Permissions.COMMANDS_OWNER
                : net.minecraft.server.permissions.Permissions.COMMANDS_MODERATOR);
//#else
        return mc.player.hasPermissions(level);
//#endif
    }

    /** マウスの下にあるチャットの文字の見た目（クリックできるもの）。なければ null。 */
    private static Style clickedStyle(double x, double y) {
//#if MC>=260200
        Minecraft mc = Minecraft.getInstance();
        ActiveTextCollector.ClickableStyleFinder finder = new ActiveTextCollector.ClickableStyleFinder(mc.font, (int) x, (int) y);
        chat().captureClickableText(finder, mc.getWindow().getGuiScaledHeight(), mc.gui.hud.getGuiTicks(), ChatComponent.DisplayMode.FOREGROUND);
        return finder.result();
//#else
        return chat().getClickedComponentStyleAt(x, y);
//#endif
    }

    private static int indexOfLine(GuiMessage.Line line) {
        List<GuiMessage.Line> trimmed = access().minecrafttweak$trimmed();
        for (int i = 0; i < trimmed.size(); i++) {
            if (trimmed.get(i) == line) {
                return i;
            }
        }
        return -1;
    }

    /** その行のメッセージ（画像の行など、分からない行は、上の行のメッセージ）。 */
    private static GuiMessage messageAt(int lineIndex) {
        List<GuiMessage.Line> trimmed = access().minecrafttweak$trimmed();
        for (int i = lineIndex; i >= 0 && i < trimmed.size(); i++) {
            GuiMessage m = OWNER.get(trimmed.get(i));
            if (m != null) {
                return m;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- 画面の位置

    private static int lineHeight() {
        return (int) (9.0 * (Minecraft.getInstance().options.chatLineSpacing().get() + 1.0));
    }

    private static double chatX(double mouseX) {
        return mouseX / scale() - 4.0;
    }

    /** マウスの下の行（clamp なら、上や下にはみ出しても端の行にする）。なければ -1。 */
    private static int lineAt(double mouseX, double mouseY, boolean clamp) {
        ChatComponent chat = chat();
        List<GuiMessage.Line> trimmed = access().minecrafttweak$trimmed();
        int visible = Math.min(chat.getLinesPerPage(), trimmed.size());
        if (visible <= 0) {
            return -1;
        }
        double x = chatX(mouseX);
        double y = (Minecraft.getInstance().getWindow().getGuiScaledHeight() - mouseY - 40.0) / (scale() * lineHeight());
        if (!clamp && (x < -4.0 || x > Mth.floor(widthPx() / scale()) || y < 0 || y >= visible)) {
            return -1;
        }
        int r = Math.max(0, Math.min(visible - 1, Mth.floor(y)));
        return r + access().minecrafttweak$scroll();
    }

    /** 行の文字（コードポイント）と、1文字ずつの幅。 */
    private record Glyphs(String text, float[] widths) {
    }

    private static Glyphs glyphs(FormattedCharSequence seq) {
        Font font = Minecraft.getInstance().font;
        StringBuilder sb = new StringBuilder();
        List<Float> widths = new ArrayList<>();
        seq.accept((index, style, codepoint) -> {
            sb.appendCodePoint(codepoint);
            float w = font.getSplitter().stringWidth(FormattedCharSequence.codepoint(codepoint, style));
            widths.add(w);
            if (Character.charCount(codepoint) == 2) {
                widths.add(0f); // 2つで1文字のときは、あとの方の幅を 0 に
            }
            return true;
        });
        float[] w = new float[widths.size()];
        for (int i = 0; i < w.length; i++) {
            w[i] = widths.get(i);
        }
        return new Glyphs(sb.toString(), w);
    }

    private static int charAt(GuiMessage.Line line, double x) {
        Glyphs g = glyphs(line.content());
        float sum = 0;
        for (int i = 0; i < g.widths.length; i++) {
            if (sum + g.widths[i] / 2f > x) {
                return i;
            }
            sum += g.widths[i];
        }
        return g.widths.length;
    }

    private static float widthTo(Glyphs g, int chars) {
        float sum = 0;
        for (int i = 0; i < Math.min(chars, g.widths.length); i++) {
            sum += g.widths[i];
        }
        return sum;
    }

    // ---------------------------------------------------------------- 選ぶ・コピー

    private static GuiMessage.Line selA, selB;
    private static int charA, charB;
    private static boolean dragging;

    private static void clearSelection() {
        selA = selB = null;
        dragging = false;
    }

    private static boolean hasSelection() {
        return selA != null && selB != null && !(selA == selB && charA == charB) && indexOfLine(selA) >= 0 && indexOfLine(selB) >= 0;
    }

    /** 選んだ文字。古い行（上）から新しい行（下）へ。メッセージの切れ目は改行にする。 */
    private static String selectedText() {
        if (!hasSelection()) {
            return "";
        }
        List<GuiMessage.Line> trimmed = access().minecrafttweak$trimmed();
        int ia = indexOfLine(selA), ib = indexOfLine(selB);
        int hi = Math.max(ia, ib), lo = Math.min(ia, ib);
        int cHi = ia == hi ? charA : charB, cLo = ia == hi ? charB : charA;
        if (ia == ib) {
            cHi = Math.min(charA, charB);
            cLo = Math.max(charA, charB);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = hi; i >= lo; i--) {
            String text = glyphs(trimmed.get(i).content()).text;
            int from = i == hi ? Math.min(cHi, text.length()) : 0;
            int to = i == lo ? Math.min(cLo, text.length()) : text.length();
            if (from < to) {
                sb.append(text, from, to);
            }
            if (i > lo && trimmed.get(i).endOfEntry()) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static boolean copySelection() {
        String text = selectedText();
        if (text.isEmpty()) {
            return false;
        }
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        return true;
    }

    private static EditBox input(Screen screen) {
        return screen instanceof ChatScreen ? ((ChatxScreenAccess) screen).minecrafttweak$input() : null;
    }

    // ---------------------------------------------------------------- メニュー

    private record Item(Component label, boolean enabled, Runnable action) {
    }

    private static final class Menu {
        int x, y, width;
        final List<Item> items = new ArrayList<>();
    }

    private static Menu menu;
    private static final int ITEM_HEIGHT = 12;

    private static void openMenu(ChatScreen screen, double mouseX, double mouseY) {
        Minecraft mc = Minecraft.getInstance();
        Menu m = new Menu();
        EditBox box = input(screen);
        boolean inputSelected = box != null && !box.getHighlighted().isEmpty();
        boolean chatSelected = hasSelection();
        m.items.add(new Item(Component.translatable("minecrafttweak.chat_extras.copy"), chatSelected || inputSelected, () -> {
            if (inputSelected) {
                mc.keyboardHandler.setClipboard(box.getHighlighted());
            } else {
                copySelection();
            }
        }));
        boolean canPaste;
        try {
            String clip = mc.keyboardHandler.getClipboard();
            canPaste = clip != null && !clip.isEmpty();
        } catch (Throwable t) {
            canPaste = true; // 中身が分からないときは押せるようにする
        }
        m.items.add(new Item(Component.translatable("minecrafttweak.chat_extras.paste"), canPaste && box != null, () -> {
            String clip = mc.keyboardHandler.getClipboard();
            if (clip != null && !clip.isEmpty()) {
                box.insertText(clip);
            }
        }));

        int line = lineAt(mouseX, mouseY, false);
        GuiMessage target = line >= 0 ? messageAt(line) : null;
        Info info = target != null ? INFO.get(target) : null;
//#if MENTION
        Style style = clickedStyle(mouseX, mouseY);
        if (com.eeeeeeruki.minecrafttweak.mention.client.ReplyClient.canReplyAt(style)) {
            m.items.add(new Item(Component.translatable("minecrafttweak.chat_extras.reply"), true,
                    () -> com.eeeeeeruki.minecrafttweak.mention.client.ReplyClient.replyAt(style)));
        } else if (info != null && !info.deleted && info.sender != null
                && com.eeeeeeruki.minecrafttweak.mention.client.ReplyClient.canReplyTo(info.name, info.body)) {
            // No Chat Reports などで返信の印が付かなかったチャットは、覚えておいた名前と本文で返信する
            String replyName = info.name;
            String replyText = info.body;
            m.items.add(new Item(Component.translatable("minecrafttweak.chat_extras.reply"), true,
                    () -> com.eeeeeeruki.minecrafttweak.mention.client.ReplyClient.replyTo(replyName, replyText)));
        }
//#endif
        boolean server = serverSupports();
        boolean deletable = false;
        if (target != null && info != null && !info.deleted && server && mc.player != null) {
            if (info.key != null) {
                deletable = mc.player.getUUID().equals(info.sender) || hasLevel(1);
            } else {
                deletable = info.plain != null && !info.plain.isEmpty()
                        && (hasLevel(1) || (info.disguised && mc.player.getUUID().equals(info.sender)));
            }
        }
        Info targetInfo = info;
        m.items.add(new Item(Component.translatable("minecrafttweak.chat_extras.delete"), deletable, () -> {
            JsonObject o = new JsonObject();
            if (targetInfo.key != null) {
                o.addProperty("op", "del");
                o.addProperty("k", targetInfo.key);
            } else {
                o.addProperty("op", "sys");
                o.addProperty("t", targetInfo.plain);
            }
            send(o);
        }));
        // だれのメッセージか分からない行（お知らせなど）では出さない（「? のメッセージ」になるため）
        if (mc.player != null && hasLevel(4) && info != null && info.sender != null) {
            boolean ok = server;
            m.items.add(new Item(Component.translatable("minecrafttweak.chat_extras.delete_all",
                    info != null && info.name != null ? info.name : "?"), ok, () -> {
                JsonObject o = new JsonObject();
                o.addProperty("op", "all");
                o.addProperty("u", targetInfo.sender.toString());
                send(o);
            }));
        }
        Font font = mc.font;
        int w = 0;
        for (Item item : m.items) {
            w = Math.max(w, font.width(item.label));
        }
        m.width = w + 12;
        int h = m.items.size() * ITEM_HEIGHT + 4;
        m.x = (int) Math.min(mouseX, screen.width - m.width - 2);
        m.y = (int) Math.min(mouseY, screen.height - h - 2);
        menu = m;
    }

    private static int itemAt(double mouseX, double mouseY) {
        Menu m = menu;
        if (m == null || mouseX < m.x || mouseX >= m.x + m.width || mouseY < m.y + 2) {
            return -1;
        }
        int i = (int) ((mouseY - m.y - 2) / ITEM_HEIGHT);
        return i >= 0 && i < m.items.size() ? i : -1;
    }

    /** サーバーがメッセージの削除に対応しているか（1人プレイと LAN の本人は自分がサーバー）。 */
    private static boolean serverSupports() {
        if (!HostSettings.onRemoteServer()) {
            return true;
        }
        return Boolean.TRUE.equals(HostSettings.enabled("chat_extras")) && !"f".equals(HostSettings.text("chat_extras", "menu"));
    }

    private static void send(JsonObject o) {
        byte[] data = o.toString().getBytes(StandardCharsets.UTF_8);
        com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork.sendUpload(0, 1, DATA_ID, data);
    }

    // ---------------------------------------------------------------- 入力

    private static boolean option(boolean menuOption) {
        return ChatExtrasFeature.option(menuOption ? ChatExtrasFeature.INSTANCE.menu : ChatExtrasFeature.INSTANCE.select);
    }

    /** メニューを使うか（メンションの「右クリックで返信」は、メニューの中に入れる）。 */
    public static boolean menuEnabled() {
        return ChatExtrasFeature.INSTANCE != null && option(true);
    }

    /** マウスのボタンを押した。true ならここで使った（チャット画面には渡さない）。 */
    public static boolean mousePressed(ChatScreen screen, double mx, double my, int button) {
        if (!ChatExtrasFeature.on()) {
            return false;
        }
        if (menu != null) {
            int i = itemAt(mx, my);
            Menu m = menu;
            menu = null;
            if (i >= 0 && m.items.get(i).enabled()) {
                m.items.get(i).action().run();
            }
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT && option(true)) {
            openMenu(screen, mx, my);
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT && option(false)) {
            int line = lineAt(mx, my, false);
            if (line < 0) {
                clearSelection();
                return false;
            }
            Style style = clickedStyle(mx, my);
            if (style != null && style.getClickEvent() != null) {
                clearSelection(); // リンクやコマンドのクリックはそのまま
                return false;
            }
            GuiMessage.Line l = access().minecrafttweak$trimmed().get(line);
            selA = selB = l;
            charA = charB = charAt(l, chatX(mx));
            dragging = true;
        }
        return false;
    }

    public static boolean mouseDragged(double mx, double my, int button) {
        if (!dragging || button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        int line = lineAt(mx, my, true);
        if (line < 0) {
            return false;
        }
        GuiMessage.Line l = access().minecrafttweak$trimmed().get(line);
        selB = l;
        charB = charAt(l, chatX(mx));
        return true;
    }

    public static void mouseReleased(int button) {
        if (dragging && button == InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = false;
            if (!hasSelection()) {
                clearSelection();
            }
        }
    }

    /** キーを押した。true ならここで使った。 */
    public static boolean keyPressed(ChatScreen screen, int key, boolean copy) {
        if (!ChatExtrasFeature.on()) {
            return false;
        }
        if (menu != null && key == InputConstants.KEY_ESCAPE) {
            menu = null;
            return true;
        }
        if (copy && hasSelection()) {
            EditBox box = input(screen);
            if (box == null || box.getHighlighted().isEmpty()) {
                copySelection();
                return true;
            }
        }
        return false;
    }

    public static void closed() {
        menu = null;
        clearSelection();
    }

    // ---------------------------------------------------------------- 描く

    /** チャット画面を描き終わったとき。 */
    public static void render(ChatScreen screen, GuiGraphics g, int mouseX, int mouseY) {
        if (!ChatExtrasFeature.on()) {
            return;
        }
        drawSelection(g);
        drawMenu(g, screen, mouseX, mouseY);
    }

    private static void drawSelection(GuiGraphics g) {
        if (!hasSelection()) {
            return;
        }
        ChatComponent chat = chat();
        List<GuiMessage.Line> trimmed = access().minecrafttweak$trimmed();
        int ia = indexOfLine(selA), ib = indexOfLine(selB);
        int hi = Math.max(ia, ib), lo = Math.min(ia, ib);
        int cHi = ia == hi ? charA : charB, cLo = ia == hi ? charB : charA;
        if (ia == ib) {
            cHi = Math.min(charA, charB);
            cLo = Math.max(charA, charB);
        }
        float scale = (float) scale();
        int lh = lineHeight();
        int bottom0 = Mth.floor((Minecraft.getInstance().getWindow().getGuiScaledHeight() - 40) / scale);
        int scroll = access().minecrafttweak$scroll();
        int visible = Math.min(chat.getLinesPerPage(), trimmed.size());
//#if MC>=12106
        g.pose().pushMatrix();
        g.pose().scale(scale, scale);
        g.pose().translate(4.0F, 0.0F);
//#else
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1.0F);
        g.pose().translate(4.0F, 0.0F, 25.0F);
//#endif
        for (int r = 0; r < visible; r++) {
            int i = r + scroll;
            if (i < lo || i > hi || i >= trimmed.size()) {
                continue;
            }
            Glyphs gl = glyphs(trimmed.get(i).content());
            int from = i == hi ? cHi : 0;
            int to = i == lo ? cLo : gl.widths.length;
            float x0 = widthTo(gl, from), x1 = widthTo(gl, to);
            if (i != lo && x1 <= x0) {
                x1 = x0 + 3; // 空の行も選んだのが分かるように
            }
            if (x1 <= x0) {
                continue;
            }
            int bottom = bottom0 - r * lh;
//#if MC>=12106
            g.fill(Mth.floor(x0), bottom - lh, Mth.ceil(x1), bottom, 0x603B7FFF); // 文字の上に重なるので薄め
//#else
            g.fill(Mth.floor(x0), bottom - lh, Mth.ceil(x1), bottom, 0x803B7FFF);
//#endif
        }
//#if MC>=12106
        g.pose().popMatrix();
//#else
        g.pose().popPose();
//#endif
    }

    private static void drawMenu(GuiGraphics g, ChatScreen screen, int mouseX, int mouseY) {
        Menu m = menu;
        if (m == null) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int h = m.items.size() * ITEM_HEIGHT + 4;
//#if MC<12106
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 400.0F);
//#endif
        g.fill(m.x - 1, m.y - 1, m.x + m.width + 1, m.y + h + 1, 0xFF5A5A5A);
        g.fill(m.x, m.y, m.x + m.width, m.y + h, 0xF0161616);
        int hover = itemAt(mouseX, mouseY);
        for (int i = 0; i < m.items.size(); i++) {
            Item item = m.items.get(i);
            int y = m.y + 2 + i * ITEM_HEIGHT;
            if (i == hover && item.enabled()) {
                g.fill(m.x + 1, y, m.x + m.width - 1, y + ITEM_HEIGHT, 0x40FFFFFF);
            }
//#if MC>=260100
            g.text(font, item.label(), m.x + 6, y + 2, item.enabled() ? 0xFFFFFFFF : 0xFF6E6E6E, false);
//#else
            g.drawString(font, item.label(), m.x + 6, y + 2, item.enabled() ? 0xFFFFFFFF : 0xFF6E6E6E, false);
//#endif
        }
//#if MC<12106
        g.pose().popPose();
//#endif
    }

    // ---------------------------------------------------------------- サーバーから

    /** サーバーから届いた「消して」（ネットワークのスレッドから呼ばれることもある）。 */
    public static void onServerData(byte[] data) {
        JsonObject o;
        try {
            o = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        Minecraft.getInstance().execute(() -> apply(o));
    }

    private static void apply(JsonObject o) {
        String op = o.has("op") ? o.get("op").getAsString() : "";
        String name = o.has("n") ? o.get("n").getAsString() : "?";
        List<GuiMessage> all = access().minecrafttweak$all();
        boolean changed = false;
        ListIterator<GuiMessage> it = all.listIterator();
        while (it.hasNext()) {
            GuiMessage m = it.next();
            Info info = INFO.get(m);
            if (info == null || info.deleted) {
                continue;
            }
            boolean hit = switch (op) {
                case "del" -> info.key != null && info.key.equals(o.get("k").getAsString());
                case "all" -> info.sender != null && info.sender.toString().equals(o.get("u").getAsString());
                case "sys" -> info.key == null && info.plain != null && info.plain.equals(o.get("t").getAsString());
                default -> false;
            };
            if (!hit) {
                continue;
            }
            Component marker = info.key != null || info.disguised
                    ? Component.translatable("minecrafttweak.chat_extras.deleted", info.name != null ? info.name : name)
                    : Component.translatable("minecrafttweak.chat_extras.deleted_system");
//#if MC>=260100
            GuiMessage replaced = new GuiMessage(m.addedTime(), marker.copy().withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), null,
                    GuiMessageSource.SYSTEM_SERVER, null);
//#else
            GuiMessage replaced = new GuiMessage(m.addedTime(), marker.copy().withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), null, null);
//#endif
            Info dead = new Info();
            dead.deleted = true;
            dead.sender = info.sender;
            dead.name = info.name;
            INFO.put(replaced, dead);
            it.set(replaced);
            changed = true;
            if (op.equals("sys")) {
                break; // システムメッセージは、いちばん新しい1つだけ
            }
        }
        if (changed) {
            clearSelection();
            access().minecrafttweak$refresh();
        }
    }
}
