package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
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
 * チャットの画像。チャット欄のいちばん左に「＋」ボタンを足して、画像ファイルかリンクを添付して送れる。
 * 画像（GIFも）はチャットの中に表示する。
 *
 * - リンク: ふつうのチャットとして送る。このmodを入れている人の画面で、リンク先の画像を読み込んで表示する。
 * - ファイル: サーバー（このmodが入っていて、この機能がオン）に送り、サーバーが「[画像]」付きのメッセージを全員に流す。
 *   画像そのものは、見る人が必要になったときにサーバーからもらう。
 */
public class ChatImageFeature extends Feature {
    public static ChatImageFeature INSTANCE;
    public ModConfigSpec.IntValue maxHeight;
    public ModConfigSpec.IntValue maxUploadKb;
    public ModConfigSpec.BooleanValue loadLinks;
    public ModConfigSpec.BooleanValue compress;
    public ModConfigSpec.IntValue compressKb;

    public ChatImageFeature() {
        super("chat_images", FeatureCategory.CLIENT,
                "Shows images and GIFs in chat. A + button on the left of the chat box attaches an image file or link.");
        INSTANCE = this;
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.SERVER; // 画像はサーバーを通して届くので、サーバーにも要る
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        maxHeight = intOption(builder, "max_height", "Largest height of an image in chat (GUI pixels).", 60, 20, 240);
        maxUploadKb = intOption(builder, "max_upload_kb", "Largest image file that can be sent (KB). The server uses its own value too.", 1024, 64, 4096);
        loadLinks = boolOption(builder, "load_links", "Show a \"Show image\" button for image links in chat (.png .jpg .jpeg .gif .bmp). The image is loaded only when clicked.", true);
        compress = boolOption(builder, "compress", "Compress images larger than compress_kb before sending them. Animated GIFs are not changed.", false);
        compressKb = intOption(builder, "compress_kb", "Images larger than this (KB) are compressed to fit in it.", 512, 32, 4096);
    }

    @Override
    public void register(IEventBus modBus) {
        ChatImageNetwork.register(modBus);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.ChatImages.register();
    }
}
