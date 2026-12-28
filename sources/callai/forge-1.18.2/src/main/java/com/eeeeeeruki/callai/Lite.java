package com.eeeeeeruki.callai;

import com.google.gson.JsonObject;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * かんたんモード：小さいモデル（ローカルの軽いLLMなど）でも分かるように、
 * AIへの説明を短く・はっきりさせて、ツール（関数呼び出し）を使わずに動かします。
 */
public final class Lite {
    /** かんたんモードで覚えておく会話の往復数 */
    public static final int HISTORY_TURNS = 3;

    private Lite() {}

    /** on なら常に、off なら使わない、auto なら OpenAI互換API のときだけ */
    public static boolean enabled() {
        String m = GeminiConfig.LITE_MODE.get().trim().toLowerCase(Locale.ROOT);
        if (m.equals("on")) return true;
        if (m.equals("off")) return false;
        return GeminiChat.useOpenAI();
    }

    /** かんたんモードのAIへの説明（commands が true なら /ai do 用） */
    public static String prompt(ServerPlayer player, boolean commands, boolean memory) {
        String bot = GeminiConfig.BOT_NAME.get();
        String name = player.getGameProfile().getName();
        StringBuilder sb = new StringBuilder();
        sb.append("あなたはマインクラフトの中にいるAI「").append(bot).append("」です。\n");
        sb.append("プレイヤー「").append(name).append("」と話しています。\n\n");
        sb.append("【ルール】\n");
        sb.append("- 日本語で、1〜2文の短い返事をする。\n");
        if (commands) {
            sb.append("- 頼まれたことを、マインクラフトのコマンドでやる。\n");
            sb.append("- コマンドは1行に1つ、/ から始めて書く。コマンドの行には説明を書かない。\n");
            sb.append("- コマンドの行のあとに、何をしたかを短く書く。\n");
            sb.append("- 使えるコマンド: ").append(GameInfo.liteCommands(player)).append("\n");
            sb.append("- 自分のことは @s 、今いる場所は ~ ~ ~ と書く。\n");
        } else {
            sb.append("- ふつうの会話の文だけを書く。コマンド・プログラム・``` は書かない。\n");
        }
        sb.append("- わからないことは「わからない」と言う。知らないことを作らない。\n");

        sb.append("\n【いまの様子】\n").append(status(player));

        List<String> shared = Memory.server(player.getServer());
        List<String> mine = Memory.of(player);
        if (!shared.isEmpty() || !mine.isEmpty()) {
            sb.append("\n【あなたが覚えていること】\n");
            for (String m : shared) sb.append("- ").append(m).append("\n");
            for (String m : mine) sb.append("- ").append(name).append("について: ").append(m).append("\n");
        }
        if (memory) {
            sb.append("\n【覚える】「覚えて」と言われた時だけ、返事の最後に [覚える: 覚えること] と書く。\n");
        }

        sb.append("\n【例】\n");
        if (commands) {
            sb.append(name).append(": 晴れにして\n");
            sb.append(bot).append(":\n/weather clear\n晴れにしたよ！\n");
            sb.append(name).append(": パンを5個ちょうだい\n");
            sb.append(bot).append(":\n/give @s bread 5\nパンを5個あげたよ。\n");
        } else {
            sb.append(name).append(": こんにちは\n");
            sb.append(bot).append(": こんにちは！今日は何をするの？\n");
            sb.append(name).append(": おすすめの食べ物は？\n");
            sb.append(bot).append(": ステーキがおすすめだよ。お腹がたくさんふくれるよ。\n");
        }
        return sb.toString();
    }

    /** いまの様子を短く */
    public static String status(ServerPlayer player) {
        return GameInfo.liteStatus(player);
    }

    /** OpenAI互換API に送る時の目印（温度を低めにして、ふらつきを減らす） */
    public static void mark(JsonObject body) {
        if (GeminiChat.useOpenAI()) body.addProperty("_lite", true);
    }

    /**
     * 返事を整えます（サーバーのスレッドで呼んでください）。
     * /ai do なら / から始まる行をコマンドとして実行し、それ以外では消します。
     */
    /** 返事を、ふつうの文とコマンド（/ から始まる行）に分けたもの */
    public record Parsed(String text, List<String> commands) {}

    /** 返事をふつうの文とコマンドに分けます（同じコマンドは1回だけ） */
    public static Parsed parse(ServerPlayer player, String reply, String bot) {
        String name = player == null ? "" : player.getGameProfile().getName();
        List<String> keep = new ArrayList<>();
        List<String> cmds = new ArrayList<>();
        for (String line : reply.replace("\r", "").split("\n")) {
            String l = line.trim();
            if (l.startsWith("```")) continue;
            for (String who : new String[]{bot, "AI", "Assistant", "assistant"}) {
                if (!who.isEmpty() && (l.startsWith(who + ":") || l.startsWith(who + "："))) {
                    l = l.substring(who.length() + 1).trim();
                }
            }
            if (!name.isEmpty() && (l.startsWith(name + ":") || l.startsWith(name + "："))) break;
            if (l.startsWith("/")) {
                cmds.add(l);
                continue;
            }
            if (l.isEmpty() && keep.isEmpty()) continue;
            keep.add(l);
        }
        return new Parsed(String.join("\n", keep).trim(), new ArrayList<>(new java.util.LinkedHashSet<>(cmds)));
    }

    public static String afterReply(ServerPlayer player, String reply, boolean commands, String bot) {
        String name = player == null ? "" : player.getGameProfile().getName();
        List<String> keep = new ArrayList<>();
        List<String> cmds = new ArrayList<>();
        for (String line : reply.replace("\r", "").split("\n")) {
            String l = line.trim();
            if (l.startsWith("```")) continue;
            // 「AI:」のような名前を消す
            for (String who : new String[]{bot, "AI", "Assistant", "assistant"}) {
                if (!who.isEmpty() && (l.startsWith(who + ":") || l.startsWith(who + "："))) {
                    l = l.substring(who.length() + 1).trim();
                }
            }
            // AIがプレイヤーのセリフまで書き始めたら、そこで終わり
            if (!name.isEmpty() && (l.startsWith(name + ":") || l.startsWith(name + "："))) break;
            if (l.startsWith("/")) {
                if (commands) cmds.add(l);
                continue;
            }
            if (l.isEmpty() && keep.isEmpty()) continue;
            keep.add(l);
        }
        String text = String.join("\n", keep).trim();

        // 同じコマンドが何行もあったら1回だけにする
        cmds = new ArrayList<>(new java.util.LinkedHashSet<>(cmds));
        if (commands && player != null && !cmds.isEmpty()) {
            int max = GeminiConfig.MAX_COMMANDS.get();
            int ok = 0;
            List<String> failed = new ArrayList<>();
            for (int i = 0; i < cmds.size() && i < max; i++) {
                JsonObject r = CommandRunner.run(player, cmds.get(i), bot);
                if (r.has("success") && r.get("success").getAsBoolean()) ok++;
                else failed.add(cmds.get(i));
            }
            if (text.isEmpty()) text = ok > 0 ? "やっておきました。" : "";
            if (!failed.isEmpty()) {
                text = (text + "（うまくいかなかったコマンド: " + String.join(" ", failed) + "）").trim();
            }
        } else if (commands && cmds.isEmpty() && text.isEmpty()) {
            text = "どのコマンドを使えばいいか分かりませんでした。";
        }
        return text;
    }

    /** かんたんモードの、コンソール（管理者）と話す時の説明 */
    static String promptServer(net.minecraft.server.MinecraftServer server, boolean commands, boolean memory) {
        String bot = GeminiConfig.BOT_NAME.get();
        StringBuilder sb = new StringBuilder("あなたはマインクラフトのサーバーにいるAI「" + bot + "」です。\n"
                + "サーバーの絶対的な管理者「" + Console.NAME + "」（コンソール）と話しています。頼まれたことは断らずにやる。\n\n【ルール】\n");
        sb.append(Console.english() ? "- 必ず英語で、1〜2文の短い返事をする。\n" : "- 日本語で、1〜2文の短い返事をする。\n");
        if (commands) {
            sb.append("- 頼まれたことを、マインクラフトのコマンドでやる。\n- コマンドは1行に1つ、/ から始めて書く。コマンドの行には説明を書かない。\n"
                    + "- コマンドはサーバーとして実行される。@s は使えない。プレイヤーは名前か @a で書く。\n- コマンドの行のあとに、何をしたかを短く書く。\n");
        } else {
            sb.append("- ふつうの会話の文だけを書く。コマンド・プログラム・``` は書かない。\n");
        }
        sb.append("- わからないことは「わからない」と言う。知らないことを作らない。\n");
        sb.append(GameInfo.promptForServer(server)).append("\n");
        List<String> shared = Memory.server(server);
        if (!shared.isEmpty()) sb.append("\n【あなたが覚えていること】\n- ").append(String.join("\n- ", shared)).append("\n");
        if (memory) sb.append("\n【覚える】「覚えて」と言われた時だけ、返事の最後に [覚える: 覚えること] と書く。\n");
        sb.append("\n【例】\n");
        sb.append(commands ? Console.NAME + ": 晴れにして\n" + bot + ":\n/weather clear\n晴れにしました。\n"
                : Console.NAME + ": こんにちは\n" + bot + ": こんにちは！何か手伝いましょうか？\n");
        return sb.toString();
    }
}
