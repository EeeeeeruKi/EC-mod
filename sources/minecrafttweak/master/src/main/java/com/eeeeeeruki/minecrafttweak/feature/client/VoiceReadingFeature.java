package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * チャットの読み上げ（自分の画面だけ）。VOICEVOX と、同じ仕組みのソフト（AivisSpeech・COEIROINK など）に
 * チャットの文を送って声を作ってもらい、このmodで再生する。送り先は最初は自分のPC（127.0.0.1）だけ。
 * ほかの人のチャット・自分の発言・システムメッセージ・Call AI の返事を、それぞれオン/オフできる。
 */
public class VoiceReadingFeature extends Feature {
    public static VoiceReadingFeature INSTANCE;
    public ModConfigSpec.BooleanValue webApi;
    public ModConfigSpec.ConfigValue<String> apiKey;
    public ModConfigSpec.BooleanValue fastApi;
    public ModConfigSpec.ConfigValue<String> host;
    public ModConfigSpec.IntValue port;
    public ModConfigSpec.IntValue speaker;
    public ModConfigSpec.IntValue aiSpeaker;
    public ModConfigSpec.BooleanValue voicePerPlayer;
    public ModConfigSpec.ConfigValue<String> voices;
    public ModConfigSpec.BooleanValue others;
    public ModConfigSpec.BooleanValue self;
    public ModConfigSpec.BooleanValue system;
    public ModConfigSpec.BooleanValue callAi;
    public ModConfigSpec.BooleanValue readName;
    public ModConfigSpec.BooleanValue skipLinks;
    public ModConfigSpec.BooleanValue skipCommands;
    public ModConfigSpec.BooleanValue skipSeed;
    public ModConfigSpec.IntValue maxChars;
    public ModConfigSpec.IntValue queue;
    public ModConfigSpec.IntValue volume;
    public ModConfigSpec.IntValue speed;
    public ModConfigSpec.IntValue slowMs;
    public ModConfigSpec.BooleanValue serverEngine;
    public ModConfigSpec.BooleanValue workerEveryone;
    public ModConfigSpec.BooleanValue workerOps;
    public ModConfigSpec.BooleanValue workerWhitelist;
    public ModConfigSpec.BooleanValue workerLottery;

    public VoiceReadingFeature() {
        super("voice_reading", FeatureCategory.CLIENT,
                "Read chat aloud with VOICEVOX or a compatible engine (AivisSpeech, COEIROINK, ...).");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if VOICE
        return true;
//#else
        return false;
//#endif
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        webApi = boolOption(builder, "web_api",
                "Use the web VOICEVOX API (TTS QUEST / su-shiki.com) instead of an engine on your PC. Chat text is sent to that service.", false);
        localOption();
        apiKey = stringOption(builder, "api_key",
                "API key for the web API (from su-shiki.com). Empty: the slow free mode. Not included in settings codes.", "");
        secretOption();
        localOption();
        fastApi = boolOption(builder, "fast_api",
                "With an API key, use the fast web API (su-shiki.com, deprecatedapis.tts.quest v2). It uses many points per message (1500 + 100 per character) but supports speed.", true);
        localOption();
        host = stringOption(builder, "host", "Address of the engine. Keep 127.0.0.1 unless the engine runs on another PC.", "127.0.0.1");
        localOption();
        port = intOption(builder, "port", "Port of the engine. VOICEVOX: 50021, AivisSpeech: 10101, COEIROINK (v1): 50031.", 50021, 1, 65535);
        localOption();
        speaker = intOption(builder, "speaker", "Voice (speaker id) for your own messages and system messages. VOICEVOX 3 = Zundamon.", 3, 0, 1000000000);
        aiSpeaker = intOption(builder, "ai_speaker", "Voice (speaker id) for Call AI replies.", 2, 0, 1000000000);
        localOption();
        voicePerPlayer = boolOption(builder, "voice_per_player", "Give each other player their own voice, picked from the list below by UUID.", true);
        voices = stringOption(builder, "voices", "Voices (speaker ids) for other players, separated by commas.", "3,2,8,13,14,10,11");
        others = boolOption(builder, "others", "Read other players' chat.", true);
        self = boolOption(builder, "self", "Read your own messages.", true);
        system = boolOption(builder, "system", "Read system messages (join, leave, death, ...).", true);
        callAi = boolOption(builder, "call_ai", "Read replies from Call AI.", true);
        localOption();
        readName = boolOption(builder, "read_username", "Read the sender's name first.", false);
        skipLinks = boolOption(builder, "skip_links", "Read links (the same ones Chat extras makes clickable) as \"link skipped\".", true);
        skipSeed = boolOption(builder, "skip_seed", "Read the seed value from /seed as \"skipped\".", true);
        skipCommands = boolOption(builder, "skip_commands", "Read commands (the same ones Chat extras highlights: / after a space, to the end of the line) as \"command skipped\".", true);
        maxChars = intOption(builder, "max_chars", "Longest text to read. Longer text is cut.", 80, 10, 500);
        queue = intOption(builder, "queue", "How many messages may wait. Older ones are skipped when more arrive.", 5, 1, 50);
        localOption();
        volume = intOption(builder, "volume", "Volume (%).", 100, 0, 200);
        localOption();
        speed = intOption(builder, "speed", "Speed (%).", 120, 50, 200);
        serverEngine = boolOption(builder, "server_engine", "Server only: also use an engine (VOICEVOX etc.) running on the server PC (host / port above) as a candidate for generating voices.", false);
        localOption();
        slowMs = intOption(builder, "slow_ms", "On a server: when the player generating the voices takes longer than this (ms, measured on a 20-character test sentence), another player takes over.", 4000, 500, 60000);
        workerEveryone = boolOption(builder, "worker_everyone", "Server: any player may generate the voices for everyone. If off, only the groups below (and the server's engine) may.", true);
        workerOps = boolOption(builder, "worker_ops", "Server: operators may generate the voices for everyone (used when \"worker_everyone\" is off).", false);
        workerWhitelist = boolOption(builder, "worker_whitelist", "Server: whitelisted players may generate the voices for everyone (used when \"worker_everyone\" is off).", false);
        workerLottery = boolOption(builder, "worker_lottery", "Server: pick who generates the voices at random (among those who are not slow) instead of the fastest one. Whoever is picked keeps the job until they leave or get slow.", false);
    }

    /** 読み上げの設定はサーバーが決める（サーバーにこのMODがあれば、入った人はサーバーの設定に合わせる）。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.SERVER;
    }

    @Override
    public void register(IEventBus modBus) {
//#if VOICE
        com.eeeeeeruki.minecrafttweak.network.VoiceNetwork.register(modBus);
//#endif
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabled();
    }

    @Override
    public void registerClient(IEventBus modBus) {
//#if VOICE
        com.eeeeeeruki.minecrafttweak.client.voice.VoiceReader.init(this);
//#endif
    }
}
