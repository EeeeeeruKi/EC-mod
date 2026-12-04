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

/** タイトル画面などのメニューで、URL（またはファイル）の曲を流す。 */
public class MenuMusicFeature extends Feature {
    public static MenuMusicFeature INSTANCE;
    public ModConfigSpec.ConfigValue<String> url;
    public ModConfigSpec.IntValue volume;
    public ModConfigSpec.BooleanValue loop;
    public ModConfigSpec.BooleanValue keepPlaying;

    public MenuMusicFeature() {
        super("custom_menu_music", FeatureCategory.CLIENT,
                "Plays your own music (an .ogg, .mp3 or .wav URL or file path) on the menu screens.");
        INSTANCE = this;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        url = fileOption(builder, "url", "URL or file path of an .ogg / .mp3 / .wav file.", "", "*.ogg", "*.mp3", "*.wav");
        volume = intOption(builder, "volume", "Volume in percent (multiplied by the music volume).", 100, 0, 100);
        loop = boolOption(builder, "loop", "Play the music again when it ends.", true);
        keepPlaying = boolOption(builder, "keep_playing", "Keep the music playing everywhere: in worlds, after unpausing and in setting screens.", false);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.MenuMusic.register();
    }
}
