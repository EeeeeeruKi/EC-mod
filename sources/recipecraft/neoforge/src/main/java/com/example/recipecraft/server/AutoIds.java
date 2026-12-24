package com.example.recipecraft.server;

import com.example.recipecraft.RecipeCraft;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * KubeJS が自動で付けるレシピIDへの対策。
 * <p>
 * スクリプトで {@code .id()} を付けていないレシピには「kubejs:kjs/apple_12」のようなIDが付くが、
 * 完成品が同じレシピの番号は、読み込むたびに入れ替わる。IDだけで編集を覚えていると、別のレシピに編集が当たってしまう。
 * そこで、編集したときに元のレシピの中身の指紋（ハッシュ）も覚えておき、読み込み直すたびに、同じ中身のレシピのIDへ付け替える。
 * 元のレシピが見つからない編集は、消さずに {@link RecipeStore.Data#missing} へ退避し、また見つかったら戻す。
 */
public final class AutoIds {
    private static final Pattern NUMBERS = Pattern.compile("(_\\d+)+$");
    /** 指紋の後ろに付ける印: 同じ名前のレシピが、ほかに無かった（＝番号が入れ替わる心配がない）。 */
    private static final String SINGLE = "!";

    private AutoIds() {
    }

    /** 見つからなくなったレシピへの編集。json が null なら削除。 */
    public record Missing(ResourceLocation id, String origin, @Nullable JsonObject json) {
    }

    public static boolean isAuto(ResourceLocation id) {
        return id.getPath().startsWith("kjs/");
    }

    private static String group(ResourceLocation id) {
        return id.getNamespace() + ":" + NUMBERS.matcher(id.getPath()).replaceFirst("");
    }

    /** 自動IDのレシピへの編集に、元のレシピの指紋を付ける（まだ無いものだけ）。変わったら true。 */
    public static boolean pin(MinecraftServer server, RecipeStore.Data data) {
        Set<ResourceLocation> ids = data.ids();
        boolean changed = data.origins.keySet().retainAll(ids);
        Map<String, Integer> sizes = null;
        for (ResourceLocation id : ids) {
            if (!isAuto(id) || data.origins.containsKey(id)) {
                continue;
            }
            RecipeHolder<?> original = RecipeStore.original(server, id);
            String print = original == null ? null : print(CurrentRecipe.content(server, id, original));
            if (print == null) {
                continue; // 新規作成したレシピなど
            }
            if (sizes == null) {
                sizes = new HashMap<>();
                for (RecipeHolder<?> other : RecipeStore.originals(server)) {
                    if (isAuto(other.id())) {
                        sizes.merge(group(other.id()), 1, Integer::sum);
                    }
                }
            }
            data.origins.put(id, print + (sizes.getOrDefault(group(id), 0) <= 1 ? SINGLE : ""));
            changed = true;
        }
        return changed;
    }

    /**
     * いまのレシピ（編集を当てる前の状態）に合わせて、編集のIDを付け替える。
     * 変えるところが無ければ、渡されたものをそのまま返す。
     */
    public static RecipeStore.Data remap(MinecraftServer server, RecipeStore.Data data) {
        if (data.origins.isEmpty() && data.missing.isEmpty()) {
            return data;
        }
        // 編集に関係のあるグループだけ、今のレシピの指紋を調べる
        List<Missing> edits = new ArrayList<>();
        Set<String> groups = new HashSet<>();
        for (ResourceLocation id : data.ids()) {
            String origin = data.origins.get(id);
            if (origin != null) {
                edits.add(new Missing(id, origin, data.overrides.get(id)));
            }
        }
        edits.addAll(data.missing);
        edits.forEach(e -> groups.add(group(e.id())));

        Map<ResourceLocation, String> prints = new HashMap<>();
        Map<String, Integer> sizes = new HashMap<>();
        Map<String, List<ResourceLocation>> byPrint = new HashMap<>();
        List<RecipeHolder<?>> current = new ArrayList<>();
        for (RecipeHolder<?> recipe : RecipeStore.originals(server)) {
            if (isAuto(recipe.id()) && groups.contains(group(recipe.id()))) {
                current.add(recipe);
            }
        }
        current.sort(Comparator.comparing(r -> r.id().toString()));
        for (RecipeHolder<?> recipe : current) {
            ResourceLocation id = recipe.id();
            sizes.merge(group(id), 1, Integer::sum);
            String print = print(CurrentRecipe.content(server, id, recipe));
            if (print != null) {
                prints.put(id, print);
                byPrint.computeIfAbsent(group(id) + "|" + print, k -> new ArrayList<>()).add(id);
            }
        }

        RecipeStore.Data result = new RecipeStore.Data();
        data.overrides.forEach((id, json) -> {
            if (!data.origins.containsKey(id)) {
                result.overrides.put(id, json);
            }
        });
        data.removed.forEach(id -> {
            if (!data.origins.containsKey(id)) {
                result.removed.add(id);
            }
        });
        Set<ResourceLocation> used = new HashSet<>(result.ids());

        // 1. IDも中身も同じもの  2. 中身が同じで、IDが変わったもの  3. 1つしか無くて、中身だけ変わったもの
        Iterator<Missing> it = edits.iterator();
        while (it.hasNext()) {
            Missing e = it.next();
            if (hash(e.origin()).equals(prints.get(e.id())) && used.add(e.id())) {
                put(result, e, e.id(), e.origin());
                it.remove();
            }
        }
        int moved = 0;
        it = edits.iterator();
        while (it.hasNext()) {
            Missing e = it.next();
            ResourceLocation target = null;
            for (ResourceLocation id : byPrint.getOrDefault(group(e.id()) + "|" + hash(e.origin()), List.of())) {
                if (used.add(id)) {
                    target = id;
                    break;
                }
            }
            String origin = e.origin();
            if (target == null && origin.endsWith(SINGLE) && sizes.getOrDefault(group(e.id()), 0) == 1
                    && prints.containsKey(e.id()) && used.add(e.id())) {
                target = e.id();
                origin = prints.get(e.id()) + SINGLE;
            }
            if (target != null) {
                put(result, e, target, origin);
                moved++;
                it.remove();
            }
        }
        result.missing.addAll(edits);
        if (moved > 0 || !edits.isEmpty()) {
            RecipeCraft.LOGGER.info("KubeJS recipe ids changed: moved {} edits, {} edits wait for their recipe to come back",
                    moved, edits.size());
        }
        return result.sameAs(data) ? data : result;
    }

    private static void put(RecipeStore.Data data, Missing edit, ResourceLocation id, String origin) {
        if (edit.json() != null) {
            data.overrides.put(id, edit.json());
        } else {
            data.removed.add(id);
        }
        data.origins.put(id, origin);
    }

    private static String hash(String origin) {
        return origin.endsWith(SINGLE) ? origin.substring(0, origin.length() - 1) : origin;
    }

    /** 中身の指紋。項目の順番が違っても同じになる。 */
    @Nullable
    private static String print(@Nullable JsonObject json) {
        if (json == null) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        canonical(json, text);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void canonical(JsonElement json, StringBuilder out) {
        if (json instanceof JsonObject object) {
            out.append('{');
            Map<String, JsonElement> sorted = new TreeMap<>();
            object.entrySet().forEach(e -> sorted.put(e.getKey(), e.getValue()));
            sorted.forEach((key, value) -> {
                out.append(key).append('=');
                canonical(value, out);
                out.append(';');
            });
            out.append('}');
        } else if (json instanceof JsonArray array) {
            out.append('[');
            array.forEach(value -> {
                canonical(value, out);
                out.append(',');
            });
            out.append(']');
        } else {
            out.append(json);
        }
    }
}
