package io.github.eeeeeeruki.moreae2block.client;

import io.github.eeeeeeruki.moreae2block.MoreAe2Block;
import io.github.eeeeeeruki.moreae2block.create.CreateClientCompat;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@Mod(value = MoreAe2Block.MOD_ID, dist = Dist.CLIENT)
public class MoreAe2BlockClient {
    public MoreAe2BlockClient(IEventBus modBus) {
        modBus.addListener(RegisterMenuScreensEvent.class,
                event -> event.register(MoreAe2Block.FE_CONDENSER_MENU.get(), FeCondenserScreen::new));
        if (MoreAe2Block.isCreateLoaded()) {
            CreateClientCompat.register(modBus);
        }
    }
}
