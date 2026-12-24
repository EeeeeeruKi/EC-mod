package com.example.recipecraft.server;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.network.MarksPacket;
import com.example.recipecraft.network.RecipeSyncPacket;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.common.conditions.WithConditions;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 編集内容をワールドフォルダ内の recipecraft/overrides.json に保存し、サーバーの RecipeManager に反映する。
 * <p>
 * 「ファイルの内容」（{@link #load}）と「いま反映している内容」（{@link #applied()}）を分けて持つ。
 * 2つの差が「反映待ち」。上書き・削除した元のレシピは実体をそのまま覚えておき、元に戻すときはそれを返す
 * （JSONから作り直さないので、KubeJS などで作られたレシピや、読み込み条件つきのレシピも元どおりになる）。
 */
public final class RecipeStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** 1つのパケットで送るレシピの数。多いとパケットの大きさの上限を超えるので分ける。 */
    private static final int SYNC_BATCH = 500;
    /** 1つのパケットで送る材料アイテムの数の目安（大きなタグを使うレシピは、1件でもとても大きくなる）。 */
    private static final int SYNC_WEIGHT = 20000;

    /** いま反映している編集内容。 */
    private static Data applied = new Data();
    /** 反映中の編集済みレシピの実体。ほかのmodに入れ替えられていないかの確認にも使う。 */
    private static final Map<ResourceLocation, RecipeHolder<?>> APPLIED = new HashMap<>();
    /** 上書き・削除した元のレシピ。 */
    private static final Map<ResourceLocation, RecipeHolder<?>> ORIGINALS = new HashMap<>();
    /** 最後に反映した相手。/reload で新しくなったら ORIGINALS は使えない。 */
    private static WeakReference<RecipeManager> lastManager = new WeakReference<>(null);

    private RecipeStore() {
    }

    public static final class Data {
        public final Map<ResourceLocation, JsonObject> overrides = new LinkedHashMap<>();
        public final Set<ResourceLocation> removed = new LinkedHashSet<>();
        /** KubeJS の自動IDのレシピを編集したときの、元のレシピの指紋（{@link AutoIds}）。 */
        public final Map<ResourceLocation, String> origins = new LinkedHashMap<>();
        /** 元のレシピが今は見つからないので、反映していない編集（{@link AutoIds}）。 */
        public final List<AutoIds.Missing> missing = new ArrayList<>();

        public Data copy() {
            Data d = new Data();
            d.overrides.putAll(overrides);
            d.removed.addAll(removed);
            d.origins.putAll(origins);
            d.missing.addAll(missing);
            return d;
        }

        boolean sameAs(Data other) {
            return overrides.equals(other.overrides) && removed.equals(other.removed)
                    && origins.equals(other.origins) && missing.equals(other.missing);
        }

        public Set<ResourceLocation> ids() {
            Set<ResourceLocation> ids = new LinkedHashSet<>(overrides.keySet());
            ids.addAll(removed);
            return ids;
        }
    }

    /** サーバーの開始・停止時。前のワールドの状態を持ち越さない。 */
    public static void reset() {
        applied = new Data();
        APPLIED.clear();
        ORIGINALS.clear();
        lastManager = new WeakReference<>(null);
    }

    public static Data applied() {
        return applied;
    }

    /** 2つの内容で違いのあるレシピ。 */
    public static Set<ResourceLocation> diff(Data a, Data b) {
        Set<ResourceLocation> all = a.ids();
        all.addAll(b.ids());
        all.removeIf(id -> Objects.equals(a.overrides.get(id), b.overrides.get(id))
                && a.removed.contains(id) == b.removed.contains(id));
        return all;
    }

    // ---------------------------------------------------------------- ファイル

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("recipecraft").resolve("overrides.json");
    }

    private static Path previous(Path f) {
        return f.resolveSibling("overrides.json.bak");
    }

    public static String pretty(JsonElement json) {
        return GSON.toJson(json);
    }

    /**
     * ファイルの内容を読む。
     * 壊れていて読めないときは、壊れたファイルを別名で残し、1つ前の内容（.bak）を使う
     * （空の内容として扱うと、次の保存で編集がすべて消えてしまうため）。
     *
     * @throws IOException ファイルを開けなかったとき（壊れているのとは違うので、何も変更しない）
     */
    public static Data load(MinecraftServer server) throws IOException {
        Path f = file(server);
        if (!Files.exists(f)) {
            return new Data();
        }
        String text = Files.readString(f, StandardCharsets.UTF_8);
        try {
            return parseData(text);
        } catch (RuntimeException ex) {
            Path broken = f.resolveSibling("overrides.json.broken-" + System.currentTimeMillis());
            RecipeCraft.LOGGER.error("{} is broken; keeping it as {} and using the previous version",
                    f, broken.getFileName(), ex);
            Files.copy(f, broken, StandardCopyOption.REPLACE_EXISTING);
            Data data = new Data();
            Path bak = previous(f);
            if (Files.exists(bak)) {
                try {
                    data = parseData(Files.readString(bak, StandardCharsets.UTF_8));
                } catch (RuntimeException ex2) {
                    RecipeCraft.LOGGER.error("{} is broken too", bak, ex2);
                }
            }
            write(f, data); // 直した内容で書き直す（.bak は変えない）
            return data;
        }
    }

    private static Data parseData(String text) {
        Data data = new Data();
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        if (root.has("overrides")) {
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("overrides").entrySet()) {
                ResourceLocation id = ResourceLocation.tryParse(e.getKey());
                if (id != null && e.getValue().isJsonObject()) {
                    data.overrides.put(id, e.getValue().getAsJsonObject());
                }
            }
        }
        if (root.has("removed")) {
            for (JsonElement el : root.getAsJsonArray("removed")) {
                ResourceLocation id = ResourceLocation.tryParse(el.getAsString());
                if (id != null && !data.overrides.containsKey(id)) {
                    data.removed.add(id);
                }
            }
        }
        if (root.has("origins")) {
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("origins").entrySet()) {
                ResourceLocation id = ResourceLocation.tryParse(e.getKey());
                if (id != null) {
                    data.origins.put(id, e.getValue().getAsString());
                }
            }
        }
        if (root.has("missing")) {
            for (JsonElement el : root.getAsJsonArray("missing")) {
                JsonObject o = el.getAsJsonObject();
                ResourceLocation id = ResourceLocation.tryParse(o.get("id").getAsString());
                if (id != null) {
                    data.missing.add(new AutoIds.Missing(id, o.get("origin").getAsString(),
                            o.has("recipe") ? o.getAsJsonObject("recipe") : null));
                }
            }
        }
        return data;
    }

    public static void save(MinecraftServer server, Data data) throws IOException {
        AutoIds.pin(server, data);
        Path f = file(server);
        Files.createDirectories(f.getParent());
        if (Files.exists(f)) {
            Files.copy(f, previous(f), StandardCopyOption.REPLACE_EXISTING);
        }
        write(f, data);
    }

    private static void write(Path f, Data data) throws IOException {
        JsonObject root = new JsonObject();
        JsonObject overrides = new JsonObject();
        data.overrides.forEach((id, json) -> overrides.add(id.toString(), json));
        root.add("overrides", overrides);
        JsonArray removed = new JsonArray();
        data.removed.forEach(id -> removed.add(id.toString()));
        root.add("removed", removed);
        if (!data.origins.isEmpty()) {
            JsonObject origins = new JsonObject();
            data.origins.forEach((id, print) -> origins.addProperty(id.toString(), print));
            root.add("origins", origins);
        }
        if (!data.missing.isEmpty()) {
            JsonArray missing = new JsonArray();
            for (AutoIds.Missing m : data.missing) {
                JsonObject o = new JsonObject();
                o.addProperty("id", m.id().toString());
                o.addProperty("origin", m.origin());
                if (m.json() != null) {
                    o.add("recipe", m.json());
                }
                missing.add(o);
            }
            root.add("missing", missing);
        }

        Path tmp = f.resolveSibling("overrides.json.tmp");
        // 書いた内容をディスクまで届けてから入れ替える（直後に落ちても空のファイルにならないように）
        try (FileChannel channel = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer bytes = StandardCharsets.UTF_8.encode(GSON.toJson(root));
            while (bytes.hasRemaining()) {
                channel.write(bytes);
            }
            channel.force(true);
        }
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
    }

    // ---------------------------------------------------------------- レシピのJSON

    /** データパック/mod が持つ元のレシピJSONを読む（JSONが無いレシピは empty）。 */
    public static Optional<JsonObject> readOriginal(MinecraftServer server, ResourceLocation id) {
        ResourceLocation path = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "recipe/" + id.getPath() + ".json");
        return server.getResourceManager().getResource(path).flatMap(res -> {
            try (BufferedReader reader = res.openAsReader()) {
                return Optional.of(JsonParser.parseReader(reader).getAsJsonObject());
            } catch (Exception e) {
                return Optional.empty();
            }
        });
    }

    /** 読み込み条件（タグが空かどうかなど）を、いまサーバーにあるタグで調べる。 */
    private static ICondition.IContext conditionContext(MinecraftServer server) {
        return new ICondition.IContext() {
            @Override
            public <T> Map<ResourceLocation, Collection<Holder<T>>> getAllTags(ResourceKey<? extends Registry<T>> key) {
                Map<ResourceLocation, Collection<Holder<T>>> tags = new HashMap<>();
                server.registryAccess().registry(key).ifPresent(registry ->
                        registry.getTags().forEach(p -> tags.put(p.getFirst().location(), p.getSecond().stream().toList())));
                return tags;
            }
        };
    }

    /**
     * レシピJSONから RecipeHolder を作る（1.21 では RecipeManager.fromJson が無いので、Recipe の Codec で読む）。
     * 読み込み条件（neoforge:conditions）を満たさない場合は empty。形が不正なら例外。
     */
    public static Optional<RecipeHolder<?>> parse(MinecraftServer server, ResourceLocation id, JsonObject json) {
        RegistryOps<JsonElement> ops = new ConditionalOps<>(
                RegistryOps.create(JsonOps.INSTANCE, server.registryAccess()), conditionContext(server));
        Optional<WithConditions<Recipe<?>>> decoded =
                Recipe.CONDITIONAL_CODEC.parse(ops, json).getOrThrow(JsonParseException::new);
        return decoded.map(w -> new RecipeHolder<>(id, w.carrier()));
    }

    /** JSONを検証する。不正なら例外を投げる。 */
    public static void validate(MinecraftServer server, ResourceLocation id, JsonObject json) {
        if (parse(server, id, json).isEmpty()) {
            throw new IllegalArgumentException("recipe conditions are not met");
        }
    }


    // ---------------------------------------------------------------- 反映

    /** 最後に当てた編集が、今もサーバーのレシピに残っているか（ほかのmodが一覧を入れ替えると false になる）。 */
    public static boolean stillApplied(MinecraftServer server) {
        RecipeManager manager = server.getRecipeManager();
        for (Map.Entry<ResourceLocation, RecipeHolder<?>> e : APPLIED.entrySet()) {
            Optional<? extends RecipeHolder<?>> current = manager.byKey(e.getKey());
            if (current.isEmpty() || current.get() != e.getValue()) {
                return false;
            }
        }
        for (ResourceLocation id : applied.removed) {
            if (manager.byKey(id).isPresent()) {
                return false;
            }
        }
        return true;
    }

    /** 編集していない状態のレシピ（ほかのmodやKubeJSが変えたものは、変えたあと）。無ければ null。 */
    @Nullable
    public static RecipeHolder<?> original(MinecraftServer server, ResourceLocation id) {
        RecipeManager manager = server.getRecipeManager();
        RecipeHolder<?> now = manager.byKey(id).orElse(null);
        if (lastManager.get() != manager) {
            return now; // まだ編集を当てていない
        }
        RecipeHolder<?> original = ORIGINALS.get(id);
        return original != null ? original : now == APPLIED.get(id) ? null : now;
    }

    /** 編集していない状態のレシピすべて。 */
    static List<RecipeHolder<?>> originals(MinecraftServer server) {
        boolean fresh = lastManager.get() != server.getRecipeManager();
        List<RecipeHolder<?>> list = new ArrayList<>(fresh ? List.of() : ORIGINALS.values());
        for (RecipeHolder<?> recipe : server.getRecipeManager().getRecipes()) {
            if (fresh || APPLIED.get(recipe.id()) != recipe) {
                list.add(recipe);
            }
        }
        return list;
    }

    /** 読み込んだバックアップの編集を、いまのレシピのIDに合わせる。 */
    static Data fitToCurrent(MinecraftServer server, Data data) {
        return AutoIds.remap(server, data);
    }

    /** RecipeCrafter で変えた・作ったレシピとして、いま当たっているか。 */
    public static boolean isEdited(ResourceLocation id) {
        return APPLIED.containsKey(id);
    }

    public static Set<ResourceLocation> editedIds() {
        return Collections.unmodifiableSet(APPLIED.keySet());
    }

    /**
     * レシピが読み込み直されていたら（起動・/reload）、KubeJS の自動IDのズレに合わせて編集のIDを付け替える。
     * ファイルの内容（反映待ちも含む）といま反映している内容の両方を直す。編集を当てる前に呼ぶこと。
     */
    private static Data rebase(MinecraftServer server, Data data) throws IOException {
        if (lastManager.get() == server.getRecipeManager()) {
            return data;
        }
        applied = AutoIds.remap(server, applied);
        Data moved = AutoIds.remap(server, data);
        // 前の版で編集したものには指紋が無いので、ここで付ける
        if (AutoIds.pin(server, moved) | moved != data) {
            write(file(server), moved);
        }
        return moved;
    }

    /** ファイルの内容を反映する（反映待ちもすべて反映される）。変わったレシピを返す。クライアントへは送らない。 */
    public static Set<ResourceLocation> applyFile(MinecraftServer server) throws IOException {
        Data data = rebase(server, load(server));
        Set<ResourceLocation> changed = diff(applied, data);
        apply(server, data);
        return changed;
    }

    /** いま反映している内容を当て直す（/reload のあとや、ほかのmodに消されたとき）。反映待ちは反映待ちのまま。 */
    public static void reapply(MinecraftServer server) {
        if (lastManager.get() != server.getRecipeManager()) {
            try {
                rebase(server, load(server));
            } catch (IOException | RuntimeException e) {
                RecipeCraft.LOGGER.error("Could not update the saved recipe edits after a reload", e);
            }
        }
        apply(server, applied);
    }

    private static void apply(MinecraftServer server, Data data) {
        RecipeManager manager = server.getRecipeManager();
        if (lastManager.get() != manager) {
            APPLIED.clear();
            ORIGINALS.clear();
            lastManager = new WeakReference<>(manager);
        }

        Map<ResourceLocation, RecipeHolder<?>> result = new LinkedHashMap<>();
        for (RecipeHolder<?> recipe : manager.getRecipes()) {
            ResourceLocation id = recipe.id();
            if (APPLIED.get(id) == recipe) {
                continue; // 前に当てた編集。元のレシピは ORIGINALS にある
            }
            ORIGINALS.remove(id);
            if (data.removed.contains(id) || data.overrides.containsKey(id)) {
                ORIGINALS.put(id, recipe);
            } else {
                result.put(id, recipe);
            }
        }
        // 編集をやめたレシピは元に戻す（新規作成したレシピは元が無いので、そのまま無くなる）
        ORIGINALS.entrySet().removeIf(e -> {
            if (data.removed.contains(e.getKey()) || data.overrides.containsKey(e.getKey())) {
                return false;
            }
            result.put(e.getKey(), e.getValue());
            return true;
        });

        // 内容が変わっていない編集は、前に作ったものをそのまま使う（1件の保存で、全部の編集を読み直さないように）
        Map<ResourceLocation, RecipeHolder<?>> before = new HashMap<>(APPLIED);
        APPLIED.clear();
        for (Map.Entry<ResourceLocation, JsonObject> e : data.overrides.entrySet()) {
            ResourceLocation id = e.getKey();
            RecipeHolder<?> same = before.get(id);
            if (same != null && e.getValue().equals(applied.overrides.get(id))) {
                result.put(id, same);
                APPLIED.put(id, same);
                continue;
            }
            try {
                RecipeHolder<?> recipe = parse(server, id, e.getValue())
                        .orElseThrow(() -> new IllegalStateException("recipe conditions are not met"));
                result.put(id, recipe);
                APPLIED.put(id, recipe);
            } catch (Exception ex) {
                // 使えない編集（必要なmodを外したなど）。レシピごと消えないように、元のレシピを使う
                RecipeCraft.LOGGER.error("Skipping invalid edited recipe {}", id, ex);
                if (ORIGINALS.containsKey(id)) {
                    result.put(id, ORIGINALS.get(id));
                }
            }
        }
        manager.replaceRecipes(result.values());
        applied = data.copy();
        RecipeCraft.LOGGER.info("Applied {} edited and {} removed recipes", APPLIED.size(), data.removed.size());
        com.example.recipecraft.compat.ModRecipeCaches.invalidate(); // Mekanism などが古いレシピを使い続けないように
    }

    /**
     * 変更のあったレシピだけを全プレイヤーに送る。
     * <p>
     * タグは送らない。そのため JEI/EMI の全体再読み込みは起きず、クライアント側で該当レシピだけが入れ替わる。
     */
    public static void sync(MinecraftServer server, Collection<ResourceLocation> ids) {
        RecipeManager manager = server.getRecipeManager();
        List<ResourceLocation> batch = new ArrayList<>();
        List<RecipeHolder<?>> added = new ArrayList<>();
        int weight = 0;
        for (ResourceLocation id : ids) {
            RecipeHolder<?> recipe = manager.byKey(id).orElse(null);
            int w = recipe == null ? 1 : weight(recipe.value());
            if (!batch.isEmpty() && (batch.size() >= SYNC_BATCH || weight + w > SYNC_WEIGHT)) {
                PacketDistributor.sendToAllPlayers(new RecipeSyncPacket(batch, added));
                syncMarks(server, batch);
                batch = new ArrayList<>();
                added = new ArrayList<>();
                weight = 0;
            }
            batch.add(id);
            if (recipe != null) {
                added.add(recipe);
            }
            weight += w;
        }
        if (!batch.isEmpty()) {
            PacketDistributor.sendToAllPlayers(new RecipeSyncPacket(batch, added));
            syncMarks(server, batch);
        }
    }

    /** 「RecipeCrafterによるレシピ」の印を送る数（1回分）。 */
    private static final int MARKS_BATCH = 2000;

    /** 参加したとき・/reload のとき: 変えたレシピのIDを全部送る。 */
    public static void sendMarks(ServerPlayer player) {
        List<ResourceLocation> all = new ArrayList<>(APPLIED.keySet());
        for (int i = 0; i == 0 || i < all.size(); i += MARKS_BATCH) {
            MarksPacket.send(player, new MarksPacket(i == 0,
                    new ArrayList<>(all.subList(i, Math.min(all.size(), i + MARKS_BATCH))), List.of()));
        }
    }

    /** 変わったレシピの分だけ、印を全員に送る。 */
    private static void syncMarks(MinecraftServer server, List<ResourceLocation> ids) {
        List<ResourceLocation> on = new ArrayList<>();
        List<ResourceLocation> off = new ArrayList<>();
        for (ResourceLocation id : ids) {
            (APPLIED.containsKey(id) ? on : off).add(id);
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            MarksPacket.send(player, new MarksPacket(false, on, off));
        }
    }

    private static int weight(Recipe<?> recipe) {
        int n = 1;
        try {
            for (Ingredient ingredient : recipe.getIngredients()) {
                n += ingredient.getItems().length;
            }
        } catch (RuntimeException e) {
            n += 100;
        }
        return n;
    }
}
