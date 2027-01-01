package com.eeeeeeruki.callai;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import java.util.ArrayList;
import java.util.List;

/** /ai help：使えるコマンドの一覧（クリックすると入力欄に入ります） */
final class Help {
    private Help() {}

    private record Line(String cmd, String desc) {}

    private record Topic(String id, String title, boolean op, List<Line> lines) {}

    private static Line l(String cmd, String desc) {
        return new Line(cmd, desc);
    }

    private static final List<Topic> TOPICS = List.of(
            new Topic("talk", "AIと話す", false, List.of(
                    l("/tell @ai <話すこと>", "AIにささやきます（チャットで「@ai 〜」でも話せます）"),
                    l("/ai do <やってほしいこと>", "AIにコマンドを使ってやってもらいます"),
                    l("/ai reset", "AIとの会話をリセットします"),
                    l("/ai compact", "長くなった会話を、今すぐ要約して短くします"),
                    l("/ai confirm <yes|no>", "危なそうなコマンドを、実行するか・やめるかを答えます"),
                    l("/ai status", "今のつなぐ先・使うキー・モデルを見ます"))),
            new Topic("key", "APIキー", false, List.of(
                    l("/ai key", "どの種類に、どのキーを使うかを見ます"),
                    l("/ai key set <gemini|claude|openai|search> <キー>", "自分のキーを設定します"),
                    l("/ai key share <true|false>", "自分のキーを、みんなに貸すかを決めます"),
                    l("/ai key list", "借りられるキーの一覧を見ます"),
                    l("/ai key use <名前>", "人のキーを借ります（名前なしでやめます）"),
                    l("/ai key clear [種類]", "自分のキーを消します（種類なしで全部）"),
                    l("/ai key server <種類|sub> <キー|clear>", "【OP】サーバーのキーを設定します"))),
            new Topic("me", "自分の設定・覚えていること", false, List.of(
                    l("/ai memory add <覚えること>", "AIに自分のことを覚えさせます"),
                    l("/ai memory remove <番号>", "覚えていることを1つ忘れさせます"),
                    l("/ai memory clear", "覚えていることを全部忘れさせます"),
                    l("/ai react me <true|false>", "自分の進捗や死亡に、AIが反応するかを決めます"),
                    l("/ai read <true|false>", "AIに自分の画面を見せるかを決めます（MOD 版のみ）"))),
            new Topic("model", "つなぐ先・モデル", true, List.of(
                    l("/ai provider <gemini|openai|claude> [モデル]", "つなぐ先を変えます（モデルも一緒に決められます）"),
                    l("/ai model <モデル>", "今のつなぐ先のモデルを変えます"),
                    l("/ai openai url <URL>", "OpenAI互換APIのURLを決めます"),
                    l("/ai thinking <default|minimal|low|medium|high>", "AIが考える量を決めます"),
                    l("/ai lite <auto|on|off>", "小さいモデル向けの、かんたんモードを決めます"),
                    l("/ai timeout <秒>", "返事を待つ最大秒数を決めます"),
                    l("/ai save <on|off>", "トークンの節約モードを切り替えます（送る会話や検索結果を減らします）"),
                    l("/ai usage <on|off>", "返事の下に、検索の回数・トークン・時間を出すかを決めます"),
                    l("/ai name <名前>", "AIの名前を変えます"))),
            new Topic("sub", "サブのモデル", true, List.of(
                    l("/ai sub", "サブのモデルの設定を見ます"),
                    l("/ai sub provider <none|gemini|openai|claude> [モデル]", "サブのつなぐ先を決めます（モデルも一緒に決められます）"),
                    l("/ai sub model <モデル>", "サブのモデルを変えます"),
                    l("/ai sub url <URL|clear>", "サブのURLを決めます（clear でメインと同じ）"),
                    l("/ai key server sub <キー|clear>", "サブのキーを決めます（無ければメインと同じ順番で探します）"))),
            new Topic("search", "Web検索", true, List.of(
                    l("/ai search <on|off>", "AIがWebで調べられるようにします"),
                    l("/ai key server search <キー>", "Tavily のキーを設定します"),
                    l("/ai search results <数>", "1回の検索で読む結果の数を決めます"),
                    l("/ai search frequency <low|normal|high>", "AIが検索する頻度を決めます"),
                    l("/ai search limit <回数>", "1回の返事で検索できる回数を決めます"))),
            new Topic("commands", "AIのコマンド実行", true, List.of(
                    l("/ai commands mode <all|do|off>", "AIがコマンドを使える時を決めます"),
                    l("/ai commands level <0-4>", "AIが使えるコマンドの権限の上限を決めます"),
                    l("/ai commands block <コマンド>", "AIに使わせないコマンドを足します"),
                    l("/ai commands unblock <コマンド>", "使わせないコマンドから外します"),
                    l("/ai confirm mode <sub|advisor|off>", "危なそうなコマンドかを、どのAIに確かめてもらうかを決めます"),
                    l("/ai confirm timeout <秒>", "認証を待つ秒数を決めます"),
                    l("/ai console", "サーバーのコンソールから話す時の設定を見ます（コンソールは制限なしの管理者です）"),
                    l("/ai console limits <on|off>", "コンソールのAIのコマンドを制限するかを決めます（コンソールからだけ）"),
                    l("/ai console language <auto|ja|en>", "コンソールに出す言語を決めます（文字化けする時は en）"))),
            new Topic("react", "反応・回数の制限", true, List.of(
                    l("/ai react advancement <off|praise|tease|mixed>", "進捗を達成した時の反応を決めます"),
                    l("/ai react death <off|tease|comfort|mixed>", "死んだ時の反応を決めます"),
                    l("/ai react output <chat|whisper>", "反応をみんなに見せるか、ささやくかを決めます"),
                    l("/ai react chance <0-100>", "反応する確率を決めます"),
                    l("/ai cooldown <tell|chat|console> <秒>", "話しかけられる間隔を決めます"),
                    l("/ai daily <回数>", "1人が1日に話しかけられる回数を決めます（0 で上限なし）"),
                    l("/ai chatimages <分>", "チャットの画像を何分前までAIに見せるかを決めます"),
                    l("/ai memory auto <true|false>", "会話からAIが自分で覚えるかを決めます"),
                    l("/ai memory server add <覚えること>", "サーバーのことを覚えさせます"))),
            new Topic("compact", "会話の要約・アドバイザー", true, List.of(
                    l("/ai compact <on|off|status>", "長い会話を自動で要約するかを決めます"),
                    l("/ai compact threshold <トークン数>", "どれくらい長くなったら要約するかを決めます"),
                    l("/ai compact model <モデル|default>", "要約するモデルを決めます（Gemini・OpenAI互換）"),
                    l("/ai compact prompt <文章|default>", "要約の指示を決めます"),
                    l("/ai compact system <文章|default>", "要約するモデルへのシステムプロンプトを決めます"),
                    l("/ai advisor <モデル|off>", "Claude のアドバイザー（相談役）を決めます"),
                    l("/ai advisor limit <回数>", "1回の返事で相談できる回数を決めます")))
    );

    private static MutableComponent click(String shown, String cmd) {
        return Component.literal(shown).withStyle(s -> s.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, cmd))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("クリックすると入力欄に入ります"))));
    }

    /** 入力欄に入れる文字（< や [ の前まで） */
    private static String fill(String cmd) {
        int cut = cmd.length();
        for (char c : new char[]{'<', '['}) {
            int i = cmd.indexOf(c);
            if (i >= 0 && i < cut) cut = i;
        }
        return cmd.substring(0, cut);
    }

    static int show(CommandSourceStack src, String id) {
        boolean op = src.hasPermission(2);
        MutableComponent out = Component.literal("");
        Topic topic = null;
        for (Topic t : TOPICS) if (t.id().equals(id)) topic = t;
        if (topic == null || (topic.op() && !op)) {
            out.append(Component.literal("[Call AI] コマンドの一覧です。見たいものをクリックしてください。").withStyle(ChatFormatting.GOLD));
            for (Topic t : TOPICS) {
                if (t.op() && !op) continue;
                out.append(Component.literal("\n "));
                out.append(click("/ai help " + t.id(), "/ai help " + t.id()));
                out.append(Component.literal(" … " + t.title() + (t.op() ? "（OP）" : "")).withStyle(ChatFormatting.GRAY));
            }
            out.append(Component.literal("\nよく使うもの: ").withStyle(ChatFormatting.GRAY));
            out.append(click("/tell @ai ", "/tell @ai "));
            out.append(Component.literal("  "));
            out.append(click("/ai reset", "/ai reset"));
            out.append(Component.literal("  "));
            out.append(click("/ai key", "/ai key"));
        } else {
            out.append(Component.literal("[Call AI] " + topic.title() + "（クリックすると入力欄に入ります）").withStyle(ChatFormatting.GOLD));
            for (Line line : topic.lines()) {
                if (line.desc().startsWith("【OP】") && !op) continue;
                out.append(Component.literal("\n "));
                out.append(click(line.cmd(), fill(line.cmd())));
                out.append(Component.literal(" … " + line.desc()).withStyle(ChatFormatting.GRAY));
            }
            out.append(Component.literal("\n"));
            out.append(click("← 一覧に戻る", "/ai help"));
        }
        src.sendSuccess(() -> out, false);
        return 1;
    }

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        LiteralArgumentBuilder<CommandSourceStack> help = Commands.literal("help").executes(ctx -> show(ctx.getSource(), ""));
        for (Topic t : TOPICS) {
            LiteralArgumentBuilder<CommandSourceStack> node = Commands.literal(t.id()).executes(ctx -> show(ctx.getSource(), t.id()));
            if (t.op()) node = node.requires(s -> s.hasPermission(2));
            help = help.then(node);
        }
        return help;
    }
}
