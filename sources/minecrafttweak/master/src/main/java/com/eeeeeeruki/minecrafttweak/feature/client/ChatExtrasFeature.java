package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.core.HostSettings;
import com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * チャットの追加機能。前は別だった「チャットの画像」と「チャットのファイル添付」も、ここに入っている。
 *
 * 全部の版:
 * - チャット欄のいちばん左の「＋」ボタンで、画像ファイル・画像のリンク・zip などのファイルを送れる。画像（GIFも）はチャットの中に表示する。
 * - ファイルを受け取る人は、チャットの「[ファイル]」を押して、確認してから保存する。勝手に保存したり開いたりはしない。
 * - 送る画像やファイルは、サーバー（このmodが入っていて、この機能がオン）を通る。
 *
 * MC 1.19.2〜1.21.8 と、Fabric の 26.4 以降だけ（CHATX。ほかの版では詳細設定に出さない）:
 * - チャットを右クリックするとメニュー（コピー・ペースト・削除・その人のメッセージをすべて削除・返信）。
 * - 送られたチャットをドラッグで選んで、Ctrl+C かメニューでコピー。
 * - チャットの URL をクリックすると、バニラの「リンクを開きますか？」の画面を出す。
 * - 文の途中のコマンド（/give ...）を緑にしてクリックでコピー。間違っていれば赤くして、マウスを乗せるとバニラのエラーを出す。
 * - **太字**・*斜体*・行の頭の「-# 」（小さめの補足。灰色）。
 * - Call AI が入っていれば、AI への指示（マークダウンの書き方）を書きかえられる。
 */
public class ChatExtrasFeature extends Feature {
    public static ChatExtrasFeature INSTANCE;
    public ModConfigSpec.BooleanValue menu;
    public ModConfigSpec.BooleanValue select;
    public ModConfigSpec.BooleanValue links;
    public ModConfigSpec.BooleanValue commands;
    public ModConfigSpec.BooleanValue markdown;
    public ModConfigSpec.ConfigValue<String> aiPrompt;
    public ModConfigSpec.BooleanValue images;
    public ModConfigSpec.IntValue maxHeight;
    public ModConfigSpec.IntValue maxUploadKb;
    public ModConfigSpec.BooleanValue loadLinks;
    public ModConfigSpec.BooleanValue compress;
    public ModConfigSpec.IntValue compressKb;
    public ModConfigSpec.BooleanValue files;
    public ModConfigSpec.IntValue maxFileKb;
    public ModConfigSpec.BooleanValue scan;
    public ModConfigSpec.ConfigValue<String> folder;

    /** 右クリックのメニューなどがある版（CHATX）か。 */
    public static boolean extrasAvailable() {
//#if CHATX
        return true;
//#else
        return false;
//#endif
    }

    public static final String DEFAULT_AI_PROMPT =
            "- 強調したい言葉は **太字** や *斜体* にしてよい。補足は行の頭に「-# 」を付けると小さめの灰色の文字になる。見出し（#）や箇条書きは使わない。";

    public ChatExtrasFeature() {
        super("chat_extras", FeatureCategory.CLIENT,
                "Chat extras: send images and files with the + button. MC 1.19.2-1.21.8 and Fabric 26.4+ also have a right-click menu, drag to copy, clickable links and **bold** / *italic* / -# subtext.");
        INSTANCE = this;
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.SERVER; // 画像・ファイル・削除は、サーバーとプレイヤーの両方に要る
    }

    /** サーバーの設定に合わせる（画像・ファイル・削除の許可はサーバーが決める）。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    /** 設定の順番が番号（20a, 20b…）になるので、足すときは下に足す。 */
    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        menu = boolOption(builder, "menu", "1.19.2-1.21.8, Fabric 26.4+: right-click chat to open a menu (copy, paste, delete).", true);
        extrasOnly();
        select = boolOption(builder, "select", "1.19.2-1.21.8, Fabric 26.4+: drag over chat messages to select them, and copy with Ctrl+C.", true);
        extrasOnly();
        links = boolOption(builder, "links", "1.19.2-1.21.8, Fabric 26.4+: make URLs in chat clickable (Minecraft asks before opening them).", true);
        extrasOnly();
        commands = boolOption(builder, "commands", "1.19.2-1.21.8, Fabric 26.4+: show commands written in the middle of a chat message in green (red when invalid); click to copy.", true);
        extrasOnly();
        markdown = boolOption(builder, "markdown", "1.19.2-1.21.8, Fabric 26.4+: use **bold**, *italic* and -# (small gray note) in chat.", true);
        extrasOnly();
        aiPrompt = stringOption(builder, "ai_prompt", "1.19.2-1.21.8, Fabric 26.4+, Call AI: instruction about formatting that replaces the 'no markdown' line of the AI prompt.", DEFAULT_AI_PROMPT);
        onlyShowWhen(ChatExtrasFeature::callAiLoaded);
        extrasOnly();

        images = boolOption(builder, "images", "Send images and GIFs with the + button and show them in chat.", true);
        showFirst();
        maxHeight = intOption(builder, "max_height", "Largest height of an image in chat (GUI pixels).", 60, 20, 240);
        maxUploadKb = intOption(builder, "max_upload_kb", "Largest image file that can be sent (KB). The server uses its own value too.", 1024, 64, 4096);
        loadLinks = boolOption(builder, "load_links", "Show a \"Show image\" button for image links in chat (.png .jpg .jpeg .gif .bmp). The image is loaded only when clicked.", true);
        compress = boolOption(builder, "compress", "Compress images larger than compress_kb before sending them. Animated GIFs are not changed.", false);
        compressKb = intOption(builder, "compress_kb", "Images larger than this (KB) are compressed to fit in it.", 512, 32, 4096);

        files = boolOption(builder, "files", "Send files such as zip with the + button. Receivers click the name, confirm and save it.", true);
        showFirst();
        maxFileKb = intOption(builder, "max_file_kb", "Largest file that can be sent (KB). The server uses its own value too.", 2048, 64, com.eeeeeeruki.minecrafttweak.server.ChatFileFormat.MAX_KB);
        presetOption(2048, 8192, 65536, 262144, 1048576, 2097152, 4194304); // 2MB 〜 4GB
        scan = boolOption(builder, "scan", "Check saved files with Windows Defender.", true);
        localOption();
        folder = folderOption(builder, "folder", "Folder to save received files in. Empty: minecrafttweak-downloads in the game folder.");
        deviceOption(); // 設定コードで保存先を変えられないようにする
    }

    /** 直前の設定は、右クリックのメニューなどがある版だけのもの。ほかの版では画面や一覧に出さない。 */
    private void extrasOnly() {
        if (!extrasAvailable()) {
            absentOption();
        }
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
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    /** 画像を送る・表示するか。 */
    public static boolean imagesOn() {
        return on() && INSTANCE.current("images", INSTANCE.images);
    }

    /** ファイルを添付できるか。 */
    public static boolean filesOn() {
        return on() && INSTANCE.current("files", INSTANCE.files);
    }

    /** 右クリックのメニューなどの詳細設定のオン/オフ（機能がオフなら false）。 */
    public static boolean option(ModConfigSpec.BooleanValue value) {
        if (!extrasAvailable() || !on() || value == null) {
            return false;
        }
        ChatExtrasFeature f = INSTANCE;
        String optionId = value == f.menu ? "menu" : value == f.select ? "select" : value == f.links ? "links"
                : value == f.commands ? "commands" : "markdown";
        return f.current(optionId, value);
    }

    /** いま使うオン/オフ。ほかの人のサーバーでホストの設定に合わせている間は、ホストの値。 */
    private boolean current(String optionId, ModConfigSpec.BooleanValue value) {
        if (followingHost()) {
            String host = HostSettings.text(id(), optionId);
            if (host != null) {
                return "t".equals(host);
            }
        }
        try {
            return value.get();
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void register(IEventBus modBus) {
        ChatImageNetwork.register(modBus);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.ChatImages.register();
//#if CHATX
        com.eeeeeeruki.minecrafttweak.chat.ChatExtras.init();
//#endif
    }
}
