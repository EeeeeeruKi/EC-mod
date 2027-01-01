package com.eeeeeeruki.minecrafttweak.feature.world;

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
 * コマンドごとに、使える権限レベル（0〜4）を変える。例: gamemode=0,tp=1,give=4
 * プレイヤーが打つコマンドだけに効く（コンソール・コマンドブロック・ファンクションは元のまま）。
 * だれでも自分の権限を上げられないように、変えられるのはレベル4のOPだけ（設定コードでは変えられない）。
 * 中身は server/CommandLevels。
 */
public class CommandLevelFeature extends Feature {
    public static CommandLevelFeature INSTANCE;
    public ModConfigSpec.ConfigValue<String> rules;

    public CommandLevelFeature() {
        super("command_level", FeatureCategory.MANAGEMENT,
                "Change the permission level (0-4) needed for each command, e.g. gamemode=0,tp=1,give=4. Server side; only level 4 operators can change it.");
        INSTANCE = this;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        rules = stringOption(builder, "rules", "Server: command=level separated by commas, e.g. gamemode=0,tp=1,give=4. Levels 0-4 (0 = everyone). /op and /deop can only be made stricter.", "");
    }

//#if MC>=260400
    /** 26.4 でコマンドの仕組みが作り直されたので、この版ではまだ使えない。 */
    @Override
    public boolean available() {
        return false;
    }

//#endif
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public int editLevel() {
        return 4;
    }

    @Override
    public boolean inTextSettings() {
        return false;
    }

    @Override
    public void register(IEventBus modBus) {
//#if LEGACY
        com.eeeeeeruki.minecrafttweak.server.CommandLevels.register();
//#endif
    }

    /** サーバーでの指定。オフなら空。 */
    public static String activeRules() {
        if (INSTANCE == null || !INSTANCE.isEnabledLocally()) {
            return "";
        }
        try {
            String v = INSTANCE.rules.get();
            return v == null ? "" : v;
        } catch (RuntimeException e) {
            return ""; // コンフィグの読み込み前
        }
    }
}
