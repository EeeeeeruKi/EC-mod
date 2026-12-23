package com.example.recipecraft;

import com.example.recipecraft.network.NetworkHandler;
import com.example.recipecraft.recipe.ModRecipes;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(RecipeCraft.MODID)
public class RecipeCraft {
    public static final String MODID = "recipecraft";
    public static final Logger LOGGER = LogUtils.getLogger();

    public RecipeCraft() {
        ModRecipes.register(FMLJavaModLoadingContext.get().getModEventBus());
        NetworkHandler.register();
    }
}
