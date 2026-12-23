package com.example.recipecraft;

import com.example.recipecraft.network.NetworkHandler;
import com.example.recipecraft.recipe.ModRecipes;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(RecipeCraft.MODID)
public class RecipeCraft {
    public static final String MODID = "recipecraft";
    public static final Logger LOGGER = LogUtils.getLogger();

    public RecipeCraft(IEventBus modEventBus) {
        ModRecipes.register(modEventBus);
        modEventBus.addListener(NetworkHandler::register);
    }
}
