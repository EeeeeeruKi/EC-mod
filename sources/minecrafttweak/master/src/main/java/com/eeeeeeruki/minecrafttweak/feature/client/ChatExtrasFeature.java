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
 * チャットの追加機能。
 * - チャットを右クリックするとメニュー（コピー・ペースト・削除・その人のメッセージをすべて削除・返信）。
 * - 送られたチャットをドラッグで選んで、Ctrl+C かメニューでコピー。
 * - チャットの URL をクリックすると、バニラの「リンクを開きますか？」の画面を出す。
 * - 文の途中のコマンド（/give ...）を緑にしてクリックでコピー。間違っていれば赤くして、マウスを乗せるとバニラのエラーを出す。
 * - **太字**・*斜体*・行の頭の「-# 」（小さめの補足。灰色）。
 * - Call AI が入っていれば、AI への指示（マークダウンの書き方）を書きかえられる。
 *
 * 削除はサーバーにもこの機能が要る（サーバーが本当に消してよいかを確かめて、全員に知らせる）。
 * 今は NeoForge 1.21.1 だけ（beta）。ほかの版では「この版では使えません」になる。
 */
public class ChatExtrasFeature extends Feature {
    public static ChatExtrasFeature INSTANCE;
    public ModConfigSpec.BooleanValue menu;
    public ModConfigSpec.BooleanValue select;
    public ModConfigSpec.BooleanValue links;
    public ModConfigSpec.BooleanValue commands;
    public ModConfigSpec.BooleanValue markdown;
    public ModConfigSpec.ConfigValue<String> aiPrompt;

    public static final String DEFAULT_AI_PROMPT =
            "- 強調したい言葉は **太字** や *斜体* にしてよい。補足は行の頭に「-# 」を付けると小さめの灰色の文字になる。見出し（#）や箇条書きは使わない。";

    public ChatExtrasFeature() {
        super("chat_extras", FeatureCategory.CLIENT,
                "Chat extras: right-click menu (copy, paste, delete), drag to select and copy chat, clickable links, highlighted commands, **bold** / *italic* / -# subtext.");
        INSTANCE = this;
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.SERVER; // 削除はサーバーとプレイヤーの両方に要る
    }

    /** サーバーの設定に合わせる（削除の許可はサーバーが決める）。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public boolean available() {
//#if CHATX
        return true;
//#else
        return false;
//#endif
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        menu = boolOption(builder, "menu", "Right-click chat to open a menu (copy, paste, delete).", true);
        select = boolOption(builder, "select", "Drag over chat messages to select them, and copy with Ctrl+C.", true);
        links = boolOption(builder, "links", "Make URLs in chat clickable (Minecraft asks before opening them).", true);
        commands = boolOption(builder, "commands", "Show commands written in the middle of a chat message in green (red when invalid); click to copy.", true);
        markdown = boolOption(builder, "markdown", "Use **bold**, *italic* and -# (small gray note) in chat.", true);
        aiPrompt = stringOption(builder, "ai_prompt", "Call AI: instruction about formatting that replaces the 'no markdown' line of the AI prompt.", DEFAULT_AI_PROMPT);
        onlyShowWhen(ChatExtrasFeature::callAiLoaded);
    }

    private static Boolean callAi;

    public static boolean callAiLoaded() {
        if (callAi == null) {
//#if NEOFORGE
            callAi = net.neoforged.fml.ModList.get().isLoaded("callai");
//#elif FORGELIKE
            callAi = net.minecraftforge.fml.ModList.get().isLoaded("callai");
//#else
            callAi = false;
//#endif
        }
        return callAi;
    }

    /** この機能がいま動くか。 */
    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabled();
    }

    /** 詳細設定のオン/オフ（機能がオフなら false）。 */
    public static boolean option(ModConfigSpec.BooleanValue value) {
        if (!on() || value == null) {
            return false;
        }
        try {
            return value.get();
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void registerClient(IEventBus modBus) {
//#if CHATX
        com.eeeeeeruki.minecrafttweak.chat.ChatExtras.init();
//#endif
    }
}
