package com.eeeeeeruki.callai;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * サーバー設定（ワールドの serverconfig/callai-server.toml に保存されます）
 */
public final class GeminiConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.ConfigValue<String> API_KEY;
    public static final ForgeConfigSpec.ConfigValue<String> MODEL;
    public static final ForgeConfigSpec.ConfigValue<String> BOT_NAME;
    public static final ForgeConfigSpec.ConfigValue<String> SYSTEM_PROMPT;
    public static final ForgeConfigSpec.IntValue HISTORY_TURNS;
    public static final ForgeConfigSpec.IntValue COOLDOWN_TELL;
    public static final ForgeConfigSpec.IntValue COOLDOWN_CHAT;
    public static final ForgeConfigSpec.IntValue COOLDOWN_CONSOLE;
    public static final ForgeConfigSpec.IntValue DAILY_LIMIT;
    public static final ForgeConfigSpec.IntValue MAX_REPLY_CHARS;
    public static final ForgeConfigSpec.IntValue TIMEOUT_SECONDS;
    public static final ForgeConfigSpec.ConfigValue<String> THINKING_LEVEL;
    public static final ForgeConfigSpec.IntValue CHAT_IMAGE_MINUTES;

    public static final ForgeConfigSpec.ConfigValue<String> PROVIDER;
    public static final ForgeConfigSpec.ConfigValue<String> LITE_MODE;
    public static final ForgeConfigSpec.ConfigValue<String> CLAUDE_API_KEY;
    public static final ForgeConfigSpec.ConfigValue<String> CLAUDE_MODEL;

    /** v2.11.0 からの最初のAIへの指示（変わらない部分。キャッシュが効きやすいように、毎回変わることは入れない） */
    public static final String DEFAULT_SYSTEM_PROMPT =
            "【あなた】\n"
            + "あなたはMinecraftのサーバーにいるAIアシスタント「{bot}」です。プレイヤーの質問に答えたり、遊びを手伝ったりします。\n"
            + "今あなたはプレイヤー「{player}」から /tell でささやかれています。\n"
            + "\n【返事の書き方】\n"
            + "- Minecraftのチャットで読むので、返事は短く（3文くらいまで）する。\n"
            + "- マークダウン（**や#や箇条書き）は使わず、普通の文章で書く。\n"
            + "- 相手と同じ言語で返事する。\n"
            + "- わからないことや自信がないことは、作らずに「わからない」と言うか、調べてから答える。\n"
            + "- うしろの【いまのゲームの様子】は、聞かれた時や役に立つ時だけ使う。聞かれていないのに座標や体力を言わない。\n"
            + "- うしろの【あなたの記憶】に、話し方や書き方の決まりがあれば、聞かれなくても毎回必ず守る。上の書き方と違う時は、記憶の決まりを優先する。";

    /** v26.12.29.2 までの最初のAIへの指示（これのままなら、新しいものに入れかえる） */
    private static final String V211_DEFAULT_SYSTEM_PROMPT =
            "【あなた】\n"
            + "あなたはMinecraftのサーバーにいるAIアシスタント「{bot}」です。プレイヤーの質問に答えたり、遊びを手伝ったりします。\n"
            + "今あなたはプレイヤー「{player}」から /tell でささやかれています。\n"
            + "\n【返事の書き方】\n"
            + "- Minecraftのチャットで読むので、返事は短く（3文くらいまで）する。\n"
            + "- マークダウン（**や#や箇条書き）は使わず、普通の文章で書く。\n"
            + "- 相手と同じ言語で返事する。\n"
            + "- わからないことや自信がないことは、作らずに「わからない」と言うか、調べてから答える。\n"
            + "- うしろの【あなたの記憶】【いまのゲームの様子】は、聞かれた時や役に立つ時だけ使う。聞かれていないのに座標や体力を言わない。";

    /** v2.10 までの最初のAIへの指示（これのままなら、新しいものに入れかえる） */
    private static final String OLD_DEFAULT_SYSTEM_PROMPT = "あなたはMinecraftのサーバーにいるAIアシスタント「{bot}」です。"
            + "今あなたはプレイヤー「{player}」から /tell でささやかれています。"
            + "Minecraftのチャットで読むので、返事は短く（3文くらいまで）してください。"
            + "マークダウン（**や#や箇条書き）は使わず、普通の文章で書いてください。"
            + "相手と同じ言語で返事してください。";
    public static final ForgeConfigSpec.ConfigValue<String> SUB_PROVIDER;
    public static final ForgeConfigSpec.ConfigValue<String> SUB_MODEL;
    public static final ForgeConfigSpec.ConfigValue<String> SUB_URL;
    public static final ForgeConfigSpec.ConfigValue<String> SUB_API_KEY;
    public static final ForgeConfigSpec.BooleanValue SEARCH_ENABLED;
    public static final ForgeConfigSpec.ConfigValue<String> TAVILY_API_KEY;
    public static final ForgeConfigSpec.IntValue SEARCH_MAX_RESULTS;
    public static final ForgeConfigSpec.IntValue SEARCH_MAX_PER_MESSAGE;
    public static final ForgeConfigSpec.ConfigValue<String> SEARCH_FREQUENCY;
    public static final ForgeConfigSpec.ConfigValue<String> ADVISOR_MODEL;
    public static final ForgeConfigSpec.IntValue ADVISOR_MAX_USES;
    public static final ForgeConfigSpec.IntValue ADVISOR_MAX_TOKENS;
    public static final ForgeConfigSpec.BooleanValue COMPACT_ENABLED;
    public static final ForgeConfigSpec.IntValue COMPACT_THRESHOLD;
    public static final ForgeConfigSpec.ConfigValue<String> COMPACT_MODEL;
    public static final ForgeConfigSpec.ConfigValue<String> COMPACT_SYSTEM;
    public static final ForgeConfigSpec.ConfigValue<String> COMPACT_PROMPT;
    public static final ForgeConfigSpec.ConfigValue<String> OPENAI_BASE_URL;
    public static final ForgeConfigSpec.ConfigValue<String> OPENAI_MODEL;
    public static final ForgeConfigSpec.ConfigValue<String> OPENAI_API_KEY;

    public static final ForgeConfigSpec.ConfigValue<String> REACT_ADV_MODE;
    public static final ForgeConfigSpec.ConfigValue<String> REACT_ADV_SCOPE;
    public static final ForgeConfigSpec.ConfigValue<String> REACT_DEATH_MODE;
    public static final ForgeConfigSpec.ConfigValue<String> REACT_OUTPUT;
    public static final ForgeConfigSpec.IntValue REACT_CHANCE;
    public static final ForgeConfigSpec.IntValue REACT_COOLDOWN;

    public static final ForgeConfigSpec.BooleanValue MEMORY_AUTO;

    public static final ForgeConfigSpec.ConfigValue<String> COMMAND_MODE;
    public static final ForgeConfigSpec.IntValue COMMAND_MAX_LEVEL;
    public static final ForgeConfigSpec.IntValue MAX_COMMANDS;
    public static final ForgeConfigSpec.ConfigValue<String> BLOCKED_COMMANDS;
    public static final ForgeConfigSpec.BooleanValue CONSOLE_UNLIMITED;
    public static final ForgeConfigSpec.ConfigValue<String> CONSOLE_LANGUAGE;
    public static final ForgeConfigSpec.ConfigValue<String> CONFIRM_MODE;
    public static final ForgeConfigSpec.IntValue CONFIRM_TIMEOUT;
    public static final ForgeConfigSpec.BooleanValue USAGE_SHOW;
    public static final ForgeConfigSpec.BooleanValue SAVE_TOKENS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("gemini");

        API_KEY = b.comment("Gemini APIのキーです。自分でキーを設定していない人が使うデフォルトのキーです。ゲーム内で /ai key server gemini <キー> でも設定できます。")
                .define("apiKey", "");
        MODEL = b.comment("使うモデル名です（例: gemini-flash-latest）。provider が gemini のときに使います。/ai model <名前> でも変えられます。")
                .define("model", "gemini-flash-latest");
        BOT_NAME = b.comment("ささやきに表示される名前です。")
                .define("botName", "AI");
        SYSTEM_PROMPT = b.comment("AIへの指示です。{player} は話しかけたプレイヤーの名前、{bot} は botName に置き換わります。")
                .define("systemPrompt",
                        DEFAULT_SYSTEM_PROMPT);
        HISTORY_TURNS = b.comment("プレイヤーごとに覚えておく会話の往復数です。0にすると毎回1回きりの返事になります。")
                .defineInRange("historyTurns", 10, 0, 50);
        MAX_REPLY_CHARS = b.comment("返事の最大文字数です。これより長いと切り詰めます。")
                .defineInRange("maxReplyChars", 600, 50, 4000);
        TIMEOUT_SECONDS = b.comment("AIの返事を待つ最大秒数です。考える時間が長いモデルは長めにしてください。/ai timeout <秒> でも変えられます。")
                .defineInRange("replyTimeoutSeconds", 120, 5, 600);
        THINKING_LEVEL = b.comment("AIが返事の前に考える量です（default / minimal / low / medium / high）。少ないほど速く返事が来ます。default はモデルにおまかせです。対応していないモデルでは自動で default になります。/ai thinking <量> でも変えられます。")
                .define("thinkingLevel", "low");
        CHAT_IMAGE_MINUTES = b.comment("チャットに貼られた画像（minEcraft twEEk の画像と画像のリンク）を、何分前のものまでAIに見せるかです。0にすると見せません。/ai chatimages <分> でも変えられます。")
                .defineInRange("chatImageMinutes", 5, 0, 60);

        b.pop();
        b.push("provider");

        PROVIDER = b.comment("つなぐ先です。gemini = Google の Gemini API、openai = OpenAI互換のAPI（OpenAI・Ollama・LM Studio・llama.cpp など）、claude = Claude（Anthropic）の Messages API（プロンプトキャッシングを使います）。/ai provider <gemini|openai|claude> でも変えられます。")
                .define("type", "gemini");
        OPENAI_BASE_URL = b.comment("OpenAI互換APIのURLです。/chat/completions の手前まで書きます（例: http://localhost:11434/v1 、https://api.openai.com/v1）。/ai openai url <URL> でも変えられます。")
                .define("openaiBaseUrl", "http://localhost:11434/v1");
        OPENAI_MODEL = b.comment("OpenAI互換APIで使うモデル名です（例: qwen3:4b 、gpt-4o-mini）。/ai model <名前> でも変えられます。")
                .define("openaiModel", "");
        OPENAI_API_KEY = b.comment("OpenAI互換APIのキーです。いらないサーバー（Ollama など）なら空のままで大丈夫です。プレイヤーが /ai key set で設定したGeminiのキーは、OpenAI互換のサーバーには送りません。/ai key server openai <キー> でも設定できます。")
                .define("openaiApiKey", "");
        CLAUDE_API_KEY = b.comment("Claude（Anthropic）のAPIキーです。provider が claude の時に使います。プロンプトキャッシングで、同じ部分を何度も送る分が安くなります。/ai key server claude <キー> でも設定できます（暗号化して保存されます）。")
                .define("claudeApiKey", "");
        CLAUDE_MODEL = b.comment("Claude で使うモデル名です（例: claude-haiku-5-5 、claude-haiku-4-5 、claude-sonnet-5-5）。/ai model <名前> でも変えられます。")
                .define("claudeModel", "claude-haiku-5-5");
        LITE_MODE = b.comment("かんたんモードです。小さいモデル（ローカルの軽いLLMなど）でも分かるように、AIへの説明を短くして、ツールを使わずに動かします。auto = OpenAI互換APIのときだけ、on = いつも、off = 使わない。/ai lite <auto|on|off> でも変えられます。")
                .define("liteMode", "auto");

        b.pop();
        b.push("cooldown");

        COOLDOWN_TELL = b.comment("/tell @ai で同じプレイヤーが次に話しかけられるまでの秒数です。クールダウン中は「クールダウン中です。」とささやき返します。/ai cooldown tell <秒> でも変えられます。")
                .defineInRange("tellSeconds", 10, 0, 3600);
        COOLDOWN_CHAT = b.comment("チャットの @ai（Mention Mod）で同じプレイヤーが次に話しかけられるまでの秒数です。クールダウン中に話しかけられても、AIは何も返しません。/ai cooldown chat <秒> でも変えられます。")
                .defineInRange("chatSeconds", 5, 0, 3600);
        COOLDOWN_CONSOLE = b.comment("コンソール・コマンドブロック・ファンクションから /tell @ai した時に、次に話しかけられるまでの秒数です（呼んだところごと）。クールダウン中は何も返しません。/ai cooldown console <秒> でも変えられます。")
                .defineInRange("consoleSeconds", 0, 0, 3600);
        DAILY_LIMIT = b.comment("1人が1日にAIに話しかけられる回数の上限です（APIの使いすぎを防ぎます）。0 にすると上限なしです。自分のAPIキーを使っている人とコンソールは数えません。/ai daily <回数> でも変えられます。")
                .defineInRange("dailyMessages", 200, 0, 100000);

        b.pop();
        b.push("reactions");

        REACT_ADV_MODE = b.comment("プレイヤーが進捗を達成した時のAIの反応です。off = 反応しない、praise = 褒める、tease = 煽る、mixed = 褒めたり煽ったり。/ai react advancement <off|praise|tease|mixed> でも変えられます。")
                .define("advancement", "mixed");
        REACT_ADV_SCOPE = b.comment("反応する進捗の種類です。task = すべての進捗、goal = 目標と挑戦、challenge = 挑戦だけ。/ai react advancement scope <challenge|goal|task> でも変えられます。")
                .define("advancementTypes", "task");
        REACT_DEATH_MODE = b.comment("プレイヤーが死んだ時のAIの反応です。off = 反応しない、tease = 煽る、comfort = 慰める、mixed = 煽ったり慰めたり。/ai react death <off|tease|comfort|mixed> でも変えられます。")
                .define("death", "mixed");
        REACT_OUTPUT = b.comment("反応の出し方です。chat = チャットで全員に見える、whisper = その人にだけささやく。/ai react output <chat|whisper> でも変えられます。")
                .define("output", "chat");
        REACT_CHANCE = b.comment("反応する確率（%）です。/ai react chance <0〜100> でも変えられます。")
                .defineInRange("chance", 100, 0, 100);
        REACT_COOLDOWN = b.comment("同じプレイヤーに次に反応するまでの秒数です（APIの使いすぎを防ぎます）。/ai react cooldown <秒> でも変えられます。")
                .defineInRange("cooldownSeconds", 10, 0, 3600);

        b.pop();
        b.push("memory");

        MEMORY_AUTO = b.comment("AIが話の中で、自分から物を覚えるかどうかです。小さいモデルで変なことを覚える時は false にしてください（/ai memory add で覚えさせたことは、false でも思い出します）。/ai memory auto <true|false> でも変えられます。")
                .define("autoRemember", true);

        b.pop();
        b.push("sub");

        SUB_PROVIDER = b.comment("サブのモデルのつなぐ先です。none = 使わない、gemini、openai（OpenAI互換API）、claude。サブのモデルは、進捗や死んだ時の反応に使い、メインのモデルが動かなかった時の代わりにもなります。/ai sub provider <none|gemini|openai|claude> でも変えられます。")
                .define("provider", "none");
        SUB_MODEL = b.comment("サブのモデル名です（例: gemini-flash-lite-latest 、claude-haiku-4-5）。/ai sub model <名前> でも変えられます。")
                .define("model", "");
        SUB_URL = b.comment("サブを openai にした時のURLです。空ならメインの OpenAI互換APIのURLを使います。/ai sub url <URL> でも変えられます。")
                .define("openaiBaseUrl", "");
        SUB_API_KEY = b.comment("サブのモデルのAPIキーです。空なら、openai はメインの OpenAI互換APIのキー、gemini は話しかけた人のキー（無ければデフォルトのキー）を使います。/ai key server sub <キー> でも設定できます。")
                .define("apiKey", "");

        b.pop();
        b.push("search");

        SEARCH_ENABLED = b.comment("AIがWebを検索して答えられるようにするかどうかです（Tavily のAPIキーが要ります）。/ai search <on|off> でも変えられます。")
                .define("enabled", true);
        TAVILY_API_KEY = b.comment("Tavily（https://www.tavily.com）のAPIキーです（tvly- から始まります）。空なら検索は使いません。/ai key server search <キー> でも設定できます。")
                .define("tavilyApiKey", "");
        SEARCH_MAX_RESULTS = b.comment("1回の検索でAIに渡す結果の数です。/ai search results <数> でも変えられます。")
                .defineInRange("maxResults", 5, 1, 10);
        SEARCH_MAX_PER_MESSAGE = b.comment("1回の話しかけで検索できる回数です。検索するたびに Tavily のクレジットを使います。/ai search limit <数> でも変えられます。")
                .defineInRange("maxPerMessage", 5, 0, 10);
        SEARCH_FREQUENCY = b.comment("AIが検索する頻度です。low = 最新のことだけ、normal = 知らないことも、high = 少しでも自信がなければ調べる。/ai search frequency <low|normal|high> でも変えられます。")
                .define("frequency", "high");

        b.pop();
        b.push("advisor");

        ADVISOR_MODEL = b.comment("アドバイザー（相談役）のモデルです。off = 使わない。つなぐ先が claude の時だけ使えます。"
                + "AIが難しい頼みごとの途中で、ここに書いたもっと賢いモデル（例: claude-opus-5-5、claude-sonnet-5-5）に相談します。"
                + "相談した分は、そのモデルの料金がかかります。/ai advisor <モデル名|off> でも変えられます。")
                .define("model", "off");
        ADVISOR_MAX_USES = b.comment("1回の話しかけで、AIがアドバイザーに相談できる回数です。/ai advisor limit <数> でも変えられます。")
                .defineInRange("maxUses", 1, 1, 10);
        ADVISOR_MAX_TOKENS = b.comment("1回の相談で、アドバイザーが書ける量（考える分も入れたトークン数）の上限です。1024以上。/ai advisor tokens <数> でも変えられます。")
                .defineInRange("maxTokens", 2048, 1024, 32000);

        b.pop();
        b.push("compact");

        COMPACT_ENABLED = b.comment("会話が長くなったら、古い会話を要約して短くします。/ai compact on|off でも変えられます。")
                .define("enabled", true);
        COMPACT_THRESHOLD = b.comment("AIに送る量（入力のトークン数）がこれを超えたら要約します。"
                + "Claude の時は API の純正の機能で要約します（5万より小さくしても、Claude では5万になります）。/ai compact threshold <数> でも変えられます。")
                .defineInRange("threshold", 85000, 10000, 2000000);
        COMPACT_MODEL = b.comment("Gemini・OpenAI互換の時に要約を書くモデルです（つなぐ先はメインと同じ）。空ならメインのモデルです。"
                + "手動の /ai compact では Claude の時もこのモデルを使います。/ai compact model <名前|default> でも変えられます。")
                .define("model", "");
        COMPACT_SYSTEM = b.comment("要約を書くモデルへのシステムプロンプトです（Gemini・OpenAI互換の時と、手動の /ai compact の時）。空なら最初の文章を使います。/ai compact system <文章|default> でも変えられます。")
                .define("systemPrompt", Compact.DEFAULT_SYSTEM);
        COMPACT_PROMPT = b.comment("要約の指示です。Claude の純正の機能では、この文章がそのまま要約の指示（instructions）になります。"
                + "ツールを呼ばないように、という一文は消さないでください（消すと要約に失敗することがあります）。/ai compact prompt <文章|default> でも変えられます。")
                .define("prompt", Compact.DEFAULT_PROMPT);

        b.pop();
        b.push("commands");

        COMMAND_MODE = b.comment("AIがコマンドを実行できる場面です。all = /tell @ai・チャットの @ai・/ai do のどれでも、do = /ai do のときだけ、off = 実行しません。/ai commands mode <all|do|off> でも変えられます。")
                .define("mode", "all");
        COMMAND_MAX_LEVEL = b.comment("AIがコマンドを実行するときの権限レベルの上限です（0〜4）。実際の権限は「話しかけた人の権限」とこの上限の低い方になるので、OPでない人がAIを使ってOPのコマンドを実行することはできません。/ai commands level <0〜4> でも変えられます。")
                .defineInRange("maxPermissionLevel", 2, 0, 4);
        MAX_COMMANDS = b.comment("1回の話しかけでAIが実行できるコマンドの最大数です。")
                .defineInRange("maxCommandsPerMessage", 8, 1, 50);
        BLOCKED_COMMANDS = b.comment("AIに実行させないコマンドの名前です（カンマ区切り）。execute ... run の中に書かれていても止めます。/ai commands block <名前> と unblock <名前> でも変えられます。")
                .define("blockedCommands", CommandRunner.DEFAULT_BLOCKED);

        b.pop();
        b.push("console");

        CONSOLE_UNLIMITED = b.comment("サーバーのコンソール（と RCON）から話しかけた時に、AIのコマンドを制限しないかどうかです。"
                + "true = 制限なし（権限レベル4。禁止リスト・権限の上限・1回の個数の上限を使いません）、false = プレイヤーと同じ制限を使います。"
                + "commands の mode が off の時は、どちらでも実行しません。コンソールの /ai console limits <on|off> でも変えられます。")
                .define("unlimitedCommands", true);
        CONSOLE_LANGUAGE = b.comment("コンソールに出す文の言語です。auto = 日本語を表示できれば日本語・できなければ英語、ja = 日本語、en = 英語。"
                + "コンソールで文字化けする時は en にしてください。/ai console language <auto|ja|en> でも変えられます。")
                .define("language", "auto");

        b.pop();
        b.push("confirm");

        CONFIRM_MODE = b.comment("AIがコマンドを実行する前に、別のAIに「ほかの人に危なそうか」を聞くかどうかです。危なそうなら、話しかけた本人が認証するまで実行しません。"
                + "sub = サブのモデル（無ければメインのモデル）に、名前とMinecraftということだけを伝えて聞く、advisor = Claude のアドバイザーのモデルに、頼まれたことも伝えて聞く（使えない時は sub と同じ）、off = 確認しない。"
                + "制限なしのコンソールは確認しません。/ai confirm mode <sub|advisor|off> でも変えられます。")
                .define("mode", "sub");
        CONFIRM_TIMEOUT = b.comment("認証を待つ秒数です。過ぎたら実行しません。/ai confirm timeout <秒> でも変えられます。")
                .defineInRange("timeoutSeconds", 60, 10, 600);

        b.pop();
        b.push("usage");

        USAGE_SHOW = b.comment("AIの返事のいちばん下に、返事までに使った検索の回数・トークン・時間を出すかどうかです。/ai usage <on|off> でも変えられます。")
                .define("show", true);
        SAVE_TOKENS = b.comment("トークンの節約モードです。オンにすると、AIに送る会話を最近の4往復、検索の結果を3件・1回の話しかけで2回まで、実行の記録を2回分に減らし、使えるコマンドの一覧を送りません。/ai save <on|off> でも変えられます。")
                .define("saveTokens", false);

        b.pop();
        SPEC = b.build();
    }

    private GeminiConfig() {}

    /** 設定ファイルに暗号化されずに残っているAPIキーを暗号化します（サーバーが起動した時） */
    public static void encryptKeys() {
        for (var v : java.util.List.of(API_KEY, OPENAI_API_KEY, TAVILY_API_KEY, SUB_API_KEY, CLAUDE_API_KEY)) {
            String s = v.get();
            if (s != null && !s.isBlank() && !Secrets.isEncrypted(s)) {
                v.set(Secrets.enc(s.trim()));
                v.save();
            }
        }
    }

    /** 設定ファイルのAIへの指示が v2.10 までの最初のもののままなら、新しいものに入れかえます */
    public static void upgradeDefaults() {
        if (OLD_DEFAULT_SYSTEM_PROMPT.equals(SYSTEM_PROMPT.get()) || V211_DEFAULT_SYSTEM_PROMPT.equals(SYSTEM_PROMPT.get())) {
            SYSTEM_PROMPT.set(DEFAULT_SYSTEM_PROMPT);
            SYSTEM_PROMPT.save();
        }
    }
}
