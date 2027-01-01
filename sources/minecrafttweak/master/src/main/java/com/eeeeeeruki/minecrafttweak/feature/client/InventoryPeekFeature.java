package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.core.OtherSection;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * キーを押している間だけ、インベントリを半透明で開く。開いたまま歩ける。
 * 中身は client/feature/InventoryPeek と mixin/peek。ほかのmod（InvMove など）は使わない。
 */
public class InventoryPeekFeature extends Feature {
    public static InventoryPeekFeature INSTANCE;
    public ModConfigSpec.IntValue opacity;
    public ModConfigSpec.IntValue listSize;
    public ModConfigSpec.BooleanValue move;
    public ModConfigSpec.BooleanValue moveAlways;

    public InventoryPeekFeature() {
        super("inventory_peek", FeatureCategory.CLIENT,
                "Hold a key (Tab by default) to open a see-through inventory, and release it to close. You can keep walking while it is open.");
        INSTANCE = this;
    }

    @Override
    public OtherSection otherSection() {
        return OtherSection.FEATURES;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        opacity = intOption(builder, "opacity", "Opacity of the inventory panel (%). Items and text stay solid.", 50, 0, 100);
        listSize = intOption(builder, "list_size", "Size of the player list (%) when it opens with the same key. It shrinks further if it would cover the inventory.", 75, 50, 100);
        move = boolOption(builder, "move", "Walk, jump and sprint while the inventory is held open.", true);
        moveAlways = boolOption(builder, "move_always", "Also walk while a normal inventory, chest or other container screen is open. Servers with anti-cheat may not allow it.", false);
    }

    /** サーバーは、これを禁止できる（その他の設定 → サーバー設定）。 */
    @Override
    public boolean bannable() {
        return true;
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    @Override
    public void registerClient(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.InventoryPeek.init(modBus);
    }
}
