package com.example.recipecraft.compat;

import com.example.recipecraft.RecipeCraft;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

/**
 * ほかのmodが自分で持っているレシピのキャッシュを捨てる。
 * <p>
 * Mekanism・Create・IE・Thermal は、レシピの一覧を自分でも覚えていて、データパックの再読み込みのときにだけ作り直す。
 * RecipeCrafter はデータパックを再読み込みせずにレシピを入れ替えるので、そのままだと機械が古いレシピを使い続ける
 * （＝改変したレシピが「戻った」ように見える）。入れ替えたあとにこれを呼ぶ。
 * どれもリフレクションで、そのmodが無い・作りが変わったときは何もしない。
 */
public final class ModRecipeCaches {
    private static final Set<String> WARNED = new HashSet<>();

    private ModRecipeCaches() {
    }

    public static void invalidate() {
        // バニラの自動作業台（クラフター）: 直前に使ったレシピを覚えていて、/reload までそのまま使い続ける
        java.util.Arrays.fill(net.minecraft.world.level.block.CrafterBlock.RECIPE_CACHE.entries, null);
        // Mekanism: MekanismRecipeType.clearCache()
        run("mekanism", () -> {
            Method m = Class.forName("mekanism.common.recipe.MekanismRecipeType").getMethod("clearCache");
            m.invoke(null);
        });
        // Create: RecipeFinder.CACHED_SEARCHES.invalidateAll()（プレス・ミキサーなどが使う）
        run("create", () -> {
            Field f = Class.forName("com.simibubi.create.foundation.recipe.RecipeFinder").getDeclaredField("CACHED_SEARCHES");
            f.setAccessible(true);
            ((com.google.common.cache.Cache<?, ?>) f.get(null)).invalidateAll();
        });
        // Create 6.0.7 以降: RecipeTrieFinder.CACHED_TRIES（ミキサーと、鉢の上のプレスが使う）。前の版には無い
        run("create", () -> {
            Field f;
            try {
                f = Class.forName("com.simibubi.create.foundation.recipe.trie.RecipeTrieFinder").getDeclaredField("CACHED_TRIES");
            } catch (ClassNotFoundException e) {
                return;
            }
            f.setAccessible(true);
            ((com.google.common.cache.Cache<?, ?>) f.get(null)).invalidateAll();
        });
        // Thermal: ThermalRecipeManagers がレシピの一覧を機械ごとに持っている。作り直すのは、その一覧を使う側だけ
        run("thermal", () -> {
            net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null && !server.isSameThread()) {
                return; // シングルプレイのクライアント側。サーバー側がもう作り直している
            }
            Class<?> c = Class.forName("cofh.thermal.lib.util.ThermalRecipeManagers");
            c.getMethod(server != null ? "refreshServer" : "refreshClient").invoke(c.getMethod("instance").invoke(null));
        });
        // Immersive Engineering: CachedRecipeList.reloadCount を進める（次に使うときに作り直される）
        run("immersiveengineering", () -> {
            Field f = Class.forName("blusunrize.immersiveengineering.api.crafting.cache.CachedRecipeList")
                    .getDeclaredField("reloadCount");
            f.setAccessible(true);
            f.setInt(null, f.getInt(null) + 1);
        });
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void run(String modId, Action action) {
        if (!net.neoforged.fml.ModList.get().isLoaded(modId)) {
            return;
        }
        try {
            action.run();
        } catch (Throwable e) {
            if (WARNED.add(modId)) {
                RecipeCraft.LOGGER.warn("Could not clear the recipe cache of {} (edited recipes may apply after /reload)", modId, e);
            }
        }
    }
}
