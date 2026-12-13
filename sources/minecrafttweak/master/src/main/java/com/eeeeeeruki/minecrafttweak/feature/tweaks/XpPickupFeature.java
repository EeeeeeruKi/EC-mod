package com.eeeeeeruki.minecrafttweak.feature.tweaks;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import net.minecraft.world.entity.player.Player;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
//#if NEO21
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
//#elif FORGELIKE
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
//#else
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
//#endif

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
//#if NEO21
        NeoForge.EVENT_BUS.addListener(this::onPlayerTick);
//#elif FORGELIKE
        MinecraftForge.EVENT_BUS.addListener(this::onPlayerTick);
//#else
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (isEnabled()) {
                server.getPlayerList().getPlayers().forEach(this::onPlayerTick);
            }
        });
//#endif
    }

//#if NEO21
    private void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
//#elif FORGELIKE
    private void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Player player = event.player;
//#endif
//#if not FABRIC
        if (!isEnabled() || player.level().isClientSide()) {
            return;
        }
//#else
    private void onPlayerTick(Player player) {
//#endif
        int max = delay.get();
        if (player.takeXpDelay > max) {
            player.takeXpDelay = max;
        }
    }
}
