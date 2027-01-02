package com.example.recipecraft.client.visual;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 作業台モード用のレシピデータ。JSON との相互変換を行う。
 * 対応: 作業台（形あり/形なし）、かまど/溶鉱炉/燻製器/焚き火、石切台、鍛冶台（変換/装飾）、金床（RecipeCraft独自）。
 * 他mod（入っているときだけ）: Mekanism、Create、AE2、Farmer's Delight、Immersive Engineering、Botania、Thermal。
 * 未知のキー（group, category, conditions など）はそのまま保持する。
 * <p>
 * 1.21 のレシピJSON形式: 完成品は {@code {"id": "...", "count": n}}（かまど・石切台も）、石切台の個数も完成品の中に入る。
 */
public class VisualRecipe {
    /** true なら 1.21 のJSON形式（完成品は "id"）。 */
    private static final boolean MODERN = true;
    private static final String RESULT_KEY = MODERN ? "id" : "item";
    /** Create の処理時間のキー（1.21 版の Create 6 は snake_case）。 */
    private static final String CREATE_TIME_KEY = MODERN ? "processing_time" : "processingTime";
    /** Create の必要な熱のキー。 */
    private static final String CREATE_HEAT_KEY = MODERN ? "heat_requirement" : "heatRequirement";
    /** Create の必要な熱（なし → 加熱 → 超加熱）。 */
    public static final List<String> HEAT_LEVELS = List.of("none", "heated", "superheated");
    /** 副産物の数の上限（作業台モードで編集できる数）。 */
    public static final int MAX_BYPRODUCTS = 8;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Set<String> MANAGED = Set.of(
            "type", "pattern", "key", "ingredients", "ingredient", "result", "count", "experience", "cookingtime",
            "template", "base", "addition", "left", "right", "right_count", "cost",
            "input", "output", "results", "processingTime", "processing_time", "mode",
            "mainInput", "main_input", "extraInput", "extra_input", "mainOutput", "main_output",
            "mold", "energy", "mana", "heatRequirement", "heat_requirement");
    /** 形ありレシピの記号（メカニカルクラフトは材料の種類が多いことがあるので多めに）。 */
    private static final String KEY_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final String[] SMITHING_KEYS = {"template", "base", "addition"};
    private static final String[] INSCRIBER_KEYS = {"top", "middle", "bottom"};
    /** 枠の数（メカニカルクラフトの 9×9 が最大）。 */
    public static final int GRID_SIZE = 81;
    /** 料理鍋の材料の枠の数と、容器の枠の番号。 */
    public static final int POT_INPUTS = 6;
    public static final int CONTAINER_SLOT = 6;
    /** 料理鍋の容器の、読み込んだときの書き方。 */
    private JsonObject containerJson;

    public enum Family {
        CRAFTING(9, 3), COOKING(1, 0), STONECUTTING(1, 0), SMITHING(3, 0), ANVIL(2, 0),
        /** Create のメカニカルクラフト（最大 9×9）。 */
        MECH_CRAFTING(81, 9),
        /** 材料1つ → 完成品（Mekanism・Create の加工、AE2 の充電器）。 */
        PROCESS(1, 0),
        /** AE2 の刻印機（上・中央・下）。 */
        INSCRIBER(3, 0),
        /** 材料2つ → 完成品（Mekanism の結合機、IE の金属プレス機、Create のデプロイヤーなど）。 */
        DUAL(2, 0),
        /** 材料いくつか（最大9、形なし）→ 完成品（Create の混合・圧縮）。 */
        MULTI(9, 0),
        /** Farmer's Delight の料理鍋（材料6つ・形なし＋容器1つ）。 */
        POT(7, 0);

        public final int inputs;
        /** 形のある枠の幅（形のない枠なら 0）。 */
        public final int width;

        Family(int inputs, int width) {
            this.inputs = inputs;
            this.width = width;
        }
    }

    /** 加工レシピのJSONの書き方。 */
    public enum Style {
        NONE,
        /** {"input": ..., "output": ...} */
        MEKANISM,
        /** {"ingredients": [...], "results": [...]} */
        CREATE,
        /** {"ingredient": ..., "result": ...} */
        AE2,
        /** {"ingredients": [...], "result": [...], "tool": ...} */
        FARMERS_DELIGHT,
        /** Farmer's Delight の料理鍋: {"ingredients": [...], "result": ..., "container": ...} */
        FD_POT,
        /** {"input": ..., "result": ..., "energy": n} */
        IMMERSIVE,
        /** {"input": ..., "output": ..., "mana": n} */
        BOTANIA,
        /** {"ingredient": ..., "result": [...], "energy": n}（1.20.1 のみ） */
        THERMAL
    }

    public enum Kind {
        SHAPED("minecraft:crafting_shaped", Family.CRAFTING, 0),
        SHAPELESS("minecraft:crafting_shapeless", Family.CRAFTING, 0),
        SMELTING("minecraft:smelting", Family.COOKING, 200),
        BLASTING("minecraft:blasting", Family.COOKING, 100),
        SMOKING("minecraft:smoking", Family.COOKING, 100),
        CAMPFIRE("minecraft:campfire_cooking", Family.COOKING, 600),
        STONECUTTING("minecraft:stonecutting", Family.STONECUTTING, 0),
        SMITHING_TRANSFORM("minecraft:smithing_transform", Family.SMITHING, 0),
        SMITHING_TRIM("minecraft:smithing_trim", Family.SMITHING, 0),
        ANVIL("recipecraft:anvil", Family.ANVIL, 0),
        // ---- 他mod（そのmodが入っているときだけ選べる）
        MEK_ENRICHING("mekanism:enriching", Family.PROCESS, 0, "mekanism", Style.MEKANISM),
        MEK_CRUSHING("mekanism:crushing", Family.PROCESS, 0, "mekanism", Style.MEKANISM),
        MEK_SMELTING("mekanism:smelting", Family.PROCESS, 0, "mekanism", Style.MEKANISM),
        CREATE_MECHANICAL_CRAFTING("create:mechanical_crafting", Family.MECH_CRAFTING, 0, "create", Style.NONE),
        CREATE_PRESSING("create:pressing", Family.PROCESS, 0, "create", Style.CREATE),
        CREATE_CRUSHING("create:crushing", Family.PROCESS, 250, "create", Style.CREATE),
        CREATE_MILLING("create:milling", Family.PROCESS, 100, "create", Style.CREATE),
        CREATE_CUTTING("create:cutting", Family.PROCESS, 100, "create", Style.CREATE),
        CREATE_SPLASHING("create:splashing", Family.PROCESS, 0, "create", Style.CREATE),
        CREATE_HAUNTING("create:haunting", Family.PROCESS, 0, "create", Style.CREATE),
        AE2_INSCRIBER("ae2:inscriber", Family.INSCRIBER, 0, "ae2", Style.NONE),
        AE2_CHARGER("ae2:charger", Family.PROCESS, 0, "ae2", Style.AE2),
        MEK_SAWING("mekanism:sawing", Family.PROCESS, 0, "mekanism", Style.MEKANISM),
        MEK_COMBINING("mekanism:combining", Family.DUAL, 0, "mekanism", Style.MEKANISM),
        CREATE_SANDPAPER("create:sandpaper_polishing", Family.PROCESS, 0, "create", Style.CREATE),
        CREATE_DEPLOYING("create:deploying", Family.DUAL, 0, "create", Style.CREATE),
        CREATE_ITEM_APPLICATION("create:item_application", Family.DUAL, 0, "create", Style.CREATE),
        CREATE_MIXING("create:mixing", Family.MULTI, 0, "create", Style.CREATE),
        CREATE_COMPACTING("create:compacting", Family.MULTI, 0, "create", Style.CREATE),
        FD_CUTTING("farmersdelight:cutting", Family.PROCESS, 0, "farmersdelight", Style.FARMERS_DELIGHT),
        FD_COOKING("farmersdelight:cooking", Family.POT, 200, "farmersdelight", Style.FD_POT),
        IE_CRUSHER("immersiveengineering:crusher", Family.PROCESS, 3000, "immersiveengineering", Style.IMMERSIVE),
        IE_METAL_PRESS("immersiveengineering:metal_press", Family.DUAL, 2400, "immersiveengineering", Style.IMMERSIVE),
        IE_SAWMILL("immersiveengineering:sawmill", Family.PROCESS, 800, "immersiveengineering", Style.IMMERSIVE),
        BOTANIA_MANA_INFUSION("botania:mana_infusion", Family.PROCESS, 1000, "botania", Style.BOTANIA),
        THERMAL_PULVERIZER("thermal:pulverizer", Family.PROCESS, 0, "thermal_expansion", Style.THERMAL),
        THERMAL_SAWMILL("thermal:sawmill", Family.PROCESS, 0, "thermal_expansion", Style.THERMAL),
        THERMAL_FURNACE("thermal:furnace", Family.PROCESS, 0, "thermal_expansion", Style.THERMAL);

        public final String type;
        public final Family family;
        /** かまど系は調理時間、Create は処理時間の初期値（0 なら時間を書かない）。 */
        public final int defaultCookTime;
        /** このレシピを使うmod（バニラなら null）。 */
        public final String modId;
        public final Style style;

        Kind(String type, Family family, int defaultCookTime) {
            this(type, family, defaultCookTime, null, Style.NONE);
        }

        Kind(String type, Family family, int defaultCookTime, String modId, Style style) {
            this.type = type;
            this.family = family;
            this.defaultCookTime = defaultCookTime;
            this.modId = modId;
            this.style = style;
        }

        public String translationKey() {
            return "recipecraft.kind." + name().toLowerCase(Locale.ROOT);
        }

        /** 鍛冶台（装飾）は完成品を持たない（防具に装飾が付くだけ）。 */
        public boolean hasOutput() {
            return this != SMITHING_TRIM;
        }

        /** 個数を指定できる材料の枠の数（前から）。 */
        public int countedSlots() {
            return switch (style) {
                case MEKANISM -> family == Family.DUAL ? 2 : 1;
                case IMMERSIVE -> family == Family.DUAL ? 1 : 0; // 粉砕機・製材機は個数を指定できない
                case THERMAL -> 1;
                default -> 0;
            };
        }

        /** 経験値と調理時間を指定できる（かまど系と料理鍋）。 */
        public boolean hasCookSettings() {
            return family == Family.COOKING || family == Family.POT;
        }

        /** 形のない材料の枠の数（料理鍋は容器の枠を除く）。 */
        public int materialSlots() {
            return this == FD_COOKING ? POT_INPUTS : family.inputs;
        }

        public boolean hasInputCount() {
            return countedSlots() > 0;
        }

        /** 数値の設定（処理時間・エネルギー・マナ）のJSONのキー。無ければ null。 */
        public String paramKey() {
            return switch (style) {
                case CREATE -> defaultCookTime > 0 ? CREATE_TIME_KEY : null;
                case IMMERSIVE, THERMAL -> "energy";
                case BOTANIA -> "mana";
                default -> null;
            };
        }

        public String paramLabel() {
            return switch (style) {
                case CREATE -> "gui.recipecraft.process_time";
                case IMMERSIVE, THERMAL -> "gui.recipecraft.energy";
                case BOTANIA -> "gui.recipecraft.mana";
                default -> "";
            };
        }

        public boolean hasParam() {
            return paramKey() != null;
        }

        /** 処理時間（Create）。互換のため残している。 */
        public boolean hasProcessTime() {
            return style == Style.CREATE && hasParam();
        }

        /** 材料の枠の役割（翻訳キーの末尾）。役割が無ければ null。 */
        public String role(int index) {
            return switch (this) {
                case FD_COOKING -> index == CONTAINER_SLOT ? "container" : null;
                case MEK_COMBINING -> index == 0 ? "main" : "extra";
                case IE_METAL_PRESS -> index == 0 ? "input" : "mold";
                case CREATE_DEPLOYING, CREATE_ITEM_APPLICATION -> index == 0 ? "target" : "held";
                default -> family == Family.INSCRIBER ? new String[]{"top", "middle", "bottom"}[index] : null;
            };
        }

        /** 副産物（2つ目以降の完成品）と確率を編集できる（Create）。 */
        public boolean editsByproducts() {
            return style == Style.CREATE;
        }

        /**
         * 副産物の数の上限。1.21 の Create は、完成品が種類ごとの上限を超えるレシピを読み込まない
         * （1.20.1 は警告を出すだけで、そのまま使える）。
         */
        public int byproductLimit() {
            return switch (this) {
                case CREATE_SANDPAPER -> 0; // 紙やすりは1つ目の完成品しか出ない
                case CREATE_PRESSING -> MODERN ? 1 : Integer.MAX_VALUE;
                case CREATE_CRUSHING -> MODERN ? 6 : Integer.MAX_VALUE;
                case CREATE_SPLASHING, CREATE_HAUNTING -> MODERN ? 11 : Integer.MAX_VALUE;
                default -> !editsByproducts() ? 0 : MODERN ? 3 : Integer.MAX_VALUE;
            };
        }

        /** 作業台モードで足せる副産物の数。 */
        public int maxByproducts() {
            return Math.min(MAX_BYPRODUCTS, byproductLimit());
        }

        /** 完成品の個数の上限。1.20.1 の AE2 のチャージャーは、個数を書いても1個しか出ない。 */
        public int maxResult() {
            return this == AE2_CHARGER && !MODERN ? 1 : 64;
        }

        /** 必要な熱を指定できる（Create の混合・圧縮）。 */
        public boolean hasHeat() {
            return this == CREATE_MIXING || this == CREATE_COMPACTING;
        }

        /** 完成品にタグを使える（IE のみ）。 */
        public boolean allowsTagResult() {
            return style == Style.IMMERSIVE;
        }

        /** そのmodが入っているか（バニラは常に true）。 */
        public boolean isAvailable() {
            return modId == null || ModList.get().isLoaded(modId);
        }

        /** 選べる種類（入っているmodの分だけ）。今の種類は必ず含める。 */
        public static List<Kind> available(Kind current) {
            List<Kind> list = new ArrayList<>();
            for (Kind k : values()) {
                if (k == current || k.isAvailable()) {
                    list.add(k);
                }
            }
            return list;
        }

        static Kind byType(String type) {
            for (Kind k : values()) {
                if (k.type.equals(type)) {
                    return k;
                }
            }
            return null;
        }
    }

    /** 材料1つ分。アイテムかタグのどちらか。 */
    public record Ingr(boolean tag, ResourceLocation id) {
        public static Ingr item(ResourceLocation id) {
            return new Ingr(false, id);
        }

        public static Ingr ofTag(ResourceLocation id) {
            return new Ingr(true, id);
        }

        JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty(tag ? "tag" : "item", id.toString());
            return o;
        }
    }

    /** 作業台モードで扱えないレシピ。 */
    public static class UnsupportedRecipeException extends Exception {
        public final Component reason;

        UnsupportedRecipeException(Component reason) {
            super(reason.getString());
            this.reason = reason;
        }
    }

    /** 保存に必要なものが足りない。 */
    public static class InvalidRecipeException extends Exception {
        public final String messageKey;
        public final Object[] args;

        InvalidRecipeException(String messageKey, Object... args) {
            super(messageKey);
            this.messageKey = messageKey;
            this.args = args;
        }
    }

    public Kind kind = Kind.SHAPED;
    /**
     * 材料の枠。作業台は 0〜8（左上から横向き、幅3）、メカニカルクラフトは 0〜80（幅9）。
     * かまど・石切台・加工は 0、鍛冶台は 0=テンプレート 1=ベース 2=追加素材、金床は 0=左 1=右、刻印機は 0=上 1=中央 2=下。
     */
    public final Ingr[] grid = new Ingr[GRID_SIZE];
    public ResourceLocation result;
    public int count = 1;
    public JsonObject resultExtra = new JsonObject();
    public float experience = 0.1f;
    /** かまど系の調理時間。Create では処理時間（0 なら書かない）。 */
    public int cookTime = 200;
    /** 金床: 右の枠で消費する個数。 */
    public int rightCount = 1;
    /** 金床: 必要な経験値レベル。 */
    public int anvilCost = 5;
    /** 副産物1つ分（Create）。 */
    public static final class Byproduct {
        public ResourceLocation id;
        public int count = 1;
        /** 0〜1。1 なら必ず出る。 */
        public float chance = 1f;
        /** そのほかのキー（そのまま残す）。 */
        JsonObject extra = new JsonObject();
    }

    /** 副産物（Create）。編集できない形（液体など）のときは extraResults にそのまま残し、こちらは空。 */
    public final List<Byproduct> byproducts = new ArrayList<>();
    /** Create の必要な熱（"none" / "heated" / "superheated"）。 */
    public String heat = "none";

    /** 材料の個数（Mekanism・IE の金属プレス機・Thermal）。枠ごと（前から3つ分）。 */
    public final int[] counts = {1, 1, 1};
    /** 完成品がタグか（IE のみ。例: #forge:dusts/iron）。 */
    public boolean resultTag = false;
    /** Farmer's Delight 1.21: 完成品の外側（確率 chance など）。 */
    private JsonObject resultOuter = new JsonObject();
    /** Thermal: 完成品が配列ではなく1つだけの形で書かれていた（そのまま同じ形で書く）。 */
    private boolean singleResult = false;
    /** Create: 2つ目以降の完成品（確率つきの副産物など）。編集はせず、そのまま残す。 */
    public JsonArray extraResults = new JsonArray();
    /** AE2 刻印機: "inscribe"（上下の型は残る）か "press"（すべて消費）。 */
    public String inscriberMode = "inscribe";
    /** Create の混合・圧縮: 処理時間。作業台モードでは編集せず、そのまま残す（0 なら書かない）。 */
    private int keptTime = 0;
    private JsonObject base = new JsonObject();
    private Kind originalKind;

    public static String pretty(JsonElement json) {
        return GSON.toJson(json);
    }

    public boolean isEmpty() {
        if (result != null) {
            return false;
        }
        for (Ingr i : grid) {
            if (i != null) {
                return false;
            }
        }
        return true;
    }

    public void setKind(Kind newKind) {
        int oldW = kind.family.width;
        int newW = newKind.family.width;
        if (oldW > 0 && newW > 0 && oldW != newW) {
            // 作業台 ⇔ メカニカルクラフト: 位置を保ったまま移す（はみ出す分は消える）
            Ingr[] old = grid.clone();
            Arrays.fill(grid, null);
            for (int r = 0; r < oldW; r++) {
                for (int c = 0; c < oldW; c++) {
                    if (r < newW && c < newW) {
                        grid[r * newW + c] = old[r * oldW + c];
                    }
                }
            }
        } else if (newW == 0 || oldW == 0) {
            // 置いてある材料を前から詰め直す
            List<Ingr> placed = new ArrayList<>();
            for (int i = 0; i < grid.length; i++) {
                if (grid[i] != null && !(kind == Kind.FD_COOKING && i == CONTAINER_SLOT)) {
                    placed.add(grid[i]); // 料理鍋の容器は材料ではないので持っていかない
                }
            }
            Arrays.fill(grid, null);
            // 刻印機は中央が必須なので、中央 → 上 → 下 の順に置く
            int[] order = newKind.family == Family.INSCRIBER ? new int[]{1, 0, 2} : null;
            for (int i = 0; i < Math.min(placed.size(), newKind.materialSlots()); i++) {
                grid[order == null ? i : order[i]] = placed.get(i);
            }
        }
        for (int i = newKind.countedSlots(); i < counts.length; i++) {
            counts[i] = 1;
        }
        if (resultTag && !newKind.allowsTagResult()) {
            result = null; // タグの完成品は IE 以外では使えない
            resultTag = false;
        }
        if (newKind.style != kind.style) {
            // 書き方の違うmodへ変えたときは、前のmodの形のまま残している副産物などは持っていけない
            extraResults = new JsonArray();
            byproducts.clear();
            resultOuter = new JsonObject();
            resultExtra.remove("chance");
            singleResult = false;
            heat = "none";
        }
        count = Math.min(count, newKind.maxResult());
        // 時間などの数値: 同じ意味の数値（かまど系どうし、同じキーどうし）で、初期値から変えていたら引き継ぐ
        String oldKey = kind.hasCookSettings() ? "cookingtime" : kind.paramKey();
        String newKey = newKind.hasCookSettings() ? "cookingtime" : newKind.paramKey();
        if (newKey != null && (!newKey.equals(oldKey) || cookTime == kind.defaultCookTime)) {
            cookTime = newKind.defaultCookTime;
        }
        kind = newKind;
    }

    // ------------------------------------------------------------------ JSON → 枠

    public static VisualRecipe fromJson(JsonObject json) throws UnsupportedRecipeException {
        String typeStr = json.has("type") ? json.get("type").getAsString() : "";
        ResourceLocation typeId = ResourceLocation.tryParse(typeStr);
        Kind kind = typeId == null ? null : Kind.byType(typeId.toString());
        if (kind == null) {
            throw new UnsupportedRecipeException(Component.translatable("recipecraft.reason.type", typeStr));
        }

        VisualRecipe r = new VisualRecipe();
        r.kind = kind;
        r.originalKind = kind;
        r.cookTime = kind.defaultCookTime;
        try {
            r.parseBody(json);
        } catch (UnsupportedRecipeException e) {
            throw e;
        } catch (RuntimeException e) {
            throw unsupported("recipecraft.reason.format");
        }
        for (Map.Entry<String, JsonElement> e : json.entrySet()) {
            if (!MANAGED.contains(e.getKey())) {
                r.base.add(e.getKey(), e.getValue().deepCopy());
            }
        }
        return r;
    }

    private void parseBody(JsonObject json) throws UnsupportedRecipeException {
        switch (kind.family) {
            case CRAFTING -> {
                if (kind == Kind.SHAPED) {
                    parseShaped(json, 3);
                } else {
                    parseShapeless(json);
                }
                parseResult(json.get("result"));
            }
            case MECH_CRAFTING -> {
                parseShaped(json, 9);
                parseResult(json.get("result"));
            }
            case COOKING -> {
                grid[0] = parseIngr(json.get("ingredient"));
                parseResult(json.get("result"));
                experience = GsonHelper.getAsFloat(json, "experience", 0f);
                cookTime = GsonHelper.getAsInt(json, "cookingtime", kind.defaultCookTime);
            }
            case STONECUTTING -> {
                grid[0] = parseIngr(json.get("ingredient"));
                parseResult(json.get("result"));
                if (!MODERN || json.has("count")) { // 1.21 は個数が完成品の中（古い形式も読めるように）
                    count = GsonHelper.getAsInt(json, "count", 1);
                }
            }
            case SMITHING -> {
                for (int i = 0; i < 3; i++) {
                    grid[i] = parseIngr(json.get(SMITHING_KEYS[i]));
                }
                if (kind.hasOutput()) {
                    parseResult(json.get("result"));
                }
            }
            case ANVIL -> {
                grid[0] = parseIngr(json.get("left"));
                grid[1] = parseIngr(json.get("right"));
                rightCount = GsonHelper.getAsInt(json, "right_count", 1);
                anvilCost = GsonHelper.getAsInt(json, "cost", 1);
                parseResult(json.get("result"));
            }
            case PROCESS, DUAL, MULTI -> parseProcess(json);
            case POT -> parsePot(json);
            case INSCRIBER -> {
                JsonObject ingredients = json.has("ingredients") ? json.getAsJsonObject("ingredients") : new JsonObject();
                for (int i = 0; i < 3; i++) {
                    grid[i] = parseIngr(ingredients.get(INSCRIBER_KEYS[i]));
                }
                inscriberMode = GsonHelper.getAsString(json, "mode", "inscribe");
                parseResult(json.get("result"));
            }
        }
    }

    private void parseProcess(JsonObject json) throws UnsupportedRecipeException {
        switch (kind.style) {
            case MEKANISM -> {
                if (kind.family == Family.DUAL) {
                    parseMekInput(json.get(MODERN ? "main_input" : "mainInput"), 0);
                    parseMekInput(json.get(MODERN ? "extra_input" : "extraInput"), 1);
                } else {
                    parseMekInput(json.get("input"), 0);
                }
                parseResult(json.get(mekOutputKey()));
            }
            case CREATE -> {
                JsonArray ingredients = json.has("ingredients") ? json.getAsJsonArray("ingredients") : new JsonArray();
                if (ingredients.size() > kind.family.inputs) {
                    throw unsupported("recipecraft.reason.ingredient");
                }
                for (int i = 0; i < ingredients.size(); i++) {
                    grid[i] = parseIngr(ingredients.get(i));
                }
                parseResultList(json.get("results"));
                convertByproducts();
                JsonElement h = json.has(CREATE_HEAT_KEY) ? json.get(CREATE_HEAT_KEY)
                        : json.has("heatRequirement") ? json.get("heatRequirement") : null;
                heat = h == null ? "none" : h.getAsString();
                if (!HEAT_LEVELS.contains(heat)) {
                    throw unsupported("recipecraft.reason.format");
                }
                String key = kind.paramKey();
                if (key != null) {
                    cookTime = json.has(key) ? json.get(key).getAsInt()
                            : json.has("processingTime") ? json.get("processingTime").getAsInt() : 0; // 無ければ Create の既定値
                } else {
                    keptTime = json.has(CREATE_TIME_KEY) ? json.get(CREATE_TIME_KEY).getAsInt()
                            : json.has("processingTime") ? json.get("processingTime").getAsInt() : 0;
                }
            }
            case AE2 -> {
                grid[0] = parseIngr(json.get("ingredient"));
                parseResult(json.get("result"));
                count = Math.min(count, kind.maxResult());
            }
            case FARMERS_DELIGHT -> {
                JsonArray ingredients = json.has("ingredients") ? json.getAsJsonArray("ingredients") : new JsonArray();
                if (ingredients.size() > 1) {
                    throw unsupported("recipecraft.reason.ingredient");
                }
                grid[0] = ingredients.size() == 0 ? null : parseIngr(ingredients.get(0));
                JsonArray results = json.has("result") ? json.getAsJsonArray("result") : new JsonArray();
                if (results.size() > 0) {
                    if (MODERN) {
                        // 1.21: {"item": {"id": ..., "count": n}, "chance": 0.5}
                        JsonObject outer = results.get(0).getAsJsonObject().deepCopy();
                        JsonElement item = outer.remove("item");
                        parseResult(item);
                        resultOuter = outer;
                    } else {
                        parseResult(results.get(0));
                    }
                }
                for (int i = 1; i < results.size(); i++) {
                    extraResults.add(results.get(i).deepCopy());
                }
            }
            case IMMERSIVE -> {
                parseIESized(json.get("input"), 0);
                if (kind.family == Family.DUAL) {
                    grid[1] = json.has("mold") ? Ingr.item(rl(json.get("mold").getAsString())) : null; // 金属プレス機の型
                }
                parseIEResult(json.get("result"));
                cookTime = GsonHelper.getAsInt(json, "energy", kind.defaultCookTime);
            }
            case BOTANIA -> {
                grid[0] = parseIngr(json.get("input"));
                parseResult(json.get("output"));
                cookTime = GsonHelper.getAsInt(json, "mana", kind.defaultCookTime);
            }
            case THERMAL -> {
                JsonElement in = json.get("ingredient");
                if (in == null && json.has("ingredients")) {
                    JsonArray arr = json.getAsJsonArray("ingredients");
                    if (arr.size() > 1) {
                        throw unsupported("recipecraft.reason.ingredient");
                    }
                    in = arr.size() == 0 ? null : arr.get(0);
                }
                if (in != null && in.isJsonObject() && in.getAsJsonObject().has("count")) {
                    JsonObject copy = in.getAsJsonObject().deepCopy();
                    counts[0] = copy.remove("count").getAsInt();
                    in = copy;
                }
                grid[0] = parseIngr(in);
                JsonElement res = json.get("result");
                if (res != null && res.isJsonArray()) {
                    parseResultList(res);
                } else {
                    parseResult(res);
                    singleResult = true;
                }
                cookTime = GsonHelper.getAsInt(json, "energy", 0);
                experience = GsonHelper.getAsFloat(json, "experience", 0f);
            }
            default -> throw unsupported("recipecraft.reason.format");
        }
    }

    /** 料理鍋: 材料（最大6）と完成品、容器（省略できる）。 */
    private void parsePot(JsonObject json) throws UnsupportedRecipeException {
        JsonArray ingredients = json.has("ingredients") ? json.getAsJsonArray("ingredients") : new JsonArray();
        if (ingredients.size() > POT_INPUTS) {
            throw unsupported("recipecraft.reason.size");
        }
        for (int i = 0; i < ingredients.size(); i++) {
            grid[i] = parseIngr(ingredients.get(i));
        }
        parseResult(json.get("result"));
        JsonElement c = json.get("container");
        if (c != null && c.isJsonObject()) {
            JsonObject o = c.getAsJsonObject();
            JsonElement item = o.has(RESULT_KEY) ? o.get(RESULT_KEY) : o.get(MODERN ? "item" : "id");
            if (item == null) {
                throw unsupported("recipecraft.reason.format");
            }
            grid[CONTAINER_SLOT] = Ingr.item(rl(item.getAsString()));
            containerJson = o.deepCopy();
        }
        experience = GsonHelper.getAsFloat(json, "experience", 0f);
        cookTime = GsonHelper.getAsInt(json, "cookingtime", kind.defaultCookTime);
    }

    private void writePot(JsonObject json, boolean strict) throws InvalidRecipeException {
        JsonArray ingredients = new JsonArray();
        for (int i = 0; i < POT_INPUTS; i++) {
            if (grid[i] != null) {
                ingredients.add(grid[i].toJson());
            }
        }
        if (strict && ingredients.size() == 0) {
            throw new InvalidRecipeException("msg.recipecraft.need_input");
        }
        json.add("ingredients", ingredients);
        if (result != null) {
            json.add("result", resultObject());
        }
        json.remove("container");
        Ingr container = grid[CONTAINER_SLOT];
        if (container != null) {
            if (container.tag()) {
                throw new InvalidRecipeException("msg.recipecraft.container_item");
            }
            String id = container.id().toString();
            // 読み込んだときと同じ容器なら、個数などもそのまま書き戻す
            if (containerJson != null && (sameItem(containerJson, RESULT_KEY, id)
                    || sameItem(containerJson, MODERN ? "item" : "id", id))) {
                json.add("container", containerJson.deepCopy());
            } else {
                JsonObject o = new JsonObject();
                o.addProperty(RESULT_KEY, id);
                json.add("container", o);
            }
        }
        json.addProperty("experience", experience);
        json.addProperty("cookingtime", cookTime);
    }

    private static boolean sameItem(JsonObject o, String key, String id) {
        return o.has(key) && o.get(key).getAsString().equals(id);
    }

    private String mekOutputKey() {
        return kind == Kind.MEK_SAWING ? (MODERN ? "main_output" : "mainOutput") : "output";
    }

    /** Mekanism の材料。1.20.1: {"ingredient": ..., "amount": n} / 1.21: {"item": ..., "count": n} */
    private void parseMekInput(JsonElement el, int slot) throws UnsupportedRecipeException {
        if (el == null || !el.isJsonObject()) {
            grid[slot] = null;
            return;
        }
        JsonObject input = el.getAsJsonObject();
        if (MODERN) {
            JsonObject copy = input.deepCopy();
            JsonElement c = copy.remove("count");
            counts[slot] = c == null ? 1 : c.getAsInt();
            grid[slot] = parseIngr(copy);
        } else {
            grid[slot] = parseIngr(input.get("ingredient"));
            counts[slot] = GsonHelper.getAsInt(input, "amount", 1);
        }
    }

    /** IE の個数つき材料。{"tag": ...} か {"base_ingredient"（1.21 は basePredicate）: ..., "count": n} */
    private void parseIESized(JsonElement el, int slot) throws UnsupportedRecipeException {
        String baseKey = MODERN ? "basePredicate" : "base_ingredient";
        if (el != null && el.isJsonObject() && el.getAsJsonObject().has(baseKey)) {
            JsonObject o = el.getAsJsonObject();
            grid[slot] = parseIngr(o.get(baseKey));
            counts[slot] = GsonHelper.getAsInt(o, "count", 1);
        } else {
            grid[slot] = parseIngr(el);
            counts[slot] = 1;
        }
    }

    /** IE の完成品。アイテムかタグ（個数つきもある）。 */
    private void parseIEResult(JsonElement el) throws UnsupportedRecipeException {
        String baseKey = MODERN ? "basePredicate" : "base_ingredient";
        if (el != null && el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject();
            if (o.has(baseKey)) {
                Ingr in = parseIngr(o.get(baseKey));
                if (in == null) {
                    throw unsupported("recipecraft.reason.format");
                }
                result = in.id();
                resultTag = in.tag();
                count = GsonHelper.getAsInt(o, "count", 1);
                resultExtra = new JsonObject();
                return;
            }
            if (o.has("tag")) {
                if (o.size() != 1) {
                    throw unsupported("recipecraft.reason.format");
                }
                result = rl(o.get("tag").getAsString());
                resultTag = true;
                count = 1;
                resultExtra = new JsonObject();
                return;
            }
        }
        resultTag = false;
        parseResult(el);
    }

    /** extraResults を編集できる副産物に変える（Create のみ。液体などがあればそのまま残す）。 */
    private void convertByproducts() {
        if (!kind.editsByproducts()) {
            return;
        }
        List<Byproduct> list = new ArrayList<>();
        for (JsonElement e : extraResults) {
            if (!e.isJsonObject()) {
                return;
            }
            JsonObject o = e.getAsJsonObject().deepCopy();
            JsonElement item = o.remove(RESULT_KEY);
            if (item == null) {
                item = o.remove(MODERN ? "item" : "id");
            }
            ResourceLocation id = item == null ? null : ResourceLocation.tryParse(item.getAsString());
            if (id == null) {
                return; // 液体など。編集せずにそのまま残す
            }
            Byproduct b = new Byproduct();
            b.id = id;
            JsonElement c = o.remove("count");
            b.count = c == null ? 1 : c.getAsInt();
            JsonElement ch = o.remove("chance");
            b.chance = ch == null ? 1f : ch.getAsFloat();
            b.extra = o;
            list.add(b);
        }
        byproducts.addAll(list);
        extraResults = new JsonArray();
    }

    /** 1つ目の完成品の確率（0〜1）。 */
    public float mainChance() {
        return resultExtra.has("chance") ? resultExtra.get("chance").getAsFloat() : 1f;
    }

    public void setMainChance(float chance) {
        if (chance >= 1f) {
            resultExtra.remove("chance");
        } else {
            resultExtra.addProperty("chance", Math.max(0f, chance));
        }
    }

    /** 副産物の欄を出すか（副産物を足せない種類では、残っている分を消すためにだけ出す）。 */
    public boolean showsByproducts() {
        return byproductsEditable() && (kind.maxByproducts() > 0 || !byproducts.isEmpty());
    }

    /** 副産物を編集する形か（液体などで編集できないときは false）。 */
    public boolean byproductsEditable() {
        return kind.editsByproducts() && extraResults.size() == 0;
    }

    /** 完成品のリスト。1つ目は編集でき、2つ目以降はそのまま残す。 */
    private void parseResultList(JsonElement el) throws UnsupportedRecipeException {
        JsonArray results = el != null && el.isJsonArray() ? el.getAsJsonArray() : new JsonArray();
        if (results.size() > 0) {
            parseResult(results.get(0));
        }
        for (int i = 1; i < results.size(); i++) {
            extraResults.add(results.get(i).deepCopy());
        }
    }

    private void parseShaped(JsonObject json, int width) throws UnsupportedRecipeException {
        JsonArray pattern = json.has("pattern") ? json.getAsJsonArray("pattern") : new JsonArray();
        JsonObject key = json.has("key") ? json.getAsJsonObject("key") : new JsonObject();
        if (pattern.size() > width) {
            throw unsupported("recipecraft.reason.size");
        }
        Map<Character, Ingr> map = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : key.entrySet()) {
            if (e.getKey().length() != 1) {
                throw unsupported("recipecraft.reason.format");
            }
            map.put(e.getKey().charAt(0), parseIngr(e.getValue()));
        }
        for (int row = 0; row < pattern.size(); row++) {
            String line = pattern.get(row).getAsString();
            if (line.length() > width) {
                throw unsupported("recipecraft.reason.size");
            }
            for (int col = 0; col < line.length(); col++) {
                char c = line.charAt(col);
                if (c == ' ') {
                    continue;
                }
                if (!map.containsKey(c)) {
                    throw unsupported("recipecraft.reason.format");
                }
                grid[row * width + col] = map.get(c);
            }
        }
    }

    private void parseShapeless(JsonObject json) throws UnsupportedRecipeException {
        JsonArray list = json.has("ingredients") ? json.getAsJsonArray("ingredients") : new JsonArray();
        if (list.size() > 9) {
            throw unsupported("recipecraft.reason.size");
        }
        for (int i = 0; i < list.size(); i++) {
            grid[i] = parseIngr(list.get(i));
        }
    }

    private void parseResult(JsonElement el) throws UnsupportedRecipeException {
        if (el == null || el.isJsonNull()) {
            result = null;
            return;
        }
        if (el.isJsonPrimitive()) {
            result = rl(el.getAsString());
            count = 1;
            return;
        }
        if (el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject().deepCopy();
            JsonElement item = o.remove(RESULT_KEY);
            if (item == null) {
                item = o.remove(MODERN ? "item" : "id"); // もう片方の形式も読めるように
            }
            if (item == null) {
                throw unsupported("recipecraft.reason.format"); // 液体の完成品など
            }
            result = rl(item.getAsString());
            JsonElement c = o.remove("count");
            count = c == null ? 1 : c.getAsInt();
            resultExtra = o;
            return;
        }
        throw unsupported("recipecraft.reason.format");
    }

    private static Ingr parseIngr(JsonElement el) throws UnsupportedRecipeException {
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            if (arr.size() == 0) {
                return null;
            }
            if (arr.size() == 1) {
                return parseIngr(arr.get(0));
            }
            throw unsupported("recipecraft.reason.ingredient");
        }
        if (!el.isJsonObject()) {
            throw unsupported("recipecraft.reason.format");
        }
        JsonObject o = el.getAsJsonObject();
        if (o.size() == 1 && o.has("item")) {
            return Ingr.item(rl(o.get("item").getAsString()));
        }
        if (o.size() == 1 && o.has("tag")) {
            return Ingr.ofTag(rl(o.get("tag").getAsString()));
        }
        throw unsupported("recipecraft.reason.ingredient");
    }

    private static ResourceLocation rl(String s) throws UnsupportedRecipeException {
        ResourceLocation r = ResourceLocation.tryParse(s);
        if (r == null) {
            throw unsupported("recipecraft.reason.format");
        }
        return r;
    }

    private static UnsupportedRecipeException unsupported(String key) {
        return new UnsupportedRecipeException(Component.translatable(key));
    }

    // ------------------------------------------------------------------ 枠 → JSON

    /**
     * @param strict true なら完成品・材料が足りないときに例外。false なら作りかけでも出力する（モード切替用）。
     */
    public JsonObject toJson(boolean strict) throws InvalidRecipeException {
        if (strict && kind.hasOutput() && result == null) {
            throw new InvalidRecipeException("msg.recipecraft.need_output");
        }

        JsonObject json = new JsonObject();
        json.addProperty("type", kind.type);
        for (Map.Entry<String, JsonElement> e : base.entrySet()) {
            json.add(e.getKey(), e.getValue().deepCopy());
        }
        if (originalKind != null && originalKind != kind && kind.style == Style.IMMERSIVE) {
            // 粉砕機と製材機では副産物の書き方が違うので、そのままは持っていけない
            for (String k : new String[]{"secondaries", "secondaryOutputs", "strippingSecondaries", "stripped"}) {
                json.remove(k);
            }
        }
        if (originalKind != null && originalKind.family != kind.family) {
            json.remove("category"); // 種類によってカテゴリの値が違う
        }

        if (originalKind == Kind.FD_COOKING && kind != Kind.FD_COOKING) {
            json.remove("container");
            json.remove("recipe_book_tab");
        }

        switch (kind.family) {
            case CRAFTING -> {
                if (kind == Kind.SHAPED) {
                    writeShaped(json, 3, strict);
                } else {
                    writeShapeless(json, strict);
                }
                if (result != null) {
                    json.add("result", resultObject());
                }
            }
            case MECH_CRAFTING -> {
                writeShaped(json, 9, strict);
                if (result != null) {
                    json.add("result", resultObject());
                }
                if (!json.has("accept_mirrored") && !json.has("acceptMirrored")) {
                    json.addProperty("accept_mirrored", true); // 1.21 の Create では必須
                }
            }
            case COOKING -> {
                writeIngredient(json, "ingredient", 0, strict, "msg.recipecraft.need_input");
                if (result != null) {
                    if (!MODERN && count == 1 && resultExtra.size() == 0) {
                        json.addProperty("result", result.toString());
                    } else {
                        json.add("result", resultObject());
                    }
                }
                json.addProperty("experience", experience);
                json.addProperty("cookingtime", cookTime);
            }
            case STONECUTTING -> {
                writeIngredient(json, "ingredient", 0, strict, "msg.recipecraft.need_input");
                if (MODERN) {
                    if (result != null) {
                        json.add("result", resultObject());
                    }
                    json.remove("count");
                } else {
                    if (result != null) {
                        json.addProperty("result", result.toString());
                    }
                    json.addProperty("count", count);
                }
            }
            case SMITHING -> {
                for (int i = 0; i < 3; i++) {
                    writeIngredient(json, SMITHING_KEYS[i], i, strict, "msg.recipecraft.need_all_inputs");
                }
                if (kind.hasOutput() && result != null) {
                    json.add("result", resultObject());
                }
            }
            case ANVIL -> {
                writeIngredient(json, "left", 0, strict, "msg.recipecraft.need_all_inputs");
                writeIngredient(json, "right", 1, strict, "msg.recipecraft.need_all_inputs");
                json.addProperty("right_count", Math.max(1, rightCount));
                if (result != null) {
                    json.add("result", resultObject());
                }
                json.addProperty("cost", Math.max(1, anvilCost));
            }
            case PROCESS, DUAL, MULTI -> writeProcess(json, strict);
            case POT -> writePot(json, strict);
            case INSCRIBER -> {
                if (strict && grid[1] == null) {
                    throw new InvalidRecipeException("msg.recipecraft.need_middle");
                }
                JsonObject ingredients = new JsonObject();
                for (int i = 0; i < 3; i++) {
                    if (grid[i] != null) {
                        ingredients.add(INSCRIBER_KEYS[i], grid[i].toJson());
                    }
                }
                json.add("ingredients", ingredients);
                json.addProperty("mode", "press".equals(inscriberMode) ? "press" : "inscribe");
                if (result != null) {
                    json.add("result", resultObject());
                }
            }
        }
        return upgradeLegacy(json);
    }

    /**
     * 1.20.1 の書き方を 1.21 の書き方に直す（よくある間違いだけ）。
     * acceptMirrored → accept_mirrored、processingTime → processing_time など、完成品の "item" → "id"。
     * 書き方が変わったと分かっているmodのレシピだけを直す（ほかのmodでは、同じ名前が正しい書き方のことがある）。
     */
    public static JsonObject upgradeLegacy(JsonObject json) {
        ResourceLocation type = ResourceLocation.tryParse(GsonHelper.getAsString(json, "type", ""));
        String mod = type == null ? "" : type.getNamespace();
        String[][] renames = switch (mod) {
            case "create" -> new String[][]{
                    {"acceptMirrored", "accept_mirrored"}, {"processingTime", "processing_time"},
                    {"heatRequirement", "heat_requirement"}, {"keepHeldItem", "keep_held_item"}};
            case "mekanism" -> new String[][]{
                    {"mainInput", "main_input"}, {"extraInput", "extra_input"}, {"mainOutput", "main_output"}};
            default -> new String[0][];
        };
        for (String[] r : renames) {
            if (json.has(r[0]) && !json.has(r[1])) {
                json.add(r[1], json.remove(r[0]));
            }
        }
        if (Set.of("minecraft", "create", "mekanism", "ae2", "botania", "recipecraft").contains(mod)) {
            for (String key : new String[]{"result", "results", "output", "main_output"}) {
                JsonElement e = json.get(key);
                if (e == null) {
                    continue;
                }
                if (e.isJsonObject()) {
                    itemToId(e.getAsJsonObject());
                } else if (e.isJsonArray()) {
                    for (JsonElement x : e.getAsJsonArray()) {
                        if (x.isJsonObject()) {
                            itemToId(x.getAsJsonObject());
                        }
                    }
                }
            }
        }
        if (type != null && type.toString().equals("create:mechanical_crafting") && !json.has("accept_mirrored")) {
            json.addProperty("accept_mirrored", true); // 1.21 の Create では必須
        }
        return json;
    }

    /** {"item": "minecraft:stone"} → {"id": "minecraft:stone"}（item が文字列のときだけ。中身がオブジェクトの形はそのまま）。 */
    private static void itemToId(JsonObject o) {
        JsonElement item = o.get("item");
        if (item != null && item.isJsonPrimitive() && !o.has("id") && !o.has("tag")) {
            o.add("id", o.remove("item"));
        }
    }

    private void writeProcess(JsonObject json, boolean strict) throws InvalidRecipeException {
        if (strict) {
            if (kind.family == Family.MULTI) {
                boolean any = false;
                for (int i = 0; i < 9; i++) {
                    any |= grid[i] != null;
                }
                if (!any) {
                    throw new InvalidRecipeException("msg.recipecraft.need_input");
                }
            } else {
                for (int i = 0; i < kind.family.inputs; i++) {
                    if (grid[i] == null) {
                        throw new InvalidRecipeException(kind.family == Family.DUAL
                                ? "msg.recipecraft.need_all_inputs" : "msg.recipecraft.need_input");
                    }
                }
            }
        }
        switch (kind.style) {
            case MEKANISM -> {
                if (kind.family == Family.DUAL) {
                    writeMekInput(json, MODERN ? "main_input" : "mainInput", 0);
                    writeMekInput(json, MODERN ? "extra_input" : "extraInput", 1);
                } else {
                    writeMekInput(json, "input", 0);
                }
                if (result != null) {
                    json.add(mekOutputKey(), resultObject());
                }
            }
            case CREATE -> {
                JsonArray ingredients = new JsonArray();
                for (int i = 0; i < kind.family.inputs; i++) {
                    if (grid[i] != null) {
                        ingredients.add(grid[i].toJson());
                    }
                }
                json.add("ingredients", ingredients);
                JsonArray results = resultList(result == null ? null : resultObject());
                for (Byproduct b : byproducts) {
                    if (b.id == null) {
                        if (strict) {
                            throw new InvalidRecipeException("msg.recipecraft.need_byproduct");
                        }
                        continue;
                    }
                    JsonObject o = new JsonObject();
                    o.addProperty(RESULT_KEY, b.id.toString());
                    if (b.count != 1) {
                        o.addProperty("count", b.count);
                    }
                    if (b.chance < 1f) {
                        o.addProperty("chance", Math.max(0f, b.chance));
                    }
                    for (Map.Entry<String, JsonElement> e : b.extra.entrySet()) {
                        o.add(e.getKey(), e.getValue().deepCopy());
                    }
                    results.add(o);
                }
                if (strict) {
                    checkCreateResults(results);
                }
                json.add("results", results);
                if (kind.hasHeat() && !"none".equals(heat)) {
                    json.addProperty(CREATE_HEAT_KEY, heat);
                }
                String key = kind.paramKey();
                if (key != null && cookTime > 0) {
                    json.addProperty(key, cookTime);
                } else if (kind.hasHeat() && keptTime > 0) {
                    json.addProperty(CREATE_TIME_KEY, keptTime);
                }
            }
            case AE2 -> {
                if (grid[0] != null) {
                    json.add("ingredient", grid[0].toJson());
                }
                if (result != null) {
                    json.add("result", resultObject());
                }
            }
            case FARMERS_DELIGHT -> {
                JsonArray ingredients = new JsonArray();
                if (grid[0] != null) {
                    ingredients.add(grid[0].toJson());
                }
                json.add("ingredients", ingredients);
                JsonObject first = null;
                if (result != null) {
                    if (MODERN) {
                        first = resultOuter.deepCopy();
                        first.add("item", resultObject());
                    } else {
                        first = resultObject();
                    }
                }
                json.add("result", resultList(first));
                if (!json.has("tool")) {
                    // 道具が無いと読み込めないので、包丁を入れておく
                    JsonObject knife = new JsonObject();
                    knife.addProperty("tag", MODERN ? "c:tools/knife" : "forge:tools/knives");
                    json.add("tool", knife);
                }
            }
            case IMMERSIVE -> {
                if (grid[0] != null) {
                    json.add("input", ieSized(grid[0], kind.family == Family.DUAL ? counts[0] : 1));
                }
                if (kind.family == Family.DUAL && grid[1] != null) {
                    if (grid[1].tag()) {
                        throw new InvalidRecipeException("msg.recipecraft.mold_item");
                    }
                    json.addProperty("mold", grid[1].id().toString());
                }
                if (result != null) {
                    json.add("result", resultTag ? ieSized(Ingr.ofTag(result), count) : resultObject());
                }
                json.addProperty("energy", Math.max(1, cookTime));
            }
            case BOTANIA -> {
                if (grid[0] != null) {
                    json.add("input", grid[0].toJson());
                }
                if (result != null) {
                    json.add("output", resultObject());
                }
                json.addProperty("mana", Math.max(1, cookTime));
            }
            case THERMAL -> {
                if (grid[0] != null) {
                    JsonObject in = grid[0].toJson();
                    if (counts[0] > 1) {
                        in.addProperty("count", counts[0]);
                    }
                    json.add("ingredient", in);
                }
                if (singleResult && extraResults.size() == 0 && result != null) {
                    json.add("result", resultObject());
                } else {
                    json.add("result", resultList(result == null ? null : resultObject()));
                }
                if (cookTime > 0) {
                    json.addProperty("energy", cookTime);
                }
                if (experience > 0) {
                    json.addProperty("experience", experience);
                }
            }
            default -> {
            }
        }
    }

    /** Create が読み込まない完成品（多すぎる・確率0%）を、保存の前に知らせる。 */
    private void checkCreateResults(JsonArray results) throws InvalidRecipeException {
        int limit = kind.byproductLimit();
        if (results.size() - 1 > limit) {
            throw new InvalidRecipeException("msg.recipecraft.too_many_byproducts", limit);
        }
        if (!MODERN) {
            return; // 1.20.1 は確率0%でも読み込める
        }
        for (JsonElement e : results) {
            if (e.isJsonObject() && e.getAsJsonObject().has("chance")
                    && e.getAsJsonObject().get("chance").getAsFloat() <= 0f) {
                throw new InvalidRecipeException("msg.recipecraft.chance_zero");
            }
        }
    }

    private void writeMekInput(JsonObject json, String key, int slot) {
        if (grid[slot] == null) {
            return;
        }
        int n = Math.max(1, counts[slot]);
        JsonObject input;
        if (MODERN) {
            input = grid[slot].toJson();
            input.addProperty("count", n);
        } else {
            input = new JsonObject();
            if (n > 1) {
                input.addProperty("amount", n);
            }
            input.add("ingredient", grid[slot].toJson());
        }
        json.add(key, input);
    }

    private static JsonObject ieSized(Ingr in, int n) {
        if (n <= 1) {
            return in.toJson();
        }
        JsonObject o = new JsonObject();
        o.add(MODERN ? "basePredicate" : "base_ingredient", in.toJson());
        o.addProperty("count", n);
        return o;
    }

    /** 1つ目の完成品 + そのまま残している2つ目以降。 */
    private JsonArray resultList(JsonObject first) {
        JsonArray results = new JsonArray();
        if (first != null) {
            results.add(first);
        }
        for (JsonElement e : extraResults) {
            results.add(e.deepCopy());
        }
        return results;
    }

    /** 作業台モードでは編集しない設定（道具・副産物・触媒など）があるか。 */
    public boolean hasKeptSettings() {
        if (kind.hasHeat() && keptTime > 0) {
            return true;
        }
        for (String k : new String[]{"tool", "secondaries", "secondaryOutputs", "strippingSecondaries", "stripped",
                "catalyst", "secondaryOutput", "secondary_output", "keepHeldItem", "keep_held_item"}) {
            if (base.has(k)) {
                return true;
            }
        }
        return false;
    }

    private void writeShaped(JsonObject json, int width, boolean strict) throws InvalidRecipeException {
        int minR = width, maxR = -1, minC = width, maxC = -1;
        for (int i = 0; i < width * width; i++) {
            if (grid[i] != null) {
                int r = i / width, c = i % width;
                minR = Math.min(minR, r);
                maxR = Math.max(maxR, r);
                minC = Math.min(minC, c);
                maxC = Math.max(maxC, c);
            }
        }
        if (maxR < 0) {
            if (strict) {
                throw new InvalidRecipeException("msg.recipecraft.need_input");
            }
            return;
        }

        Map<Ingr, Character> keys = new LinkedHashMap<>();
        JsonArray pattern = new JsonArray();
        for (int r = minR; r <= maxR; r++) {
            StringBuilder sb = new StringBuilder();
            for (int c = minC; c <= maxC; c++) {
                Ingr in = grid[r * width + c];
                if (in == null) {
                    sb.append(' ');
                    continue;
                }
                Character ch = keys.get(in);
                if (ch == null) {
                    if (keys.size() >= KEY_CHARS.length()) {
                        throw new InvalidRecipeException("msg.recipecraft.too_many_kinds");
                    }
                    ch = KEY_CHARS.charAt(keys.size());
                    keys.put(in, ch);
                }
                sb.append(ch.charValue());
            }
            pattern.add(sb.toString());
        }
        JsonObject key = new JsonObject();
        for (Map.Entry<Ingr, Character> e : keys.entrySet()) {
            key.add(String.valueOf(e.getValue()), e.getKey().toJson());
        }
        json.add("pattern", pattern);
        json.add("key", key);
    }

    private void writeShapeless(JsonObject json, boolean strict) throws InvalidRecipeException {
        JsonArray list = new JsonArray();
        for (Ingr in : grid) {
            if (in != null) {
                list.add(in.toJson());
            }
        }
        if (list.size() == 0 && strict) {
            throw new InvalidRecipeException("msg.recipecraft.need_input");
        }
        json.add("ingredients", list);
    }

    private void writeIngredient(JsonObject json, String name, int index, boolean strict, String errorKey)
            throws InvalidRecipeException {
        if (grid[index] != null) {
            json.add(name, grid[index].toJson());
        } else if (strict) {
            throw new InvalidRecipeException(errorKey);
        }
    }

    private JsonObject resultObject() {
        JsonObject o = new JsonObject();
        o.addProperty(RESULT_KEY, result.toString());
        if (count != 1) {
            o.addProperty("count", count);
        }
        for (Map.Entry<String, JsonElement> e : resultExtra.entrySet()) {
            o.add(e.getKey(), e.getValue().deepCopy());
        }
        return o;
    }
}
