package com.eeeeeeruki.minecrafttweak.feature.tweaks;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import net.minecraft.world.entity.player.Player;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

/** サンプル機能：経験値オーブを吸い込むときの待ち時間を短くする（バニラは2ティック）。 */
public class XpPickupFeature extends Feature {
    private ModConfigSpec.IntValue delay;

    public XpPickupFeature() {
        super("xp_pickup", FeatureCategory.TWEAKS,
                "Shortens the wait between picking up experience orbs.");
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーでは自分の設定を使わず、サーバーにこのMODがなければ動かさない。 */
    @Override
    public boolean serverDecides() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        delay = intOption(builder, "delay", "Ticks to wait between orbs (vanilla: 2).", 0, 0, 2);
    }

    @Override
    public void register(IEventBus modBus) {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (isEnabled()) {
                server.getPlayerList().getPlayers().forEach(this::onPlayerTick);
            }
        });
    }

    private void onPlayerTick(Player player) {
        int max = delay.get();
        if (player.takeXpDelay > max) {
            player.takeXpDelay = max;
        }
    }
}
