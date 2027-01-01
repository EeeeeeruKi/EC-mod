package com.eeeeeeruki.callai;

import com.eeeeeeruki.callai.network.CallAINetwork;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * 設定画面（GUI）のサーバー側。画面に出す今の設定を送り、画面で変えた設定は /ai のコマンドとして実行します
 * （なので、OP用の設定はOPでないと変えられません）。
 */
public final class GuiData {
    private GuiData() {}

    /** 画面からの操作（サーバーのスレッドで呼んでください） */
    public static void onAction(ServerPlayer player, String json) {
        JsonObject in;
        try {
            in = JsonParser.parseString(json).getAsJsonObject();
        } catch (Exception e) {
            return;
        }
        String message = "";
        boolean ok = true;
        if (in.has("cmd")) {
            String cmd = in.get("cmd").getAsString().trim();
            while (cmd.startsWith("/")) cmd = cmd.substring(1).trim();
            if (!(cmd.equals("ai") || cmd.startsWith("ai ")) || cmd.contains("\n") || cmd.length() > 1000
                    || cmd.startsWith("ai do ")) {
                message = "その操作はできません。";
                ok = false;
            } else {
                Capture capture = new Capture();
                try {
                    player.getServer().getCommands().performCommand(
                            player.createCommandSourceStack().withSource(capture), cmd);
                } catch (Exception e) {
                    capture.lines.add("エラー: " + e.getMessage());
                    capture.failed = true;
                }
                ok = !capture.failed;
                List<String> l = capture.lines;
                message = l.isEmpty() ? (ok ? "変更しました。" : "変更できませんでした。")
                        : String.join(" ", l.subList(Math.max(0, l.size() - 2), l.size()));
            }
        }
        send(player, in.has("open") && in.get("open").getAsBoolean(), message, ok);
    }

    public static void send(ServerPlayer player, boolean open, String message, boolean ok) {
        JsonObject out = build(player);
        out.addProperty("open", open);
        out.addProperty("message", message);
        out.addProperty("ok", ok);
        CallAINetwork.sendGuiData(player, out.toString());
    }

    private static JsonObject build(ServerPlayer player) {
        JsonObject root = new JsonObject();
        boolean op = player.hasPermissions(2);
        root.addProperty("op", op);
        root.addProperty("bot", GeminiConfig.BOT_NAME.get());

        JsonObject self = new JsonObject();
        KeyStore.Entry e = KeyStore.entry(player);
        for (String k : KeyStore.KINDS) {
            String own = KeyStore.ownKey(player, k);
            self.addProperty("key_" + k, own.isEmpty() ? "なし" : mask(own));
        }
        self.addProperty("keyShare", String.valueOf(e != null && e.isPublic));
        self.addProperty("keySource", KeyStore.resolve(player, KeyStore.currentKind()).source());
        self.addProperty("read", ReadSettings.isEnabled(player));
        self.addProperty("reactMe", !Reactions.isOptedOut(player));
        JsonArray mem = new JsonArray();
        for (String m : Memory.of(player)) mem.add(m);
        self.add("memory", mem);
        root.add("self", self);

        if (op) {
            JsonObject s = new JsonObject();
            s.addProperty("provider", GeminiConfig.PROVIDER.get());
            s.addProperty("model", GeminiChat.currentModel());
            s.addProperty("openaiUrl", GeminiConfig.OPENAI_BASE_URL.get());
            s.addProperty("claudeKey", maskOrNone(Secrets.dec(GeminiConfig.CLAUDE_API_KEY.get())));
            s.addProperty("openaiKey", maskOrNone(Secrets.dec(GeminiConfig.OPENAI_API_KEY.get())));
            s.addProperty("defaultKey", maskOrNone(KeyStore.defaultKey()));
            s.addProperty("botName", GeminiConfig.BOT_NAME.get());
            s.addProperty("subProvider", GeminiConfig.SUB_PROVIDER.get());
            s.addProperty("subModel", GeminiConfig.SUB_MODEL.get());
            s.addProperty("subUrl", GeminiConfig.SUB_URL.get());
            s.addProperty("subKey", Secrets.dec(GeminiConfig.SUB_API_KEY.get()).isBlank() ? "メインと同じ" : mask(Secrets.dec(GeminiConfig.SUB_API_KEY.get())));
            s.addProperty("lite", GeminiConfig.LITE_MODE.get());
            s.addProperty("thinking", GeminiConfig.THINKING_LEVEL.get());
            s.addProperty("timeout", String.valueOf(GeminiConfig.TIMEOUT_SECONDS.get()));
            s.addProperty("cmdMode", GeminiConfig.COMMAND_MODE.get());
            s.addProperty("cmdLevel", String.valueOf(GeminiConfig.COMMAND_MAX_LEVEL.get()));
            s.addProperty("confirmMode", Confirm.mode());
            s.addProperty("confirmTimeout", String.valueOf(GeminiConfig.CONFIRM_TIMEOUT.get()));
            s.addProperty("save", Saver.on() ? "on" : "off");
            s.addProperty("usage", GeminiConfig.USAGE_SHOW.get() ? "on" : "off");
            s.addProperty("daily", String.valueOf(GeminiConfig.DAILY_LIMIT.get()));
            s.addProperty("cdTell", String.valueOf(GeminiConfig.COOLDOWN_TELL.get()));
            s.addProperty("cdChat", String.valueOf(GeminiConfig.COOLDOWN_CHAT.get()));
            s.addProperty("cdConsole", String.valueOf(GeminiConfig.COOLDOWN_CONSOLE.get()));
            s.addProperty("reactAdv", GeminiConfig.REACT_ADV_MODE.get());
            s.addProperty("reactScope", GeminiConfig.REACT_ADV_SCOPE.get());
            s.addProperty("reactDeath", GeminiConfig.REACT_DEATH_MODE.get());
            s.addProperty("reactOutput", GeminiConfig.REACT_OUTPUT.get());
            s.addProperty("reactChance", String.valueOf(GeminiConfig.REACT_CHANCE.get()));
            s.addProperty("reactCooldown", String.valueOf(GeminiConfig.REACT_COOLDOWN.get()));
            s.addProperty("search", GeminiConfig.SEARCH_ENABLED.get() ? "on" : "off");
            s.addProperty("tavilyKey", maskOrNone(Secrets.dec(GeminiConfig.TAVILY_API_KEY.get())));
            s.addProperty("searchResults", String.valueOf(GeminiConfig.SEARCH_MAX_RESULTS.get()));
            s.addProperty("searchFreq", GeminiConfig.SEARCH_FREQUENCY.get());
            s.addProperty("searchLimit", String.valueOf(GeminiConfig.SEARCH_MAX_PER_MESSAGE.get()));
            s.addProperty("advisor", ClaudeClient.advisorModel().isEmpty() ? "off" : ClaudeClient.advisorModel());
            s.addProperty("advisorLimit", String.valueOf(GeminiConfig.ADVISOR_MAX_USES.get()));
            s.addProperty("advisorTokens", String.valueOf(GeminiConfig.ADVISOR_MAX_TOKENS.get()));
            s.addProperty("compact", GeminiConfig.COMPACT_ENABLED.get() ? "on" : "off");
            s.addProperty("compactThreshold", String.valueOf(GeminiConfig.COMPACT_THRESHOLD.get()));
            s.addProperty("compactModel", Compact.model().isEmpty() ? "default" : Compact.model());
            s.addProperty("memoryAuto", String.valueOf(GeminiConfig.MEMORY_AUTO.get()));
            s.addProperty("chatImages", String.valueOf(GeminiConfig.CHAT_IMAGE_MINUTES.get()));
            root.add("server", s);
        }
        return root;
    }

    private static String maskOrNone(String key) {
        return key == null || key.isBlank() ? "なし" : mask(key);
    }

    private static String mask(String key) {
        String k = key.trim();
        if (k.length() <= 8) return "****";
        return k.substring(0, 4) + "…" + k.substring(k.length() - 4);
    }

    /** コマンドの結果のメッセージを集めます */
    private static final class Capture implements CommandSource {
        final List<String> lines = new ArrayList<>();
        boolean failed;

        @Override
        public void sendMessage(Component message, java.util.UUID uuid) {
            lines.add(message.getString());
            if (message.getStyle().getColor() != null
                    && message.getStyle().getColor().equals(net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.RED))) {
                failed = true;
            }
        }

        @Override
        public boolean acceptsSuccess() {
            return true;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return true;
        }
    }
}
