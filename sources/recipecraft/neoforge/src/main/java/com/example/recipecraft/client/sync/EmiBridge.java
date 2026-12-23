package com.example.recipecraft.client.sync;

import com.example.recipecraft.RecipeCraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * EMI には「一部のレシピだけ更新する」公式APIがないので、EMI の内部をリフレクションで触って入れ替える。
 * <ol>
 *   <li>EMI 自身の VanillaPlugin に、変更されたレシピだけを入れた RecipeManager を渡して EmiRecipe に変換させる</li>
 *   <li>EMI が持っているレシピ一覧から古いものを除き、変換した新しいものを足して EmiRecipes.manager を作り直す</li>
 * </ol>
 * EMI の内部は予告なく変わるので、どこかで失敗したら例外を投げる（呼び出し側でメッセージを出す）。
 * このクラスは EMI が入っているときしか使われない。EMI のクラスには直接依存しない。
 */
final class EmiBridge {
    private EmiBridge() {
    }

    static boolean isReady() {
        try {
            Class<?> manager = Class.forName("dev.emi.emi.runtime.EmiReloadManager");
            return (boolean) manager.getMethod("isLoaded").invoke(null);
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            return true; // 内部が変わっている。apply() で失敗してメッセージが出る。
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean isSearchFocused() throws Exception {
        Object search = Class.forName("dev.emi.emi.screen.EmiScreenManager").getField("search").get(null);
        return search instanceof net.minecraft.client.gui.components.EditBox box && box.isFocused();
    }

    /** EMI 全体の再読み込み（手動ボタン用）。重い。 */
    static void reloadAll() {
        try {
            Class.forName("dev.emi.emi.runtime.EmiReloadManager").getMethod("reload").invoke(null);
        } catch (Throwable t) {
            RecipeCraft.LOGGER.error("EMI reload failed", t);
        }
    }

    static void apply(List<ClientRecipeSync.Change> changes) throws Exception {
        Set<ResourceLocation> ids = new HashSet<>();
        Map<ResourceLocation, RecipeHolder<?>> latest = new LinkedHashMap<>();
        for (ClientRecipeSync.Change change : changes) {
            ids.addAll(change.ids());
            change.ids().forEach(latest::remove);
            for (RecipeHolder<?> recipe : change.added()) {
                latest.put(recipe.id(), recipe);
            }
        }

        List<Object> converted = latest.isEmpty() ? new ArrayList<>() : convert(new ArrayList<>(latest.values()));
        rebuild(ids, converted);
    }

    /** 変更されたレシピだけを、EMI の VanillaPlugin で EmiRecipe に変換する。 */
    private static List<Object> convert(List<RecipeHolder<?>> recipes) throws Exception {
        Class<?> registryClass = Class.forName("dev.emi.emi.api.EmiRegistry");
        Class<?> pluginClass = Class.forName("dev.emi.emi.VanillaPlugin");
        Class<?> emiRecipeClass = Class.forName("dev.emi.emi.api.recipe.EmiRecipe");
        Method getId = emiRecipeClass.getMethod("getId");

        RecipeManager fake = new RecipeManager(Minecraft.getInstance().level.registryAccess());
        fake.replaceRecipes(recipes);
        Set<Object> wanted = new HashSet<>();
        recipes.forEach(r -> wanted.add(r.id()));

        List<Object> out = new ArrayList<>();
        Object registry = Proxy.newProxyInstance(registryClass.getClassLoader(), new Class<?>[]{registryClass},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "addRecipe" -> {
                            Object recipe = args[0];
                            if (wanted.contains(getId.invoke(recipe))) {
                                out.add(recipe);
                            }
                            return null;
                        }
                        case "getRecipeManager" -> {
                            return fake;
                        }
                        case "hashCode" -> {
                            return System.identityHashCode(proxy);
                        }
                        case "equals" -> {
                            return proxy == args[0];
                        }
                        case "toString" -> {
                            return "RecipeCraftEmiRegistry";
                        }
                        default -> {
                            return defaultValue(method.getReturnType());
                        }
                    }
                });

        registerIds(recipes);
        Object plugin = pluginClass.getDeclaredConstructor().newInstance();
        try {
            pluginClass.getMethod("register", registryClass).invoke(plugin, registry);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof Exception ex ? ex : e;
        }
        if (out.size() < recipes.size()) {
            RecipeCraft.LOGGER.debug("EMI converted {} of {} changed recipes (the rest have no EMI category)",
                    out.size(), recipes.size());
        }
        return out;
    }

    /** 1.21 の EMI は「レシピ → ID」の表を自分で持っている。新しいレシピを足しておかないと、ID無しになって捨てられる。 */
    @SuppressWarnings("unchecked")
    private static void registerIds(List<RecipeHolder<?>> recipes) throws Exception {
        for (String owner : new String[]{"dev.emi.emi.registry.EmiRecipes", "dev.emi.emi.runtime.ProxyRecipeManager"}) {
            Field field;
            try {
                field = Class.forName(owner).getDeclaredField("recipeIds");
            } catch (ClassNotFoundException | NoSuchFieldException e) {
                continue;
            }
            field.setAccessible(true);
            Map<Object, ResourceLocation> merged = new IdentityHashMap<>((Map<Object, ResourceLocation>) field.get(null));
            recipes.forEach(r -> merged.put(r.value(), r.id()));
            field.set(null, merged);
            return;
        }
    }

    /** EmiRecipes.manager を、古い該当レシピを除いて新しいものを足した状態で作り直す。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void rebuild(Set<ResourceLocation> ids, List<Object> converted) throws Exception {
        Class<?> emiRecipes = Class.forName("dev.emi.emi.registry.EmiRecipes");
        Class<?> managerClass = Class.forName("dev.emi.emi.registry.EmiRecipes$Manager");
        Class<?> emiRecipeClass = Class.forName("dev.emi.emi.api.recipe.EmiRecipe");
        Method getId = emiRecipeClass.getMethod("getId");

        Field managerField = emiRecipes.getField("manager");
        Object oldManager = managerField.get(null);
        if (!managerClass.isInstance(oldManager)) {
            throw new IllegalStateException("EMI recipe manager has an unexpected type: " + oldManager);
        }
        List categories = (List) readField(managerClass, oldManager, "categories");
        Map workstations = (Map) readField(managerClass, oldManager, "workstations");
        List<Object> oldRecipes = (List<Object>) readField(managerClass, oldManager, "recipes");

        List<Object> recipes = new ArrayList<>(oldRecipes.size() + converted.size());
        for (Object recipe : oldRecipes) {
            Object id = getId.invoke(recipe);
            if (id == null || !ids.contains(id)) {
                recipes.add(recipe);
            }
        }
        recipes.addAll(converted);

        Constructor<?> constructor = managerClass.getDeclaredConstructor(List.class, Map.class, List.class, boolean.class);
        constructor.setAccessible(true);
        Map byWorkstation = (Map) emiRecipes.getField("byWorkstation").get(null);
        Map backup = new HashMap(byWorkstation);
        byWorkstation.clear();
        try {
            Object newManager = constructor.newInstance(categories, workstations, recipes, true);
            managerField.set(null, newManager);
        } catch (Throwable t) {
            byWorkstation.clear();
            byWorkstation.putAll(backup);
            throw t instanceof Exception e ? e : new RuntimeException(t);
        }
    }

    private static Object readField(Class<?> type, Object instance, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(instance);
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive() || type == void.class) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return (char) 0;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        return 0d;
    }
}
