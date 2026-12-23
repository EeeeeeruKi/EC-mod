package com.example.recipecraft.client;

import com.example.recipecraft.RecipeCraft;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * エディタの左の一覧に使う「レシピの索引」。
 * <p>
 * 前は、画面を開くたび・1文字打つたび・ボタンを押すたびに全レシピの一覧を作り直していた。
 * レシピが何万件もあると、そのたびに画面が止まり、メモリの少ない端末では落ちることもあった。
 * 今は一度だけ、1tick に少しずつ作り、あとは変わったレシピだけを直す。
 * 1件あたりに持つのは、ID・アイテム・名前（同じ名前は1つの文字列を使い回す）だけ。
 */
@Mod.EventBusSubscriber(modid = RecipeCraft.MODID, value = Dist.CLIENT)
public final class RecipeIndex {
    /** item・name は、完成品がないレシピ（一部の機械や染色など）では null。 */
    public record Row(ResourceLocation id, @Nullable Item item, @Nullable String name) {
        public String label() {
            return name != null ? name : id.toString();
        }
    }

    /** 完成品の名前順（同じ名前ならID順）。完成品がないレシピは最後に、ID順で並べる。 */
    private static final Comparator<Row> ORDER = Comparator
            .comparing(Row::name, Comparator.nullsLast(Comparator.<String>naturalOrder()))
            .thenComparing(r -> r.id().getNamespace())
            .thenComparing(r -> r.id().getPath());

    /** 1tick に使う時間。 */
    private static final long TICK_NANOS = 8_000_000L;
    /** 作り始めだけは少し長く使う（レシピが少なければ、ここで終わる）。 */
    private static final long FIRST_NANOS = 40_000_000L;
    /** これより多いときは、並べ替えを別のスレッドで行う。 */
    private static final int ASYNC_SORT = 20000;

    private static List<Row> rows = List.of();
    private static final Map<Item, Integer> COUNTS = new HashMap<>();
    private static boolean ready;
    /** 中身が変わるたびに増える（画面が、一覧を出し直すかどうかを見分けるため）。 */
    private static int version;
    private static String language = "";

    // ---- 作っている途中だけ使う
    @Nullable
    private static Iterator<ResourceLocation> source;
    private static List<Row> building = new ArrayList<>();
    private static final Map<Item, String> NAMES = new HashMap<>();
    private static final Map<String, String> POOL = new HashMap<>();
    @Nullable
    private static CompletableFuture<List<Row>> sorting;
    private static long total;
    /** 作っている間に変わったレシピ。できあがったあとに直す。 */
    private static final Set<ResourceLocation> CHANGED = new HashSet<>();

    private RecipeIndex() {
    }

    public static boolean isReady() {
        return ready;
    }

    public static int version() {
        return version;
    }

    /** 作っている途中の進み具合（0〜99）。 */
    public static int percent() {
        return total <= 0 ? 0 : (int) Math.min(99, building.size() * 100L / total);
    }

    /** このアイテムが完成品のレシピの数。 */
    public static int count(Item item) {
        return COUNTS.getOrDefault(item, 0);
    }

    /** まだ無ければ作り始める。何度呼んでもよい。 */
    public static void request() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        String now = mc.getLanguageManager().getSelected();
        if (!now.equals(language)) {
            invalidate(); // 言語を変えたら、名前を取り直す
            language = now;
        }
        if (ready || source != null || sorting != null) {
            return;
        }
        var manager = mc.level.getRecipeManager();
        total = manager.getRecipeIds().count();
        source = manager.getRecipeIds().iterator();
        building = new ArrayList<>((int) total);
        step(FIRST_NANOS);
    }

    /** 全部捨てる（レシピが丸ごと入れ替わった・ワールドから抜けた）。 */
    public static void invalidate() {
        rows = List.of();
        COUNTS.clear();
        ready = false;
        source = null;
        sorting = null;
        building = new ArrayList<>();
        NAMES.clear();
        POOL.clear();
        CHANGED.clear();
        total = 0;
        version++;
    }

    private static void step(long budget) {
        if (source != null) {
            long end = System.nanoTime() + budget;
            while (source.hasNext()) {
                ResourceLocation id = source.next();
                Minecraft.getInstance().level.getRecipeManager().byKey(id).ifPresent(r -> building.add(rowOf(id, r)));
                if (System.nanoTime() >= end) {
                    return;
                }
            }
            source = null;
            if (building.size() <= ASYNC_SORT) {
                building.sort(ORDER);
                finish(building);
            } else {
                List<Row> work = building;
                sorting = CompletableFuture.supplyAsync(() -> {
                    work.sort(ORDER);
                    return work;
                }, Util.backgroundExecutor());
            }
        } else if (sorting != null && sorting.isDone()) {
            List<Row> sorted = sorting.join();
            sorting = null;
            finish(sorted);
        }
    }

    private static void finish(List<Row> sorted) {
        rows = sorted;
        COUNTS.clear();
        for (Row row : sorted) {
            if (row.item() != null) {
                COUNTS.merge(row.item(), 1, Integer::sum);
            }
        }
        building = new ArrayList<>();
        NAMES.clear();
        POOL.clear();
        ready = true;
        version++;
        if (!CHANGED.isEmpty()) {
            List<ResourceLocation> ids = List.copyOf(CHANGED);
            CHANGED.clear();
            update(ids);
        }
    }

    /** 変わったレシピだけを直す。クライアントのレシピ一覧を入れ替えたあとに呼ぶ。 */
    public static void update(Collection<ResourceLocation> ids) {
        if (!ready) {
            if (source != null || sorting != null) {
                CHANGED.addAll(ids);
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Set<ResourceLocation> changed = new HashSet<>(ids);
        List<Row> added = new ArrayList<>();
        for (ResourceLocation id : changed) {
            mc.level.getRecipeManager().byKey(id).ifPresent(r -> added.add(rowOf(id, r)));
        }
        NAMES.clear();
        POOL.clear();
        added.sort(ORDER);

        // どちらも並んでいるので、順に混ぜるだけでよい
        List<Row> merged = new ArrayList<>(rows.size() + added.size());
        int next = 0;
        for (Row row : rows) {
            if (changed.contains(row.id())) {
                if (row.item() != null) {
                    COUNTS.computeIfPresent(row.item(), (k, n) -> n > 1 ? n - 1 : null);
                }
                continue;
            }
            while (next < added.size() && ORDER.compare(added.get(next), row) < 0) {
                merged.add(added.get(next++));
            }
            merged.add(row);
        }
        while (next < added.size()) {
            merged.add(added.get(next++));
        }
        for (Row row : added) {
            if (row.item() != null) {
                COUNTS.merge(row.item(), 1, Integer::sum);
            }
        }
        rows = merged;
        version++;
    }

    private static Row rowOf(ResourceLocation id, Recipe<?> recipe) {
        ItemStack out = resultOf(recipe);
        if (out.isEmpty()) {
            return new Row(id, null, null);
        }
        Item item = out.getItem();
        String name;
        try {
            if (!out.hasTag()) {
                name = NAMES.get(item);
                if (name == null) {
                    name = pooled(out.getHoverName().getString());
                    NAMES.put(item, name);
                }
            } else {
                name = pooled(out.getHoverName().getString()); // ポーションなど、中身で名前が変わるもの
            }
        } catch (RuntimeException e) {
            name = pooled(BuiltInRegistries.ITEM.getKey(item).toString());
        }
        return new Row(id, item, name);
    }

    private static String pooled(String s) {
        String old = POOL.putIfAbsent(s, s);
        return old != null ? old : s;
    }

    /** レシピの完成品（完成品を持たない特殊レシピは空）。 */
    public static ItemStack resultOf(Recipe<?> recipe) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return ItemStack.EMPTY;
        }
        try {
            ItemStack out = recipe.getResultItem(mc.level.registryAccess());
            return out == null ? ItemStack.EMPTY : out;
        } catch (Exception e) {
            return ItemStack.EMPTY;
        }
    }

    /** このアイテムが完成品のレシピ。 */
    public static List<Row> recipesFor(Item item, int limit) {
        List<Row> found = new ArrayList<>();
        if (count(item) == 0) {
            return found;
        }
        for (Row row : rows) {
            if (row.item() == item) {
                found.add(row);
                if (found.size() >= limit) {
                    break;
                }
            }
        }
        return found;
    }

    /** レシピID・完成品のID・完成品の名前のどれかに含まれているレシピを、先頭から limit 件まで。 */
    public static List<Row> search(String query, int limit) {
        String q = query.toLowerCase(Locale.ROOT).trim();
        if (q.isEmpty()) {
            return rows.subList(0, Math.min(limit, rows.size()));
        }
        boolean full = q.indexOf(':') >= 0;
        List<Row> found = new ArrayList<>();
        // 名前順に並んでいるので、同じ名前・同じアイテムが続く。1つ前の結果を使い回す
        String lastName = null;
        boolean nameHit = false;
        Item lastItem = null;
        boolean itemHit = false;
        for (Row row : rows) {
            if (row.name() != null && row.name() != lastName) {
                lastName = row.name();
                nameHit = lastName.toLowerCase(Locale.ROOT).contains(q);
            }
            if (row.item() != null && row.item() != lastItem) {
                lastItem = row.item();
                itemHit = contains(BuiltInRegistries.ITEM.getKey(lastItem), q, full);
            }
            if ((row.name() != null && nameHit) || (row.item() != null && itemHit) || contains(row.id(), q, full)) {
                found.add(row);
                if (found.size() >= limit) {
                    break;
                }
            }
        }
        return found;
    }

    private static boolean contains(ResourceLocation id, String q, boolean full) {
        return full ? id.toString().contains(q) : id.getPath().contains(q) || id.getNamespace().contains(q);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END && (source != null || sorting != null)) {
            step(TICK_NANOS);
        }
    }

    /** サーバーから全レシピが届き直した（参加・/reload）。 */
    @SubscribeEvent
    public static void onRecipesUpdated(RecipesUpdatedEvent event) {
        invalidate();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        invalidate();
    }
}
