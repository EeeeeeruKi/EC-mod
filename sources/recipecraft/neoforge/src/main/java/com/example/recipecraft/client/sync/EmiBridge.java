package com.example.recipecraft.client.sync;

import com.example.recipecraft.RecipeCraft;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * EMI には「一部のレシピだけ更新する」公式APIがないので、EMI の内部をリフレクションで触って入れ替える。
 * <ol>
 *   <li>EMI 自身の VanillaPlugin に、変更されたレシピだけを入れた RecipeManager を渡して EmiRecipe に変換させる</li>
 *   <li>EMI が持っているレシピ一覧から古いものを除き、変換した新しいものを足して、一覧と索引を、変わった分だけ直す</li>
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
            if (!(boolean) manager.getMethod("isLoaded").invoke(null)) {
                return false;
            }
            // 読み込みのあとも、EMI は裏で一覧を並べ直していて、終わると丸ごと差し替える。
            // その途中に変えると、変更が消えたり、同じ表を2つのスレッドが同時に書き換えたりするので待つ
            return Class.forName("dev.emi.emi.registry.EmiRecipes").getField("activeWorker").get(null) == null;
        } catch (ClassNotFoundException | NoSuchMethodException | NoSuchFieldException e) {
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

    /** @param changes ID → 新しいレシピ（削除は null） */
    static void apply(Map<ResourceLocation, RecipeHolder<?>> changes) throws Exception {
        List<RecipeHolder<?>> recipes = new ArrayList<>();
        for (RecipeHolder<?> recipe : changes.values()) {
            if (recipe != null && isVanillaKind(recipe.value())) {
                recipes.add(recipe);
            }
        }
        List<Object> converted = recipes.isEmpty() ? new ArrayList<>() : convert(recipes);
        try {
            patch(changes.keySet(), converted);
        } catch (Exception e) {
            // EMI の作りが変わっていて一部だけ直せないときは、一覧を丸ごと作り直す（レシピが多いと重い）
            RecipeCraft.LOGGER.warn("Could not patch the EMI recipe list in place; rebuilding it", e);
            rebuild(changes.keySet(), converted);
        }
    }

    /** EMI の VanillaPlugin が変換できる種類か。 */
    private static boolean isVanillaKind(Recipe<?> recipe) {
        return recipe instanceof CraftingRecipe || recipe instanceof AbstractCookingRecipe
                || recipe instanceof SmithingRecipe || recipe instanceof StonecutterRecipe;
    }

    /** 変換したいレシピが全部そろったときに、残りの処理（全アイテム分の修繕レシピなど、とても多い）を打ち切るための合図。 */
    private static final class Done extends RuntimeException {
        Done() {
            super(null, null, false, false);
        }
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
        Set<Object> found = new HashSet<>();
        Object registry = Proxy.newProxyInstance(registryClass.getClassLoader(), new Class<?>[]{registryClass},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "addRecipe" -> {
                            Object recipe = args[0];
                            Object id = getId.invoke(recipe);
                            if (wanted.contains(id)) {
                                out.add(recipe);
                                found.add(id);
                            }
                            return null;
                        }
                        case "getRecipeManager" -> {
                            // 種類ごとに1回ずつ呼ばれる。もう全部見つかっていれば終わり
                            if (found.size() == wanted.size()) {
                                throw new Done();
                            }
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
            if (e.getCause() instanceof Done) {
                return out;
            }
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
            Map<Object, ResourceLocation> known = (Map<Object, ResourceLocation>) field.get(null);
            try {
                recipes.forEach(r -> known.put(r.value(), r.id()));
            } catch (UnsupportedOperationException e) {
                Map<Object, ResourceLocation> merged = new IdentityHashMap<>(known); // 書き換えられない表のとき
                recipes.forEach(r -> merged.put(r.value(), r.id()));
                field.set(null, merged);
            }
            return;
        }
    }

    /**
     * EMI が持っている一覧と索引（材料・完成品・種類・ID・作業場所）を、変わったレシピの分だけ直す。
     * 全体を作り直すと、レシピの数だけ時間とメモリを使うため。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void patch(Set<ResourceLocation> ids, List<Object> converted) throws Exception {
        Class<?> emiRecipes = Class.forName("dev.emi.emi.registry.EmiRecipes");
        Class<?> managerClass = Class.forName("dev.emi.emi.registry.EmiRecipes$Manager");
        Class<?> emiRecipeClass = Class.forName("dev.emi.emi.api.recipe.EmiRecipe");
        Class<?> ingredientClass = Class.forName("dev.emi.emi.api.stack.EmiIngredient");
        Method getId = emiRecipeClass.getMethod("getId");
        Method getCategory = emiRecipeClass.getMethod("getCategory");
        Method getInputs = emiRecipeClass.getMethod("getInputs");
        Method getCatalysts = emiRecipeClass.getMethod("getCatalysts");
        Method getOutputs = emiRecipeClass.getMethod("getOutputs");
        Method getEmiStacks = ingredientClass.getMethod("getEmiStacks");
        Method copy = Class.forName("dev.emi.emi.api.stack.EmiStack").getMethod("copy");

        Object manager = emiRecipes.getField("manager").get(null);
        if (!managerClass.isInstance(manager)) {
            throw new IllegalStateException("EMI recipe manager has an unexpected type: " + manager);
        }
        // ここまでで全部そろうかを先に確かめてから、書き換えを始める
        Field recipesField = managerClass.getDeclaredField("recipes");
        recipesField.setAccessible(true);
        List<Object> recipes = (List<Object>) recipesField.get(manager);
        var byInput = (Object2ObjectOpenCustomHashMap<Object, List<Object>>) readField(managerClass, manager, "byInput");
        var byOutput = (Object2ObjectOpenCustomHashMap<Object, List<Object>>) readField(managerClass, manager, "byOutput");
        Map<Object, List<Object>> byCategory = (Map) readField(managerClass, manager, "byCategory");
        Map<Object, Object> byId = (Map) readField(managerClass, manager, "byId");
        Map<Object, List<Object>> workstations = (Map) readField(managerClass, manager, "workstations");
        Map<Object, List<Object>> byWorkstation = (Map) emiRecipes.getField("byWorkstation").get(null);

        Set<Object> removed = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Object> kept = new ArrayList<>(recipes.size() + converted.size());
        for (Object recipe : recipes) {
            Object id = getId.invoke(recipe);
            if (id != null && ids.contains(id)) {
                removed.add(recipe);
            } else {
                kept.add(recipe);
            }
        }
        kept.addAll(converted);

        // どの索引のどこに足すか（消すだけの場所は空のリスト）
        Map<Object, List<Object>> inputs = new Object2ObjectOpenCustomHashMap<>(byInput.strategy());
        Map<Object, List<Object>> outputs = new Object2ObjectOpenCustomHashMap<>(byOutput.strategy());
        Map<Object, List<Object>> categories = new HashMap<>();
        List<Object> touched = new ArrayList<>(removed);
        touched.addAll(converted);
        for (Object recipe : touched) {
            boolean add = !removed.contains(recipe);
            for (Method part : new Method[]{getInputs, getCatalysts}) {
                for (Object ingredient : (List<?>) part.invoke(recipe)) {
                    for (Object stack : (List<?>) getEmiStacks.invoke(ingredient)) {
                        mark(inputs, copy.invoke(stack), recipe, add);
                    }
                }
            }
            for (Object stack : (List<?>) getOutputs.invoke(recipe)) {
                mark(outputs, copy.invoke(stack), recipe, add);
            }
            mark(categories, getCategory.invoke(recipe), recipe, add);
        }
        Map<Object, List<Object>> stations = new HashMap<>();
        for (Map.Entry<Object, List<Object>> e : categories.entrySet()) {
            for (Object ingredient : workstations.getOrDefault(e.getKey(), List.of())) {
                for (Object stack : (List<?>) getEmiStacks.invoke(ingredient)) {
                    stations.computeIfAbsent(stack, k -> new ArrayList<>()).addAll(e.getValue());
                }
            }
        }

        replace(byInput, inputs, removed);
        replace(byOutput, outputs, removed);
        replace(byCategory, categories, removed);
        replace(byWorkstation, stations, removed);
        for (ResourceLocation id : ids) {
            byId.remove(id);
        }
        for (Object recipe : converted) {
            byId.putIfAbsent(getId.invoke(recipe), recipe);
        }
        recipesField.set(manager, Collections.unmodifiableList(kept));
    }

    private static void mark(Map<Object, List<Object>> marks, Object key, Object recipe, boolean add) {
        List<Object> list = marks.computeIfAbsent(key, k -> new ArrayList<>());
        if (add && (list.isEmpty() || list.get(list.size() - 1) != recipe)) { // 同じ材料を何枠も使うレシピは1回だけ
            list.add(recipe);
        }
    }

    private static void replace(Map<Object, List<Object>> index, Map<Object, List<Object>> marks, Set<Object> removed) {
        for (Map.Entry<Object, List<Object>> e : marks.entrySet()) {
            List<Object> old = index.getOrDefault(e.getKey(), List.of());
            List<Object> now = new ArrayList<>(old.size() + e.getValue().size());
            for (Object recipe : old) {
                if (!removed.contains(recipe)) {
                    now.add(recipe);
                }
            }
            now.addAll(e.getValue());
            if (now.isEmpty()) {
                index.remove(e.getKey());
            } else {
                index.put(e.getKey(), now);
            }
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
