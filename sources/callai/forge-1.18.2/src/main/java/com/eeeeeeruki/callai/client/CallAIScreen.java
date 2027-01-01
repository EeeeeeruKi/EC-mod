package com.eeeeeeruki.callai.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Call AI の設定画面。タブ「自分」と「サーバー（OP）」があります */
public class CallAIScreen extends Screen {
    private enum Kind { INFO, CYCLE, TEXT, SECRET, ACTION }

    private record Row(Kind kind, String label, String value, List<String> options, String template,
                       String clear, String button) {}

    private record Label(int x, int y, String text, int color) {}

    private JsonObject data;
    private boolean serverTab;
    private int page;
    private String message = "";
    private boolean ok = true;
    private final List<Row> rows = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();

    public CallAIScreen(JsonObject data) {
        super(new net.minecraft.network.chat.TextComponent("Call AI"));
        this.data = data;
    }

    /** サーバーから新しい設定が届いた時 */
    public void update(JsonObject d) {
        this.data = d;
        if (d.has("message") && !d.get("message").getAsString().isEmpty()) {
            message = d.get("message").getAsString();
            ok = !d.has("ok") || d.get("ok").getAsBoolean();
        }
        refresh();
    }

    private void refresh() {
        clearWidgets();
        init();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------
    // 並べる項目
    // ------------------------------------------------------------------

    private boolean isOp() {
        return data.has("op") && data.get("op").getAsBoolean();
    }

    private String self(String k) {
        JsonObject s = data.has("self") ? data.getAsJsonObject("self") : new JsonObject();
        return s.has(k) ? s.get(k).getAsString() : "";
    }

    private String server(String k) {
        JsonObject s = data.has("server") ? data.getAsJsonObject("server") : new JsonObject();
        return s.has(k) ? s.get(k).getAsString() : "";
    }

    private void buildRows() {
        rows.clear();
        if (!serverTab || !isOp()) {
            info("使っているキー", self("keySource"));
            secret("自分のキー（Gemini）", self("key_gemini"), "ai key set gemini %s", "ai key clear gemini");
            secret("自分のキー（Claude）", self("key_claude"), "ai key set claude %s", "ai key clear claude");
            secret("自分のキー（OpenAI互換）", self("key_openai"), "ai key set openai %s", "ai key clear openai");
            secret("自分のキー（検索・Tavily）", self("key_search"), "ai key set search %s", "ai key clear search");
            cycle("自分のキーをみんなに貸す", self("keyShare"), List.of("true", "false"), "ai key share %s");
            text("人のキーを借りる（名前）", "", "ai key use %s");
            action("借りるのをやめる", "やめる", "ai key use");
            cycle("画面の読み取り", self("read"), List.of("true", "false"), "ai read %s");
            cycle("このサーバーに画面を撮らせる", String.valueOf(ScreenConsent.allowed()), List.of("true", "false"), "client:consent %s");
            cycle("自分へのAIの反応", self("reactMe"), List.of("true", "false"), "ai react me %s");
            action("AIとの会話", "リセット", "ai reset");
            text("AIに覚えさせる", "", "ai memory add %s");
            int i = 1;
            JsonObject s = data.has("self") ? data.getAsJsonObject("self") : new JsonObject();
            if (s.has("memory")) {
                for (JsonElement e : s.getAsJsonArray("memory")) {
                    action("覚えてる: " + e.getAsString(), "忘れる", "ai memory remove " + i);
                    i++;
                }
            }
            if (i > 1) action("覚えてることを全部", "忘れる", "ai memory clear");
        } else {
            cycle("つなぐ先", server("provider"), List.of("gemini", "openai", "claude"), "ai provider %s");
            text("モデル", server("model"), "ai model %s");
            text("OpenAI互換のURL", server("openaiUrl"), "ai openai url %s");
            secret("Claudeのキー", server("claudeKey"), "ai key server claude %s", "ai key server claude clear");
            secret("OpenAI互換のキー", server("openaiKey"), "ai key server openai %s", "ai key server openai clear");
            secret("サーバーのキー（Gemini）", server("defaultKey"), "ai key server gemini %s", "ai key server gemini clear");
            cycle("サブのつなぐ先", server("subProvider"), List.of("none", "gemini", "openai", "claude"), "ai sub provider %s");
            text("サブのモデル", server("subModel"), "ai sub model %s");
            text("サブのURL（空はメインと同じ）", server("subUrl"), "ai sub url %s");
            secret("サブのキー", server("subKey"), "ai key server sub %s", "ai key server sub clear");
            text("AIの名前", server("botName"), "ai name %s");
            cycle("かんたんモード", server("lite"), List.of("auto", "on", "off"), "ai lite %s");
            cycle("考える量", server("thinking"), List.of("default", "minimal", "low", "medium", "high"), "ai thinking %s");
            text("返事を待つ秒数", server("timeout"), "ai timeout %s");
            cycle("コマンドの実行", server("cmdMode"), List.of("all", "do", "off"), "ai commands mode %s");
            cycle("コマンドの権限の上限", server("cmdLevel"), List.of("0", "1", "2", "3", "4"), "ai commands level %s");
            cycle("危ないコマンドの確認", server("confirmMode"), List.of("sub", "advisor", "off"), "ai confirm mode %s");
            text("認証を待つ秒数", server("confirmTimeout"), "ai confirm timeout %s");
            cycle("トークンの節約モード", server("save"), List.of("on", "off"), "ai save %s");
            cycle("使った量を返事の下に出す", server("usage"), List.of("on", "off"), "ai usage %s");
            text("1日の回数の上限（0でなし）", server("daily"), "ai daily %s");
            text("クールダウン /tell（秒）", server("cdTell"), "ai cooldown tell %s");
            text("クールダウン チャット（秒）", server("cdChat"), "ai cooldown chat %s");
            text("クールダウン コンソール（秒）", server("cdConsole"), "ai cooldown console %s");
            cycle("進捗の反応", server("reactAdv"), List.of("off", "praise", "tease", "mixed"), "ai react advancement %s");
            cycle("反応する進捗", server("reactScope"), List.of("task", "goal", "challenge"), "ai react advancement scope %s");
            cycle("死んだ時の反応", server("reactDeath"), List.of("off", "tease", "comfort", "mixed"), "ai react death %s");
            cycle("反応の出し方", server("reactOutput"), List.of("chat", "whisper"), "ai react output %s");
            text("反応の確率（%）", server("reactChance"), "ai react chance %s");
            text("反応の間隔（秒）", server("reactCooldown"), "ai react cooldown %s");
            cycle("Web検索", server("search"), List.of("on", "off"), "ai search %s");
            secret("Tavilyのキー", server("tavilyKey"), "ai key server search %s", "ai key server search clear");
            text("検索の結果の数", server("searchResults"), "ai search results %s");
            cycle("検索の頻度", server("searchFreq"), List.of("low", "normal", "high"), "ai search frequency %s");
            text("1回に検索できる回数", server("searchLimit"), "ai search limit %s");
            text("アドバイザー（off かモデル名）", server("advisor"), "ai advisor %s");
            text("アドバイザーに相談できる回数", server("advisorLimit"), "ai advisor limit %s");
            text("1回の助言の上限（トークン）", server("advisorTokens"), "ai advisor tokens %s");
            cycle("会話の要約", server("compact"), List.of("on", "off"), "ai compact %s");
            text("要約する量（入力のトークン数）", server("compactThreshold"), "ai compact threshold %s");
            text("要約するモデル", server("compactModel"), "ai compact model %s");
            cycle("自分から覚える", server("memoryAuto"), List.of("true", "false"), "ai memory auto %s");
            text("チャットの画像（分）", server("chatImages"), "ai chatimages %s");
        }
    }

    private void info(String l, String v) {
        rows.add(new Row(Kind.INFO, l, v, List.of(), "", "", ""));
    }

    private void cycle(String l, String v, List<String> o, String t) {
        rows.add(new Row(Kind.CYCLE, l, v, o, t, "", ""));
    }

    private void text(String l, String v, String t) {
        rows.add(new Row(Kind.TEXT, l, v, List.of(), t, "", ""));
    }

    private void secret(String l, String v, String t, String clear) {
        rows.add(new Row(Kind.SECRET, l, v, List.of(), t, clear, ""));
    }

    private void action(String l, String b, String cmd) {
        rows.add(new Row(Kind.ACTION, l, "", List.of(), cmd, "", b));
    }

    private static String show(String v) {
        return switch (v) {
            case "true" -> "オン";
            case "false" -> "オフ";
            default -> v;
        };
    }

    // ------------------------------------------------------------------
    // 画面
    // ------------------------------------------------------------------

    @Override
    protected void init() {
        labels.clear();
        buildRows();
        int panelW = Math.min(380, width - 20);
        int left = (width - panelW) / 2;

        btn(left, 8, 80, 20, (serverTab ? "" : "▶ ") + "自分", () -> {
            serverTab = false;
            page = 0;
            refresh();
        });
        if (isOp()) {
            btn(left + 84, 8, 110, 20, (serverTab ? "▶ " : "") + "サーバー（OP）", () -> {
                serverTab = true;
                page = 0;
                refresh();
            });
        }
        btn(left + panelW - 60, 8, 60, 20, "閉じる", this::onClose);

        int top = 38;
        int rowH = 24;
        int perPage = Math.max(1, (height - top - 56) / rowH);
        int pages = Math.max(1, (rows.size() + perPage - 1) / perPage);
        if (page >= pages) page = pages - 1;
        int labelW = panelW * 42 / 100;
        int cx = left + labelW;
        int cw = panelW - labelW;

        for (int i = page * perPage, k = 0; i < rows.size() && k < perPage; i++, k++) {
            Row r = rows.get(i);
            int y = top + k * rowH;
            labels.add(new Label(left, r.kind() == Kind.SECRET ? y + 1 : y + 6, font.plainSubstrByWidth(r.label(), labelW - 6), 0xFFFFFF));
            switch (r.kind()) {
                case INFO -> labels.add(new Label(cx, y + 6, font.plainSubstrByWidth(r.value(), cw), 0xAAAAAA));
                case CYCLE -> btn(cx, y, cw, 20, show(r.value()), () -> {
                    int idx = r.options().indexOf(r.value());
                    String next = r.options().get((idx + 1) % r.options().size());
                    run(r.template().formatted(next));
                });
                case TEXT -> {
                    EditBox box = new EditBox(font, cx, y, cw - 52, 20, new net.minecraft.network.chat.TextComponent(r.label()));
                    box.setMaxLength(256);
                    box.setValue(r.value());
                    addRenderableWidget(box);
                    btn(cx + cw - 50, y, 50, 20, "設定", () -> {
                        String v = box.getValue().trim();
                        if (!v.isEmpty()) run(r.template().formatted(v));
                        // サブのURLは、空にしたらメインと同じに戻す
                        else if (r.template().equals("ai sub url %s")) run("ai sub url clear");
                    });
                }
                case SECRET -> {
                    EditBox box = new EditBox(font, cx, y, cw - 104, 20, new net.minecraft.network.chat.TextComponent(r.label()));
                    box.setMaxLength(256);
                    addRenderableWidget(box);
                    labels.add(new Label(left, y + 12, font.plainSubstrByWidth("今: " + r.value(), labelW - 6), 0x888888));
                    btn(cx + cw - 102, y, 50, 20, "設定", () -> {
                        String v = box.getValue().trim();
                        if (!v.isEmpty()) run(r.template().formatted(v));
                    });
                    btn(cx + cw - 50, y, 50, 20, "消す", () -> run(r.clear()));
                }
                case ACTION -> btn(cx, y, cw, 20, r.button(), () -> run(r.template()));
            }
        }

        if (pages > 1) {
            int py = height - 26;
            btn(left, py, 40, 20, "◀", () -> {
                page = (page + pages - 1) % pages;
                refresh();
            });
            btn(left + panelW - 40, py, 40, 20, "▶", () -> {
                page = (page + 1) % pages;
                refresh();
            });
            String p = (page + 1) + " / " + pages;
            labels.add(new Label(left + (panelW - font.width(p)) / 2, py + 6, p, 0xAAAAAA));
        }
        if (!message.isEmpty()) {
            labels.add(new Label(left, height - 44, font.plainSubstrByWidth(message, panelW), ok ? 0x55FF55 : 0xFF5555));
        }
    }

    private void run(String cmd) {
        // このPCだけの設定（サーバーには送らない）
        if (cmd.startsWith("client:consent ")) {
            ScreenConsent.set(cmd.endsWith("true"));
            ok = true;
            message = net.minecraft.client.Minecraft.getInstance().hasSingleplayerServer() ? "1人用のワールドでは、いつも許可されています。" : "変更しました。";
            refresh();
            return;
        }
        JsonObject o = new JsonObject();
        o.addProperty("cmd", cmd);
        message = "送っています…";
        ok = true;
        ClientGui.sendAction(o.toString());
    }

    //#BTN
    private void btn(int x, int y, int w, int h, String text, Runnable action) {
        addRenderableWidget(new Button(x, y, w, h, new net.minecraft.network.chat.TextComponent(text), b -> action.run()));
    }
    //#END

    //#RENDER
    @Override
    public void render(PoseStack g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        for (Label l : labels) drawString(g, font, l.text(), l.x(), l.y(), l.color());
    }
    //#END
}
