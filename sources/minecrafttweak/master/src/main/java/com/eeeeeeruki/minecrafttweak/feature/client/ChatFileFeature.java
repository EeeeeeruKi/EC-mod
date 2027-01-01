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
 * チャットのファイル添付。チャット欄の「＋」から、zip などのファイルを送れる。
 * 受け取る人は、チャットの「[ファイル]」を押して、確認してから保存する。勝手に保存したり開いたりはしない。
 * 保存したあと、Windows なら Windows Defender で調べる。
 */
public class ChatFileFeature extends Feature {
    public static ChatFileFeature INSTANCE;
    public ModConfigSpec.IntValue maxFileKb;
    public ModConfigSpec.BooleanValue scan;
    public ModConfigSpec.ConfigValue<String> folder;

    public ChatFileFeature() {
        super("chat_files", FeatureCategory.CLIENT,
                "Send files such as zip in chat with the + button. Receivers click the name, confirm and save it.");
        INSTANCE = this;
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.SERVER; // ファイルはサーバーを通して届くので、サーバーにも要る
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        maxFileKb = intOption(builder, "max_file_kb", "Largest file that can be sent (KB). The server uses its own value too.", 2048, 64, com.eeeeeeruki.minecrafttweak.server.ChatFileFormat.MAX_KB);
        presetOption(2048, 8192, 65536, 262144, 1048576, 2097152, 4194304); // 2MB 〜 4GB
        scan = boolOption(builder, "scan", "Check saved files with Windows Defender.", true);
        localOption();
        folder = folderOption(builder, "folder", "Folder to save received files in. Empty: minecrafttweak-downloads in the game folder.");
        deviceOption(); // 設定コードで保存先を変えられないようにする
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
