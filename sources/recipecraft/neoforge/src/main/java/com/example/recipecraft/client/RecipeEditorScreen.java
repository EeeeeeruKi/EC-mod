package com.example.recipecraft.client;

import com.example.recipecraft.RecipeCraft;
import com.example.recipecraft.client.visual.VisualRecipe;
import com.example.recipecraft.client.visual.VisualRecipe.Ingr;
import com.example.recipecraft.network.ActionPacket;
import com.example.recipecraft.network.ResultPacket;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * レシピエディタ。
 * 左: レシピ一覧 / アイテム一覧（タブ切替）。右: 作業台モード / JSONモード（ボタンで切替）。
 * 保存はサーバーへ送られ、サーバーが検証・保存・全員へ同期する。
 */
public class RecipeEditorScreen extends Screen {
    private enum EditMode {VISUAL, JSON}

    private enum LeftTab {RECIPES, ITEMS}

    private enum ItemFilter {
        ALL("gui.recipecraft.filter_all"),
        WITH_RECIPE("gui.recipecraft.filter_with_recipe"),
        NO_RECIPE("gui.recipecraft.filter_no_recipe");

        final String key;

        ItemFilter(String key) {
            this.key = key;
        }

        ItemFilter next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private static final int MAX_BYTES = 30000;
    private static final int SEARCH_DELAY = 4;
    /** 左の一覧に出すレシピの数の上限（それより多いときは、検索で絞ってもらう）。 */
    private static final int MAX_ROWS = 1000;
    private static final int COLOR_INFO = 0xA0A0A0;
    private static final int COLOR_OK = 0x55FF55;
    private static final int COLOR_WARN = 0xFFFF55;
    private static final int COLOR_ERROR = 0xFF5555;
    private static final int SLOT = 18;
    private static final int BIG_SLOT = 26;
    private static final int MAX_COUNT = 64;

    private static final String TEMPLATE = """
            {
              "type": "minecraft:crafting_shaped",
              "pattern": [
                "XX",
                "XX"
              ],
              "key": {
                "X": { "item": "minecraft:stick" }
              },
              "result": { "id": "minecraft:diamond", "count": 1 }
            }
            """;

    /** 最後に選んだモードを覚えておく（次に開いたときもそのモード）。 */
    private static EditMode preferredMode = EditMode.VISUAL;

    // ---- 状態（ウィジェットを作り直しても残る）
    private EditMode mode = preferredMode;
    private LeftTab tab = LeftTab.RECIPES;
    private ItemFilter itemFilter = ItemFilter.ALL;
    /** null でなければ、レシピ一覧をこのアイテムが完成品のレシピだけに絞る。 */
    @Nullable
    private Item outputFilter;
    /** 画面を開いた直後にレシピを読み込む（idText のレシピ）。 */
    private boolean loadOnInit = false;
    /** null でなければ、レシピの索引ができしだい、このアイテムのレシピを探す。 */
    @Nullable
    private Item pendingItem;
    /** 検索欄に入力してから一覧を出し直すまでの残り（tick）。1文字ごとに探し直さないため。 */
    private int searchDelay;
    /** 最後に一覧へ出した索引の版。 */
    private int seenVersion = -1;
    /** 閉じたときに戻る画面（インベントリやチェストから開いたとき）。 */
    @Nullable
    private Screen parent;

    /**
     * このゲームセッション中に保存したレシピのID。
     * エディタを開いている間はクライアントのレシピ一覧が古いままなので、新規レシピのIDが重複しないように覚えておく。
     */
    private static final Set<String> SAVED_IDS = new HashSet<>();
    /** 「一旦保存」したけれど、まだ反映していないレシピのID。 */
    private static final Set<String> DEFERRED_IDS = new HashSet<>();

    /**
     * サーバーからの結果で、反映待ちの数と保存したIDを更新する。
     * エディタを閉じたあとに届いた結果でも数がずれないように、画面とは別に行う。
     */
    public static void track(ResultPacket packet) {
        if (!packet.ok()) {
            return;
        }
        switch (packet.action()) {
            case SAVE, DELETE, RESTORE -> {
                SAVED_IDS.add(packet.id().toString());
                if ("msg.recipecraft.saved_only".equals(packet.messageKey())) {
                    DEFERRED_IDS.add(packet.id().toString());
                } else {
                    DEFERRED_IDS.clear(); // ほかの反映待ちも一緒に反映される
                }
            }
            case APPLY -> DEFERRED_IDS.clear();
            case BACKUP_LOAD -> {
                // バックアップの状態にすると、反映待ちはバックアップとの差だけになる
                DEFERRED_IDS.clear();
                try {
                    for (JsonElement el : JsonParser.parseString(packet.json()).getAsJsonArray()) {
                        DEFERRED_IDS.add(el.getAsString());
                    }
                    SAVED_IDS.addAll(DEFERRED_IDS);
                    // 多すぎてIDが全部届かなかった分は、数だけ合わせる
                    for (int i = DEFERRED_IDS.size(); i < Integer.parseInt(packet.detail()); i++) {
                        DEFERRED_IDS.add("#pending/" + i);
                    }
                } catch (RuntimeException ignored) {
                    // 数が出ないだけなので無視
                }
            }
            default -> {
            }
        }
    }

    /** ワールドから抜けたときに呼ぶ。 */
    public static void clearSessionState() {
        SAVED_IDS.clear();
        DEFERRED_IDS.clear();
    }
    private String searchText;
    private String idText = "";
    private String jsonText = "";
    private VisualRecipe visual = new VisualRecipe();
    /** true の間は、完成品を置いたときにレシピIDを自動で付ける。 */
    private boolean autoId = false;
    private boolean settingId = false;
    @Nullable
    private Ingr held;
    private double recipeScroll = 0;
    private int pickerScroll = 0;

    private Component status = Component.empty();
    private int statusColor = COLOR_INFO;

    /** 種類を選ぶ一覧。 */
    private final KindList kindList = new KindList();

    // ---- ウィジェット
    private EditBox searchBox;
    private EditBox idBox;
    @Nullable
    private MultiLineEditBox jsonBox;
    @Nullable
    private RecipeList recipeList;
    @Nullable
    private ItemPicker picker;

    // ---- レイアウト
    private int leftW;
    private int rx;
    private int rw;
    private int vx;
    private int vy;

    public RecipeEditorScreen(String initialSearch) {
        this(initialSearch, null);
    }

    /**
     * @param newOutput null でなければ、このアイテムを完成品にした新規レシピの状態で開く
     */
    public RecipeEditorScreen(String initialSearch, @Nullable ResourceLocation newOutput) {
        super(Component.translatable("screen.recipecraft.title"));
        this.searchText = initialSearch;
        if (newOutput != null) {
            startNew(newOutput);
        }
    }

    /** このアイテムを完成品にした新規レシピの状態にする。 */
    private void startNew(ResourceLocation output) {
        this.mode = EditMode.VISUAL;
        this.tab = LeftTab.ITEMS;
        this.visual.result = output;
        this.idText = generateId(output);
        this.autoId = true;
        setStatus(tr("msg.recipecraft.new_recipe"), COLOR_INFO);
    }

    /** 閉じたときに戻る画面を決める。 */
    public RecipeEditorScreen returningTo(@Nullable Screen screen) {
        this.parent = screen;
        return this;
    }

    /**
     * このアイテムのレシピを探した状態で開く（1件ならそのまま読み込む）。レシピが無ければ、そのアイテムを完成品にした新規レシピで開く。
     * レシピの索引がまだ無いときは、できあがるのを待ってから切り替える。
     */
    public static RecipeEditorScreen forItem(Item item) {
        RecipeEditorScreen screen = new RecipeEditorScreen("");
        RecipeIndex.request();
        if (RecipeIndex.isReady()) {
            screen.resolveItem(item);
        } else {
            screen.pendingItem = item;
        }
        return screen;
    }

    private void resolveItem(Item item) {
        if (RecipeIndex.count(item) > 0) {
            applyOutputFilter(item);
        } else if (visual.isEmpty() && idText.isEmpty()) {
            startNew(BuiltInRegistries.ITEM.getKey(item));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!RecipeIndex.isReady()) {
            RecipeIndex.request();
        }
        if (searchDelay > 0 && --searchDelay == 0) {
            refreshLeft(true);
        }
        if (pendingItem != null && RecipeIndex.isReady()) {
            Item item = pendingItem;
            pendingItem = null;
            resolveItem(item);
            rebuildWidgets();
        } else if (seenVersion != RecipeIndex.version()) {
            refreshLeft(false); // 索引ができた・レシピが変わった
        }
    }

    // ================================================================== 初期化

    @Override
    protected void init() {
        if (recipeList != null) {
            recipeScroll = recipeList.getScrollAmount();
        }
        if (picker != null) {
            pickerScroll = picker.scrollRow;
        }
        recipeList = null;
        picker = null;
        jsonBox = null;
        if (mode != EditMode.VISUAL) {
            kindList.close();
        }

        int m = 10;
        leftW = Math.min(166, this.width / 3);
        rx = m + leftW + m;
        rw = this.width - rx - m;
        vx = rx + 4;
        vy = 62;

        RecipeIndex.request();
        initLeft(m);
        initRight(m);

        if (loadOnInit) {
            loadOnInit = false;
            send(ActionPacket.Action.LOAD, "");
        }
    }

    private void initLeft(int m) {
        searchBox = new EditBox(this.font, m, m, leftW, 18, tr("gui.recipecraft.search"));
        searchBox.setMaxLength(100);
        searchBox.setHint(outputFilter != null
                ? Component.translatable("gui.recipecraft.filtering", outputFilter.getDescription())
                : tr("gui.recipecraft.search"));
        searchBox.setValue(searchText);
        searchBox.setResponder(s -> {
            searchText = s;
            if (outputFilter != null) {
                outputFilter = null; // 入力したら絞り込みは解除
                searchBox.setHint(tr("gui.recipecraft.search"));
            }
            searchDelay = SEARCH_DELAY;
        });
        addRenderableWidget(searchBox);

        int half = (leftW - 2) / 2;
        Button recipesTab = addRenderableWidget(Button.builder(tr("gui.recipecraft.tab_recipes"),
                b -> switchTab(LeftTab.RECIPES)).bounds(m, 32, half, 20).build());
        Button itemsTab = addRenderableWidget(Button.builder(tr("gui.recipecraft.tab_items"),
                b -> switchTab(LeftTab.ITEMS)).bounds(m + leftW - half, 32, half, 20).build());
        recipesTab.active = tab != LeftTab.RECIPES;
        itemsTab.active = tab != LeftTab.ITEMS;

        if (tab == LeftTab.RECIPES) {
            recipeList = new RecipeList(this.minecraft, leftW, this.height, 56, this.height - m, m);
            addRenderableWidget(recipeList);
            recipeList.refresh(searchText, false);
            recipeList.setScrollAmount(recipeScroll);
        } else {
            addRenderableWidget(Button.builder(tr(itemFilter.key),
                    b -> {
                        itemFilter = itemFilter.next();
                        if (picker != null) {
                            picker.scrollRow = 0;
                        }
                        rebuildWidgets();
                    }).bounds(m, 56, leftW, 20).build());
            picker = new ItemPicker(m, 80, leftW, this.height - m - 80);
            picker.scrollRow = pickerScroll;
            picker.refresh();
            addRenderableWidget(picker);
        }
    }

    private void initRight(int m) {
        idBox = new EditBox(this.font, rx, m, rw - 54, 18, tr("gui.recipecraft.id_hint"));
        idBox.setMaxLength(256);
        idBox.setHint(tr("gui.recipecraft.id_hint"));
        idBox.setValue(idText);
        idBox.setResponder(s -> {
            idText = s;
            if (!settingId) {
                autoId = false; // 手で入力したら自動IDはやめる
            }
        });
        addRenderableWidget(idBox);
        addRenderableWidget(Button.builder(tr("gui.recipecraft.load"),
                b -> send(ActionPacket.Action.LOAD, "")).bounds(rx + rw - 50, m - 1, 50, 20).build());

        addRenderableWidget(Button.builder(
                tr(mode == EditMode.VISUAL ? "gui.recipecraft.switch_to_json" : "gui.recipecraft.switch_to_visual"),
                b -> toggleMode()).bounds(rx + rw - 100, 32, 100, 20).build());

        if (mode == EditMode.VISUAL) {
            // 種類はボタンの下に開く一覧から選ぶ
            addRenderableWidget(Button.builder(Component.translatable("gui.recipecraft.kind_button",
                    tr(visual.kind.translationKey())), b -> kindList.toggle()).bounds(rx, 32, rw - 104, 20).build());
            kindList.layout(VisualRecipe.Kind.available(visual.kind), // 入っているmodの種類だけ
                    visual.kind, rx, 52, rw - 104, this.height - 56);
            if (!isNarrow()) {
                addHelpButton(rx + rw - 20, 58);
            }
            initVisualWidgets();
        } else {
            jsonBox = new MultiLineEditBox(this.font, rx, 58, rw, this.height - 84 - 58,
                    tr("gui.recipecraft.json_hint"), Component.empty());
            jsonBox.setValue(jsonText);
            jsonBox.setValueListener(s -> jsonText = s);
            addRenderableWidget(jsonBox);
        }

        int bw = (rw - 8) / 3;
        int y1 = this.height - 54;
        int y2 = this.height - 30;
        int x1 = rx;
        int x2 = rx + bw + 4;
        int x3 = rx + 2 * (bw + 4);
        // 1段目: 保存して反映 / 一旦保存（ファイルに書くだけ） / 反映する（一旦保存した分をまとめて反映）
        addRenderableWidget(Button.builder(tr("gui.recipecraft.save"), b -> save(false)).bounds(x1, y1, bw, 20).build());
        addRenderableWidget(Button.builder(tr("gui.recipecraft.save_only"), b -> save(true))
                .tooltip(Tooltip.create(tr("gui.recipecraft.save_only_hint"))).bounds(x2, y1, bw, 20).build());
        addRenderableWidget(Button.builder(
                Component.translatable("gui.recipecraft.apply_pending", DEFERRED_IDS.size()),
                b -> {
                    PacketDistributor.sendToServer(new ActionPacket(ActionPacket.Action.APPLY,
                            ResourceLocation.fromNamespaceAndPath(RecipeCraft.MODID, "apply"), "", false));
                    setStatus(tr("msg.recipecraft.sending"), COLOR_INFO);
                }).bounds(x3, y1, bw, 20).build());
        // 2段目: 削除 / 元に戻す / 新規作成 / 閉じる
        int bw4 = (rw - 12) / 4;
        int q1 = rx, q2 = rx + bw4 + 4, q3 = rx + 2 * (bw4 + 4), q4 = rx + 3 * (bw4 + 4);
        addRenderableWidget(Button.builder(tr("gui.recipecraft.delete"),
                b -> send(ActionPacket.Action.DELETE, "")).bounds(q1, y2, bw4, 20).build());
        addRenderableWidget(Button.builder(tr("gui.recipecraft.restore"),
                b -> send(ActionPacket.Action.RESTORE, "")).bounds(q2, y2, bw4, 20).build());
        addRenderableWidget(Button.builder(tr("gui.recipecraft.new"), b -> newRecipe()).bounds(q3, y2, bw4, 20).build());
        addRenderableWidget(Button.builder(tr("gui.recipecraft.close"), b -> onClose()).bounds(q4, y2, bw4, 20).build());
        // バックアップ画面を開く（右上）
        if (mode == EditMode.VISUAL && isNarrow()) {
            addHelpButton(rx, y1 - 24);
        }
        Button backup = addRenderableWidget(Button.builder(tr("gui.recipecraft.backup"),
                b -> this.minecraft.setScreen(new BackupScreen(this))).bounds(x3 + bw - 70, y1 - 24, 70, 20).build());
        if (!BackupScreen.isAvailable()) {
            backup.active = false;
            backup.setTooltip(Tooltip.create(tr("gui.recipecraft.backup_unavailable")));
        }
        if (com.example.recipecraft.client.sync.ClientRecipeSync.emiLoaded()) {
            // 差分更新で表示がずれたときの保険（EMI全体の再読み込み。mod が多いと重い）。文字数が多いので小さく右上に置く
            addRenderableWidget(Button.builder(tr("gui.recipecraft.reload_emi"), b -> {
                com.example.recipecraft.client.sync.ClientRecipeSync.reloadEmi();
                setStatus(tr("msg.recipecraft.emi_reloading"), COLOR_INFO);
            }).bounds(x3 + bw - 144, y1 - 24, 70, 20).build());
        }
    }

    private void initVisualWidgets() {
        if (visual.kind.hasOutput()) {
            int ox = outputX();
            addRenderableWidget(Button.builder(Component.literal("-"), b -> changeCount(-1))
                    .bounds(ox - 2, vy + 44, 14, 14).build());
            addRenderableWidget(Button.builder(Component.literal("+"), b -> changeCount(1))
                    .bounds(ox + 14, vy + 44, 14, 14).build());
        }

        if (visual.kind.family == VisualRecipe.Family.ANVIL) {
            int fx = vx + 120;
            EditBox need = new EditBox(this.font, fx, vy + 10, 60, 16, tr("gui.recipecraft.right_count"));
            need.setFilter(s -> s.matches("[0-9]*"));
            need.setValue(String.valueOf(visual.rightCount));
            need.setResponder(s -> {
                try {
                    visual.rightCount = Mth.clamp(Integer.parseInt(s), 1, MAX_COUNT);
                } catch (NumberFormatException ignored) {
                    // 入力途中
                }
            });
            addRenderableWidget(need);

            EditBox cost = new EditBox(this.font, fx, vy + 42, 60, 16, tr("gui.recipecraft.anvil_cost"));
            cost.setFilter(s -> s.matches("[0-9]*"));
            cost.setValue(String.valueOf(visual.anvilCost));
            cost.setResponder(s -> {
                try {
                    visual.anvilCost = Math.max(1, Integer.parseInt(s));
                } catch (NumberFormatException ignored) {
                    // 入力途中
                }
            });
            addRenderableWidget(cost);
        }

        // 材料の個数（Mekanism・IE・Thermal）と、時間・エネルギー・マナ
        int row = 0;
        for (int slot = 0; slot < visual.kind.countedSlots(); slot++) {
            final int index = slot;
            EditBox amount = new EditBox(this.font, vx + 120, vy + 10 + 32 * row++, 60, 16, tr("gui.recipecraft.input_count"));
            amount.setFilter(s -> s.matches("[0-9]*"));
            amount.setValue(String.valueOf(visual.counts[index]));
            amount.setResponder(s -> {
                try {
                    visual.counts[index] = Mth.clamp(Integer.parseInt(s), 1, MAX_COUNT);
                } catch (NumberFormatException ignored) {
                    // 入力途中
                }
            });
            addRenderableWidget(amount);
        }
        if (visual.kind.hasParam()) {
            EditBox param = new EditBox(this.font, vx + 120, vy + 10 + 32 * row, 60, 16, tr(visual.kind.paramLabel()));
            param.setFilter(s -> s.matches("[0-9]*"));
            param.setValue(String.valueOf(visual.cookTime));
            param.setResponder(s -> {
                try {
                    visual.cookTime = Math.max(0, Integer.parseInt(s));
                } catch (NumberFormatException ignored) {
                    // 入力途中
                }
            });
            addRenderableWidget(param);
            row++;
        }
        if (visual.kind.editsByproducts() && visual.kind.hasOutput()) {
            // Create: 完成品の確率（%）
            addRenderableWidget(percentBox(vx + 120, vy + 10 + 32 * row++, 40, visual.mainChance(), visual::setMainChance));
        }
        if (visual.kind.hasHeat()) {
            // Create: 必要な熱（なし → 加熱 → 超加熱）
            addRenderableWidget(Button.builder(tr("gui.recipecraft.heat." + visual.heat), b -> {
                int i = VisualRecipe.HEAT_LEVELS.indexOf(visual.heat);
                visual.heat = VisualRecipe.HEAT_LEVELS.get((i + 1) % VisualRecipe.HEAT_LEVELS.size());
                rebuildWidgets();
            }).bounds(vx + 120, vy + 10 + 32 * row++, Math.min(100, settingsWidth()), 20).build());
        }
        if (visual.showsByproducts()) {
            // Create: 副産物（アイテム・個数・確率）
            int lastPage = (byproductCells() - 1) / byproductsPerPage();
            byproductPage = Mth.clamp(byproductPage, 0, lastPage);
            if (lastPage > 0) {
                // 画面が狭くて全部は並ばないときは、ページで切り替える
                Button prev = Button.builder(Component.literal("<"), b -> {
                    byproductPage--;
                    rebuildWidgets();
                }).bounds(rx + rw - 30, byproductTop() - 14, 14, 13).build();
                prev.active = byproductPage > 0;
                addRenderableWidget(prev);
                Button next = Button.builder(Component.literal(">"), b -> {
                    byproductPage++;
                    rebuildWidgets();
                }).bounds(rx + rw - 14, byproductTop() - 14, 14, 13).build();
                next.active = byproductPage < lastPage;
                addRenderableWidget(next);
            }
            int colW = byproductColW();
            for (int i = 0; i < visual.byproducts.size(); i++) {
                if (!byproductVisible(i)) {
                    continue;
                }
                VisualRecipe.Byproduct bp = visual.byproducts.get(i);
                int x = byproductX(i);
                int y = byproductY(i);
                addRenderableWidget(percentBox(x + 22, y + 1, colW - 56, bp.chance, c -> bp.chance = c));
                final int index = i;
                addRenderableWidget(Button.builder(Component.literal("×"), b -> {
                    visual.byproducts.remove(index);
                    rebuildWidgets();
                }).tooltip(Tooltip.create(tr("gui.recipecraft.byproduct_remove"))).bounds(x + colW - 22, y + 1, 16, 16).build());
            }
            if (visual.byproducts.size() < visual.kind.maxByproducts() && byproductVisible(visual.byproducts.size())) {
                addRenderableWidget(Button.builder(tr("gui.recipecraft.byproduct_add"), b -> {
                    visual.byproducts.add(new VisualRecipe.Byproduct());
                    byproductPage = (byproductCells() - 1) / byproductsPerPage();
                    rebuildWidgets();
                }).bounds(byproductX(visual.byproducts.size()), byproductY(visual.byproducts.size()), colW - 6, 16).build());
            }
        }
        if (visual.kind.family == VisualRecipe.Family.INSCRIBER) {
            // AE2 刻印機: 刻印（上下は残る）/ プレス（すべて消費）
            addRenderableWidget(Button.builder(tr("gui.recipecraft.inscriber_mode." + visual.inscriberMode), b -> {
                visual.inscriberMode = "press".equals(visual.inscriberMode) ? "inscribe" : "press";
                rebuildWidgets();
            }).tooltip(Tooltip.create(tr("gui.recipecraft.inscriber_mode_hint"))).bounds(vx + 120, vy + 18, Math.min(150, settingsWidth()), 20).build());
        }

        if (visual.kind.hasCookSettings()) {
            int fx = vx + 120;
            EditBox xp = new EditBox(this.font, fx, vy + 10, 60, 16, tr("gui.recipecraft.experience"));
            xp.setFilter(s -> s.matches("[0-9]*\\.?[0-9]*"));
            xp.setValue(String.valueOf(visual.experience));
            xp.setResponder(s -> {
                try {
                    visual.experience = Float.parseFloat(s);
                } catch (NumberFormatException ignored) {
                    // 入力途中
                }
            });
            addRenderableWidget(xp);

            EditBox time = new EditBox(this.font, fx, vy + 42, 60, 16, tr("gui.recipecraft.cook_time"));
            time.setFilter(s -> s.matches("[0-9]*"));
            time.setValue(String.valueOf(visual.cookTime));
            time.setResponder(s -> {
                try {
                    visual.cookTime = Math.max(1, Integer.parseInt(s));
                } catch (NumberFormatException ignored) {
                    // 入力途中
                }
            });
            addRenderableWidget(time);
        }
    }

    /** 画面が狭くて、右上の「？」が設定の欄と重なるか。 */
    private boolean isNarrow() {
        return settingsWidth() < 90;
    }

    /** 設定の欄（完成品の右）に使える幅。 */
    private int settingsWidth() {
        return rx + rw - (vx + 120);
    }

    private void addHelpButton(int x, int y) {
        addRenderableWidget(Button.builder(Component.literal("?"), b -> {
        }).tooltip(Tooltip.create(tr("gui.recipecraft.help"))).bounds(x, y, 20, 20).build());
    }

    /** 確率（%）の入力欄。0〜100 を 0〜1 にして渡す。 */
    private EditBox percentBox(int x, int y, int w, float value, java.util.function.Consumer<Float> setter) {
        EditBox box = new EditBox(this.font, x, y, w, 16, tr("gui.recipecraft.chance"));
        box.setFilter(s -> s.matches("[0-9]*\\.?[0-9]*"));
        float percent = value * 100f;
        box.setValue(percent == Math.round(percent) ? String.valueOf(Math.round(percent)) : String.valueOf(percent));
        box.setResponder(s -> {
            try {
                setter.accept(Mth.clamp(Float.parseFloat(s), 0f, 100f) / 100f);
            } catch (NumberFormatException ignored) {
                // 入力途中
            }
        });
        return box;
    }

    /** 副産物の欄の一番上（材料の枠の下）。 */
    private int byproductTop() {
        return vy + 76;
    }

    /** 副産物の表示ページ（画面が狭いときだけ使う）。 */
    private int byproductPage;

    /** 並べる数（副産物＋追加ボタン）。 */
    private int byproductCells() {
        int n = visual.byproducts.size();
        return n < visual.kind.maxByproducts() ? n + 1 : n;
    }

    /** ふつうの間隔では右にはみ出すか（はみ出すなら、間隔と幅をつめる）。 */
    private boolean byproductTight() {
        int rows = Math.max(1, (this.height - 84 - byproductTop()) / 20);
        return (byproductCells() + rows - 1) / rows * 96 - 6 > rw - 4;
    }

    /** 1列に並べられる副産物の数（下のボタンと重ならないように）。 */
    private int byproductRows() {
        return Math.max(1, byproductTight() ? (this.height - 78 - byproductTop()) / 18
                : (this.height - 84 - byproductTop()) / 20);
    }

    private int byproductCols() {
        int rows = byproductRows();
        return Mth.clamp((byproductCells() + rows - 1) / rows, 1, Math.max(1, (rw - 4) / 88));
    }

    private int byproductColW() {
        return Math.min(96, (rw - 4) / byproductCols());
    }

    private int byproductsPerPage() {
        return byproductRows() * byproductCols();
    }

    private boolean byproductVisible(int index) {
        return index / byproductsPerPage() == byproductPage;
    }

    private int byproductX(int index) {
        return vx + index % byproductsPerPage() / byproductRows() * byproductColW();
    }

    private int byproductY(int index) {
        return byproductTop() + index % byproductsPerPage() % byproductRows() * (byproductTight() ? 18 : 20);
    }

    private static final int BYPRODUCT_BASE = -100;

    private static boolean isByproduct(int index) {
        return index <= BYPRODUCT_BASE;
    }

    // ================================================================== 操作

    private static MutableComponent tr(String key) {
        return Component.translatable(key);
    }

    private void setStatus(Component text, int color) {
        this.status = text;
        this.statusColor = color;
    }

    private static Component indexing() {
        return Component.translatable("gui.recipecraft.indexing", RecipeIndex.percent());
    }

    private void switchTab(LeftTab newTab) {
        tab = newTab;
        rebuildWidgets();
    }

    private void refreshLeft(boolean resetScroll) {
        searchDelay = 0;
        if (recipeList != null) {
            recipeList.refresh(searchText, resetScroll);
        }
        if (picker != null) {
            if (resetScroll) {
                picker.scrollRow = 0;
            }
            picker.refresh();
        }
    }

    private void setIdProgrammatically(String id) {
        idText = id;
        if (idBox != null) {
            settingId = true;
            idBox.setValue(id);
            settingId = false;
        }
    }

    private void toggleMode() {
        if (mode == EditMode.VISUAL) {
            try {
                jsonText = visual.isEmpty() ? "" : VisualRecipe.pretty(visual.toJson(false));
            } catch (VisualRecipe.InvalidRecipeException ignored) {
                // strict=false では発生しない
            }
            mode = EditMode.JSON;
        } else {
            if (jsonText.isBlank()) {
                visual = new VisualRecipe();
            } else {
                try {
                    JsonElement el = JsonParser.parseString(jsonText);
                    if (!el.isJsonObject()) {
                        throw new JsonParseException("JSON object expected");
                    }
                    visual = VisualRecipe.fromJson(el.getAsJsonObject());
                } catch (VisualRecipe.UnsupportedRecipeException e) {
                    setStatus(Component.translatable("msg.recipecraft.cannot_visual", e.reason), COLOR_ERROR);
                    return;
                } catch (RuntimeException e) {
                    setStatus(Component.translatable("msg.recipecraft.json_parse_error", String.valueOf(e.getMessage())), COLOR_ERROR);
                    return;
                }
            }
            mode = EditMode.VISUAL;
            held = null;
        }
        preferredMode = mode;
        rebuildWidgets();
    }

    private void newRecipe() {
        visual = new VisualRecipe();
        held = null;
        jsonText = mode == EditMode.JSON ? TEMPLATE : "";
        setIdProgrammatically("");
        autoId = true;
        setStatus(tr(mode == EditMode.VISUAL ? "msg.recipecraft.new_recipe" : "msg.recipecraft.new_recipe_json"), COLOR_INFO);
        rebuildWidgets();
    }

    private void save(boolean saveOnly) {
        String json;
        if (mode == EditMode.VISUAL) {
            try {
                json = VisualRecipe.pretty(visual.toJson(true));
            } catch (VisualRecipe.InvalidRecipeException e) {
                setStatus(Component.translatable(e.messageKey, e.args), COLOR_ERROR);
                return;
            }
            jsonText = json;
        } else {
            json = jsonText;
            // 1.20.1 の書き方（acceptMirrored、完成品の "item" など）で書かれていたら 1.21 の書き方に直す
            try {
                com.google.gson.JsonElement parsed = JsonParser.parseString(jsonText);
                if (parsed.isJsonObject()) {
                    com.google.gson.JsonObject before = parsed.getAsJsonObject().deepCopy();
                    com.google.gson.JsonObject after = VisualRecipe.upgradeLegacy(parsed.getAsJsonObject());
                    if (!before.equals(after)) {
                        json = VisualRecipe.pretty(after);
                        jsonText = json;
                        if (jsonBox != null) {
                            jsonBox.setValue(json);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // JSONとして読めないときは、そのまま送ってサーバーのエラーを見せる
            }
        }
        send(ActionPacket.Action.SAVE, json, saveOnly);
    }

    private void send(ActionPacket.Action action, String json) {
        send(action, json, false);
    }

    private void send(ActionPacket.Action action, String json, boolean saveOnly) {
        String raw = idText.trim();
        ResourceLocation id = raw.isEmpty() ? null : ResourceLocation.tryParse(raw);
        if (id == null) {
            setStatus(tr("msg.recipecraft.bad_id"), COLOR_ERROR);
            return;
        }
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            setStatus(tr("msg.recipecraft.too_large"), COLOR_ERROR);
            return;
        }
        PacketDistributor.sendToServer(new ActionPacket(action, id, json, false, saveOnly));
        setStatus(tr("msg.recipecraft.sending"), COLOR_INFO);
    }

    private void selectRecipe(ResourceLocation id) {
        setIdProgrammatically(id.toString());
        autoId = false;
        send(ActionPacket.Action.LOAD, "");
    }

    /** サーバーからの結果を受け取る。 */
    public void onResult(ResultPacket packet) {
        Component message = packet.detail().isEmpty()
                ? tr(packet.messageKey())
                : Component.translatable(packet.messageKey(), packet.detail());
        setStatus(message, packet.ok() ? COLOR_OK : COLOR_ERROR);
        if (!packet.ok()) {
            return;
        }

        switch (packet.action()) {
            case LOAD -> {
                jsonText = packet.json();
                autoId = false;
                held = null;
                mode = preferredMode;
                if (mode == EditMode.VISUAL) {
                    try {
                        visual = VisualRecipe.fromJson(JsonParser.parseString(jsonText).getAsJsonObject());
                    } catch (VisualRecipe.UnsupportedRecipeException e) {
                        mode = EditMode.JSON;
                        setStatus(Component.translatable("msg.recipecraft.unsupported_visual", e.reason), COLOR_WARN);
                    } catch (RuntimeException e) {
                        mode = EditMode.JSON;
                    }
                }
                rebuildWidgets();
            }
            case SAVE, DELETE, RESTORE, APPLY -> {
                if (packet.action() == ActionPacket.Action.SAVE || packet.action() == ActionPacket.Action.DELETE) {
                    autoId = false;
                }
                rebuildWidgets(); // 反映待ちの数と、左の一覧（変更はもう届いている）を新しくする
            }
            default -> {
            }
        }
    }

    // ---- 作業台モードの枠

    private record SlotRect(int index, int x, int y, int size) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + size && my >= y && my < y + size;
        }
    }

    /** メカニカルクラフト（9×9）の枠の大きさ。画面が低いときは、下のボタンと重ならないように小さくする。 */
    private int mechSlot() {
        return Mth.clamp((this.height - 84 - vy) / 9, 9, SLOT);
    }

    private int outputX() {
        return switch (visual.kind.family) {
            case CRAFTING, SMITHING, MULTI, POT -> vx + 80;
            case ANVIL, DUAL -> vx + 72;
            case MECH_CRAFTING -> vx + 9 * mechSlot() + 20;
            default -> vx + 44;
        };
    }

    private int arrowX() {
        return switch (visual.kind.family) {
            case CRAFTING, MULTI, POT -> vx + 62;
            case SMITHING -> vx + 60;
            case ANVIL, DUAL -> vx + 52;
            case MECH_CRAFTING -> vx + 9 * mechSlot() + 4;
            default -> vx + 26;
        };
    }

    private List<SlotRect> slots() {
        List<SlotRect> list = new ArrayList<>();
        switch (visual.kind.family) {
            case CRAFTING -> {
                for (int i = 0; i < 9; i++) {
                    list.add(new SlotRect(i, vx + (i % 3) * SLOT, vy + (i / 3) * SLOT, SLOT));
                }
            }
            case SMITHING -> {
                for (int i = 0; i < 3; i++) {
                    list.add(new SlotRect(i, vx + i * SLOT, vy + 18, SLOT));
                }
            }
            case ANVIL -> {
                list.add(new SlotRect(0, vx, vy + 18, SLOT));
                list.add(new SlotRect(1, vx + 28, vy + 18, SLOT));
            }
            case DUAL -> {
                list.add(new SlotRect(0, vx, vy + 18, SLOT));
                list.add(new SlotRect(1, vx + 28, vy + 18, SLOT));
            }
            case MULTI -> {
                for (int i = 0; i < 9; i++) {
                    list.add(new SlotRect(i, vx + (i % 3) * SLOT, vy + (i / 3) * SLOT, SLOT));
                }
            }
            case POT -> {
                // 料理鍋: 材料 3×2 と、その下に容器
                for (int i = 0; i < VisualRecipe.POT_INPUTS; i++) {
                    list.add(new SlotRect(i, vx + (i % 3) * SLOT, vy + (i / 3) * SLOT, SLOT));
                }
                list.add(new SlotRect(VisualRecipe.CONTAINER_SLOT, vx, vy + 46, SLOT));
            }
            case MECH_CRAFTING -> {
                // Create のメカニカルクラフト（9×9）
                int size = mechSlot();
                for (int i = 0; i < 81; i++) {
                    list.add(new SlotRect(i, vx + (i % 9) * size, vy + (i / 9) * size, size));
                }
            }
            case INSCRIBER -> {
                // AE2 の刻印機（上・中央・下）
                for (int i = 0; i < 3; i++) {
                    list.add(new SlotRect(i, vx, vy + i * (SLOT + 1), SLOT));
                }
            }
            default -> list.add(new SlotRect(0, vx, vy + 18, SLOT));
        }
        if (visual.kind.hasOutput()) {
            list.add(new SlotRect(-1, outputX(), vy + 14, BIG_SLOT));
        }
        if (visual.showsByproducts()) {
            for (int i = 0; i < visual.byproducts.size(); i++) {
                if (byproductVisible(i)) {
                    list.add(new SlotRect(BYPRODUCT_BASE - i, byproductX(i), byproductY(i), SLOT));
                }
            }
        }
        return list;
    }

    /** 枠の役割（鍛冶台・金床のみ）。 */
    @Nullable
    private String slotRoleKey(int index) {
        return switch (visual.kind.family) {
            case SMITHING -> new String[]{"recipecraft.slot.template", "recipecraft.slot.base", "recipecraft.slot.addition"}[index];
            case ANVIL -> index == 0 ? "recipecraft.slot.left" : "recipecraft.slot.right";
            default -> {
                String role = visual.kind.role(index);
                yield role == null ? null : "recipecraft.slot." + role;
            }
        };
    }

    @Nullable
    private SlotRect slotAt(double mx, double my) {
        if (mode != EditMode.VISUAL) {
            return null;
        }
        for (SlotRect s : slots()) {
            if (s.contains(mx, my)) {
                return s;
            }
        }
        return null;
    }

    private void clickSlot(SlotRect s, int button) {
        if (isByproduct(s.index())) {
            VisualRecipe.Byproduct bp = visual.byproducts.get(BYPRODUCT_BASE - s.index());
            if (button == 1) {
                visual.byproducts.remove(bp); // 右クリックで副産物を消す
                rebuildWidgets();
            } else if (button == 0) {
                if (held != null && held.tag()) {
                    setStatus(tr("msg.recipecraft.tag_not_output"), COLOR_ERROR);
                } else if (held != null) {
                    bp.id = held.id();
                } else if (bp.id != null) {
                    held = Ingr.item(bp.id);
                }
            }
            return;
        }
        if (s.index() < 0) {
            if (button == 1) {
                visual.result = null;
                visual.resultTag = false;
                visual.resultExtra = new com.google.gson.JsonObject();
            } else if (button == 0) {
                if (held != null) {
                    if (held.tag() && visual.kind.allowsTagResult()) {
                        // IE は完成品にタグを使える（例: #forge:dusts/iron）
                        setResult(held.id());
                        visual.resultTag = true;
                    } else if (held.tag()) {
                        setStatus(tr("msg.recipecraft.tag_not_output"), COLOR_ERROR);
                    } else {
                        setResult(held.id());
                    }
                } else if (visual.result != null) {
                    held = visual.resultTag ? Ingr.ofTag(visual.result) : Ingr.item(visual.result);
                }
            }
            return;
        }

        int i = s.index();
        if (button == 1) {
            visual.grid[i] = null;
        } else if (button == 0) {
            boolean container = visual.kind == VisualRecipe.Kind.FD_COOKING && i == VisualRecipe.CONTAINER_SLOT;
            if (container && held != null && held.tag()) {
                setStatus(tr("msg.recipecraft.container_item"), COLOR_ERROR);
            } else if (!container && hasControlDown() && visual.grid[i] != null) {
                cycleTag(i);
            } else if (held != null) {
                visual.grid[i] = held;
            } else if (visual.grid[i] != null) {
                held = visual.grid[i];
            }
        }
    }

    private void setResult(ResourceLocation id) {
        if (!id.equals(visual.result)) {
            visual.resultExtra = new com.google.gson.JsonObject();
        }
        visual.result = id;
        visual.resultTag = false;
        visual.count = Mth.clamp(visual.count, 1, visual.kind.maxResult());
        if (autoId || idText.isBlank()) {
            setIdProgrammatically(generateId(id));
            autoId = true;
        }
    }

    private void changeCount(int delta) {
        if (visual.result != null) {
            visual.count = Mth.clamp(visual.count + delta, 1, visual.kind.maxResult());
        }
    }

    /** Ctrl+クリック: アイテム → そのアイテムのタグ1 → タグ2 → … → アイテム と切り替える。 */
    private void cycleTag(int index) {
        Ingr cur = visual.grid[index];
        Item baseItem;
        ResourceLocation currentTag = null;
        if (cur.tag()) {
            currentTag = cur.id();
            List<Item> items = tagItems(cur.id());
            if (items.isEmpty()) {
                return;
            }
            baseItem = items.get(0);
        } else {
            baseItem = BuiltInRegistries.ITEM.getOptional(cur.id()).orElse(null);
            if (baseItem == null) {
                return;
            }
        }

        @SuppressWarnings("deprecation")
        List<ResourceLocation> tags = baseItem.builtInRegistryHolder().tags()
                .map(TagKey::location)
                .sorted(Comparator.comparing(ResourceLocation::toString))
                .toList();
        if (tags.isEmpty()) {
            setStatus(tr("msg.recipecraft.no_tags"), COLOR_WARN);
            return;
        }
        if (currentTag == null) {
            visual.grid[index] = Ingr.ofTag(tags.get(0));
        } else {
            int idx = tags.indexOf(currentTag);
            if (idx < 0 || idx + 1 >= tags.size()) {
                visual.grid[index] = Ingr.item(BuiltInRegistries.ITEM.getKey(baseItem));
            } else {
                visual.grid[index] = Ingr.ofTag(tags.get(idx + 1));
            }
        }
    }

    /** 一覧をこのアイテムのレシピだけに絞る。1件ならそのレシピを読み込む。 */
    private void applyOutputFilter(Item item) {
        int count = RecipeIndex.count(item);
        outputFilter = item;
        searchText = "";
        tab = LeftTab.RECIPES;
        recipeScroll = 0;
        setStatus(Component.translatable("msg.recipecraft.showing_recipes_for",
                item.getDescription(), count), COLOR_INFO);
        if (count == 1) {
            setIdProgrammatically(RecipeIndex.recipesFor(item, 1).get(0).id().toString());
            autoId = false;
            loadOnInit = true;
        }
    }

    private void showRecipesFor(Item item) {
        if (!RecipeIndex.isReady()) {
            setStatus(indexing(), COLOR_INFO);
            return;
        }
        if (RecipeIndex.count(item) == 0) {
            setStatus(Component.translatable("msg.recipecraft.no_recipes_for", item.getDescription()), COLOR_WARN);
            return;
        }
        held = null;
        applyOutputFilter(item);
        rebuildWidgets(); // loadOnInit が立っていれば init の最後で読み込む
    }

    private void onPickerClick(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (hasControlDown()) {
            showRecipesFor(item);
            return;
        }
        if (mode == EditMode.JSON) {
            this.minecraft.keyboardHandler.setClipboard(id.toString());
            setStatus(Component.translatable("msg.recipecraft.copied", id.toString()), COLOR_INFO);
            return;
        }
        if (hasShiftDown()) {
            setResult(id);
        } else {
            held = Ingr.item(id);
        }
    }

    // ---- 入力イベント

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (kindList.isOpen()) {
            kindList.click(mx, my, button);
            return true; // 一覧を開いている間は、下の画面は操作しない
        }
        SlotRect s = slotAt(mx, my);
        if (s != null) {
            clickSlot(s, button);
            return true;
        }
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        if (button == 1 && held != null) {
            held = null;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (kindList.isOpen()) {
            kindList.drag(my);
            return true;
        }
        SlotRect s = slotAt(mx, my);
        if (s != null && s.index() >= 0) {
            if (button == 0 && held != null && !hasControlDown()) {
                visual.grid[s.index()] = held;
                return true;
            }
            if (button == 1) {
                visual.grid[s.index()] = null;
                return true;
            }
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (kindList.isOpen()) {
            kindList.release();
            return true;
        }
        boolean handled = picker != null && picker.handleRelease(button);
        return super.mouseReleased(mx, my, button) || handled;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (kindList.isOpen()) {
            kindList.scrollBy(scrollY);
            return true;
        }
        SlotRect s = slotAt(mx, my);
        if (s != null && isByproduct(s.index())) {
            VisualRecipe.Byproduct bp = visual.byproducts.get(BYPRODUCT_BASE - s.index());
            bp.count = Mth.clamp(bp.count + (scrollY > 0 ? 1 : -1), 1, MAX_COUNT);
            return true;
        }
        if (s != null && s.index() < 0) {
            changeCount(scrollY > 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (kindList.isOpen()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                kindList.close(); // Esc は一覧を閉じるだけ
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && held != null) {
            held = null;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * チェストなどの画面から開いたときは、その画面に戻る。
     * 戻らずに消してしまうと、サーバーではチェストが開いたままになり、次に開いたインベントリの操作が効かなくなる。
     */
    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    // ================================================================== 描画

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        if (kindList.isOpen()) {
            super.render(g, -1, -1, partialTick);
            drawContents(g, -1, -1);
            kindList.render(g, mx, my);
            return;
        }
        super.render(g, mx, my, partialTick); // 背景は Screen.render が描く
        drawContents(g, mx, my);
    }

    private void drawContents(GuiGraphics g, int mx, int my) {

        if (!RecipeIndex.isReady() && (recipeList != null || itemFilter != ItemFilter.ALL)) {
            g.drawCenteredString(this.font, indexing(), 10 + leftW / 2, this.height / 2, 0xFFFFFF);
        }

        int statusW = Math.max(60, rw - (com.example.recipecraft.client.sync.ClientRecipeSync.emiLoaded() ? 152 : 78));
        List<FormattedCharSequence> lines = this.font.split(status, statusW);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            g.drawString(this.font, lines.get(i), rx, this.height - 78 + i * 10, statusColor, false);
        }
        if (lines.size() > 2) {
            g.drawString(this.font, "…", rx + this.font.width(lines.get(1)), this.height - 68, statusColor, false); // 続きがある
        }
        boolean overStatus = lines.size() > 2 && mx >= rx && mx < rx + statusW
                && my >= this.height - 80 && my < this.height - 56;

        SlotRect hovered = null;
        if (mode == EditMode.VISUAL) {
            hovered = slotAt(mx, my);
            renderVisual(g, hovered);
        }

        if (held == null) {
            if (overStatus) {
                // 長いメッセージ（エラーなど）は、カーソルを合わせると全文を出す
                g.renderTooltip(this.font, this.font.split(status, Math.max(120, this.width - 40)), mx, my);
            } else if (hovered != null) {
                renderSlotTooltip(g, hovered, mx, my);
            } else if (picker != null) {
                Item item = picker.itemAt(mx, my);
                if (item != null) {
                    List<Component> tip = new ArrayList<>(Screen.getTooltipFromItem(this.minecraft, new ItemStack(item)));
                    int n = picker.recipeCount(item);
                    tip.add((n > 0 ? Component.translatable("gui.recipecraft.recipe_count", n)
                            : tr("gui.recipecraft.recipe_count_none")).withStyle(ChatFormatting.AQUA));
                    tip.add(tr(mode == EditMode.JSON ? "gui.recipecraft.picker_hint_copy" : "gui.recipecraft.picker_hint_click")
                            .withStyle(ChatFormatting.GRAY));
                    if (mode == EditMode.VISUAL) {
                        tip.add(tr("gui.recipecraft.picker_hint_shift").withStyle(ChatFormatting.GRAY));
                    }
                    if (n > 0) {
                        tip.add(tr("gui.recipecraft.picker_hint_ctrl").withStyle(ChatFormatting.GRAY));
                    }
                    g.renderComponentTooltip(this.font, tip, mx, my);
                }
            }
        } else {
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            g.renderItem(displayStack(held), mx - 8, my - 8);
            g.pose().popPose();
        }
    }

    private void renderVisual(GuiGraphics g, @Nullable SlotRect hovered) {
        for (SlotRect s : slots()) {
            g.fill(s.x(), s.y(), s.x() + s.size(), s.y() + s.size(), 0xFF373737);
            g.fill(s.x() + 1, s.y() + 1, s.x() + s.size() - 1, s.y() + s.size() - 1, 0xFF8B8B8B);
            if (s.equals(hovered)) {
                g.fill(s.x() + 1, s.y() + 1, s.x() + s.size() - 1, s.y() + s.size() - 1, 0xFFC5C5C5);
            }

            int ix = s.x() + (s.size() - 16) / 2;
            int iy = s.y() + (s.size() - 16) / 2;
            if (isByproduct(s.index())) {
                VisualRecipe.Byproduct bp = visual.byproducts.get(BYPRODUCT_BASE - s.index());
                if (bp.id != null) {
                    ItemStack stack = itemStack(bp.id);
                    stack.setCount(bp.count);
                    g.renderItem(stack, ix, iy);
                    g.renderItemDecorations(this.font, stack, ix, iy);
                }
            } else if (s.index() < 0) {
                if (visual.result != null) {
                    ItemStack stack = resultStack();
                    stack.setCount(visual.count);
                    g.renderItem(stack, ix, iy);
                    g.renderItemDecorations(this.font, stack, ix, iy);
                }
            } else {
                Ingr in = visual.grid[s.index()];
                if (in != null) {
                    if (s.size() < SLOT) {
                        float scale = (s.size() - 2) / 16f;
                        g.pose().pushPose();
                        g.pose().translate(s.x() + 1, s.y() + 1, 0);
                        g.pose().scale(scale, scale, 1f);
                        g.renderItem(displayStack(in), 0, 0);
                        g.pose().popPose();
                    } else {
                        g.renderItem(displayStack(in), ix, iy);
                    }
                    if (in.tag()) {
                        g.pose().pushPose();
                        g.pose().translate(0, 0, 200);
                        g.drawString(this.font, "#", s.x() + 1, s.y() + 1, 0xFFFF55, true);
                        g.pose().popPose();
                    }
                }
            }
        }

        if (visual.kind.hasOutput()) {
            g.drawString(this.font, "→", arrowX(), vy + 23, 0xFFFFFF, true);
        }

        if (visual.kind.hasCookSettings()) {
            g.drawString(this.font, tr("gui.recipecraft.experience"), vx + 120, vy, 0xE0E0E0, false);
            g.drawString(this.font, tr("gui.recipecraft.cook_time"), vx + 120, vy + 32, 0xE0E0E0, false);
        }
        if (visual.kind.family == VisualRecipe.Family.ANVIL) {
            g.drawString(this.font, "+", vx + 21, vy + 23, 0xFFFFFF, true);
            g.drawString(this.font, tr("gui.recipecraft.right_count"), vx + 120, vy, 0xE0E0E0, false);
            g.drawString(this.font, tr("gui.recipecraft.anvil_cost"), vx + 120, vy + 32, 0xE0E0E0, false);
        }
        int labelRow = 0;
        for (int slot = 0; slot < visual.kind.countedSlots(); slot++) {
            Component label = visual.kind.countedSlots() == 1 ? tr("gui.recipecraft.input_count")
                    : Component.translatable("gui.recipecraft.count_of", tr("recipecraft.slot." + visual.kind.role(slot)));
            g.drawString(this.font, label, vx + 120, vy + 32 * labelRow++, 0xE0E0E0, false);
        }
        if (visual.kind.hasParam()) {
            g.drawString(this.font, tr(visual.kind.paramLabel()), vx + 120, vy + 32 * labelRow++, 0xE0E0E0, false);
        }
        if (visual.kind.editsByproducts() && visual.kind.hasOutput()) {
            g.drawString(this.font, tr("gui.recipecraft.main_chance"), vx + 120, vy + 32 * labelRow++, 0xE0E0E0, false);
        }
        if (visual.kind.hasHeat()) {
            g.drawString(this.font, tr("gui.recipecraft.heat"), vx + 120, vy + 32 * labelRow++, 0xE0E0E0, false);
        }
        if (visual.kind.family == VisualRecipe.Family.DUAL) {
            g.drawString(this.font, "+", vx + 21, vy + 23, 0xFFFFFF, true);
        }
        int noteY = vy + 64;
        if (visual.kind == VisualRecipe.Kind.FD_COOKING) {
            g.drawString(this.font, tr("recipecraft.slot.container"), vx + 22, vy + 51, 0xE0E0E0, false);
            noteY = vy + 68;
        }
        if (visual.kind.family == VisualRecipe.Family.MECH_CRAFTING) {
            noteY = vy + 9 * mechSlot() + 4;
        }
        if (visual.showsByproducts()) {
            g.drawString(this.font, tr("gui.recipecraft.byproducts"), vx, byproductTop() - 10, 0xE0E0E0, false);
            for (int i = 0; i < visual.byproducts.size(); i++) {
                if (byproductVisible(i)) {
                    g.drawString(this.font, "%", byproductX(i) + byproductColW() - 32, byproductY(i) + 5, 0xE0E0E0, false);
                }
            }
            noteY = byproductTop() + Math.min(byproductRows(), visual.byproducts.size() + 1) * 20;
        }
        noteY = Math.min(noteY, this.height - 94); // 下のメッセージと重ならないように
        if (visual.extraResults.size() > 0) {
            g.drawString(this.font, Component.translatable("gui.recipecraft.extra_results", visual.extraResults.size()),
                    vx, noteY, 0xA0A0A0, false);
            noteY += 10;
        }
        if (visual.hasKeptSettings()) {
            g.drawString(this.font, tr("gui.recipecraft.kept_settings"), vx, noteY, 0xA0A0A0, false);
        }
        if (visual.kind == VisualRecipe.Kind.SMITHING_TRIM) {
            g.drawString(this.font, tr("gui.recipecraft.trim_note"), vx, vy + 44, 0xE0E0E0, true);
        }
    }

    private void renderSlotTooltip(GuiGraphics g, SlotRect s, int mx, int my) {
        List<Component> lines = new ArrayList<>();
        if (isByproduct(s.index())) {
            VisualRecipe.Byproduct bp = visual.byproducts.get(BYPRODUCT_BASE - s.index());
            if (bp.id == null) {
                lines.add(tr("gui.recipecraft.output_empty"));
            } else {
                lines.addAll(Screen.getTooltipFromItem(this.minecraft, itemStack(bp.id)));
            }
            lines.add(tr("gui.recipecraft.byproduct_hint").withStyle(ChatFormatting.GRAY));
            g.renderComponentTooltip(this.font, lines, mx, my);
            return;
        }
        if (s.index() < 0) {
            if (visual.result == null) {
                lines.add(tr("gui.recipecraft.output_empty"));
            } else {
                lines.addAll(Screen.getTooltipFromItem(this.minecraft, resultStack()));
                if (visual.resultTag) {
                    lines.add(Component.literal("#" + visual.result).withStyle(ChatFormatting.YELLOW));
                }
            }
            lines.add(tr("gui.recipecraft.output_hint").withStyle(ChatFormatting.GRAY));
        } else {
            Ingr in = visual.grid[s.index()];
            String role = slotRoleKey(s.index());
            if (role != null) {
                lines.add(tr(role).withStyle(ChatFormatting.AQUA));
            }
            if (in == null) {
                if (!lines.isEmpty()) {
                    g.renderComponentTooltip(this.font, lines, mx, my);
                }
                return;
            }
            if (in.tag()) {
                lines.add(Component.translatable("gui.recipecraft.tag_tooltip", in.id().toString())
                        .withStyle(ChatFormatting.YELLOW));
                lines.add(displayStack(in).getHoverName());
            } else {
                lines.addAll(Screen.getTooltipFromItem(this.minecraft, itemStack(in.id())));
            }
            lines.add(tr("gui.recipecraft.slot_hint").withStyle(ChatFormatting.GRAY));
        }
        g.renderComponentTooltip(this.font, lines, mx, my);
    }

    // ================================================================== ヘルパー

    /** 完成品の表示用（IE のタグの完成品は中身を切り替えて表示する）。 */
    private ItemStack resultStack() {
        return visual.resultTag ? displayStack(Ingr.ofTag(visual.result)) : itemStack(visual.result);
    }

    private static ItemStack itemStack(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id)
                .filter(item -> item != Items.AIR)
                .map(item -> new ItemStack(item))
                .orElseGet(() -> new ItemStack(Items.BARRIER));
    }

    private static List<Item> tagItems(ResourceLocation tag) {
        return BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, tag))
                .map(set -> set.stream().map(Holder::value).toList())
                .orElse(List.of());
    }

    /** タグは中身のアイテムを1秒ごとに切り替えて表示する。 */
    private static ItemStack displayStack(Ingr in) {
        if (!in.tag()) {
            return itemStack(in.id());
        }
        List<Item> items = tagItems(in.id());
        if (items.isEmpty()) {
            return new ItemStack(Items.BARRIER);
        }
        return new ItemStack(items.get((int) ((System.currentTimeMillis() / 1000L) % items.size())));
    }

    /** 新規レシピのID。例: recipecraft:stick、他modなら recipecraft:modid_item（重複時は _2, _3…）。 */
    private static String generateId(ResourceLocation output) {
        String base = output.getNamespace().equals("minecraft")
                ? output.getPath()
                : output.getNamespace() + "_" + output.getPath();
        Minecraft mc = Minecraft.getInstance();
        ResourceLocation candidate = ResourceLocation.fromNamespaceAndPath(RecipeCraft.MODID, base);
        int n = 2;
        while (mc.level != null && (mc.level.getRecipeManager().byKey(candidate).isPresent()
                || SAVED_IDS.contains(candidate.toString()))) {
            candidate = ResourceLocation.fromNamespaceAndPath(RecipeCraft.MODID, base + "_" + n++);
        }
        return candidate.toString();
    }

    // ================================================================== 種類の一覧

    /** 「種類」ボタンの下に開く、スクロールできる一覧。 */
    private class KindList {
        private static final int ROW = 14;
        private static final int BAR = 6;
        private List<VisualRecipe.Kind> kinds = List.of();
        private VisualRecipe.Kind current;
        private int x, y, w, rows, scroll;
        private boolean open, dragging;

        boolean isOpen() {
            return open;
        }

        void close() {
            open = false;
            dragging = false;
        }

        void toggle() {
            if (open) {
                close();
                return;
            }
            open = true;
            // 今の種類が見える位置から開く
            scroll = Mth.clamp(kinds.indexOf(current) - rows / 2, 0, maxScroll());
        }

        void layout(List<VisualRecipe.Kind> kinds, VisualRecipe.Kind current, int x, int y, int w, int bottom) {
            this.kinds = kinds;
            this.current = current;
            this.x = x;
            this.y = y;
            this.w = w;
            this.rows = Mth.clamp((bottom - y - 2) / ROW, 1, Math.max(1, kinds.size()));
            this.scroll = Mth.clamp(scroll, 0, maxScroll());
        }

        private int maxScroll() {
            return Math.max(0, kinds.size() - rows);
        }

        private int height() {
            return rows * ROW + 2;
        }

        private int rowAt(double mx, double my) {
            int right = x + w - (maxScroll() > 0 ? BAR : 0);
            if (mx < x || mx >= right || my < y + 1 || my >= y + 1 + rows * ROW) {
                return -1;
            }
            return scroll + (int) (my - y - 1) / ROW;
        }

        void click(double mx, double my, int button) {
            if (button == 0 && maxScroll() > 0 && mx >= x + w - BAR && mx < x + w && my >= y && my < y + height()) {
                dragging = true;
                drag(my);
                return;
            }
            int row = rowAt(mx, my);
            if (row < 0) {
                close(); // 外を押したら閉じる
            } else if (button == 0) {
                close();
                Minecraft.getInstance().getSoundManager()
                        .play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
                if (kinds.get(row) != visual.kind) {
                    visual.setKind(kinds.get(row));
                    rebuildWidgets();
                }
            }
        }

        void drag(double my) {
            if (dragging) {
                int bar = barHeight();
                double ratio = (my - y - bar / 2.0) / Math.max(1, height() - bar);
                scroll = Mth.clamp((int) Math.round(ratio * maxScroll()), 0, maxScroll());
            }
        }

        void release() {
            dragging = false;
        }

        void scrollBy(double amount) {
            scroll = Mth.clamp(scroll - (int) Math.signum(amount) * 2, 0, maxScroll());
        }

        private int barHeight() {
            return Math.max(12, height() * rows / Math.max(1, kinds.size()));
        }

        void render(GuiGraphics g, int mx, int my) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 400); // アイテムの絵より手前に出す
            g.fill(x - 1, y - 1, x + w + 1, y + height() + 1, 0xFFA0A0A0);
            g.fill(x, y, x + w, y + height(), 0xFF101010);
            int textW = w - 8 - (maxScroll() > 0 ? BAR : 0);
            int hover = rowAt(mx, my);
            for (int i = 0; i < rows && scroll + i < kinds.size(); i++) {
                VisualRecipe.Kind k = kinds.get(scroll + i);
                int top = y + 1 + i * ROW;
                if (scroll + i == hover) {
                    g.fill(x + 1, top, x + w - 1, top + ROW, 0xFF505050);
                }
                String name = tr(k.translationKey()).getString();
                if (font.width(name) > textW) {
                    name = font.plainSubstrByWidth(name, textW - font.width("…")) + "…";
                }
                g.drawString(font, name, x + 4, top + 3, k == current ? 0xFFFF55 : 0xFFFFFF, false);
            }
            if (maxScroll() > 0) {
                int bar = barHeight();
                int barY = y + (height() - bar) * scroll / maxScroll();
                g.fill(x + w - BAR, y, x + w, y + height(), 0xFF000000);
                g.fill(x + w - BAR, barY, x + w, barY + bar, 0xFFC0C0C0);
            }
            g.pose().popPose();
        }
    }

    // ================================================================== アイテム一覧

    private class ItemPicker extends AbstractWidget {
        private List<Item> items = List.of();
        private final int cols;
        private final int rows;
        int scrollRow;

        ItemPicker(int x, int y, int w, int h) {
            super(x, y, w, h, Component.empty());
            this.cols = Math.max(1, (w - 6) / 18);
            this.rows = Math.max(1, (h - 2) / 18);
        }

        void refresh() {
            String q = searchText.toLowerCase(Locale.ROOT).trim();
            seenVersion = RecipeIndex.version();
            boolean waiting = itemFilter != ItemFilter.ALL && !RecipeIndex.isReady();
            List<Item> out = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) {
                if (item == Items.AIR || waiting) {
                    continue;
                }
                boolean has = RecipeIndex.count(item) > 0;
                if ((itemFilter == ItemFilter.NO_RECIPE && has) || (itemFilter == ItemFilter.WITH_RECIPE && !has)) {
                    continue;
                }
                if (!q.isEmpty()) {
                    String id = BuiltInRegistries.ITEM.getKey(item).toString();
                    String name = item.getDescription().getString().toLowerCase(Locale.ROOT);
                    if (!id.contains(q) && !name.contains(q)) {
                        continue;
                    }
                }
                out.add(item);
            }
            items = out;
            scrollRow = Mth.clamp(scrollRow, 0, maxScroll());
        }

        int maxScroll() {
            return Math.max(0, (items.size() + cols - 1) / cols - rows);
        }

        int recipeCount(Item item) {
            return RecipeIndex.count(item);
        }

        @Nullable
        Item itemAt(double mx, double my) {
            if (!isMouseOver(mx, my)) {
                return null;
            }
            int c = (int) ((mx - getX() - 1) / 18);
            int r = (int) ((my - getY() - 1) / 18);
            if (c < 0 || c >= cols || r < 0 || r >= rows) {
                return null;
            }
            int idx = (scrollRow + r) * cols + c;
            return idx >= 0 && idx < items.size() ? items.get(idx) : null;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float partialTick) {
            g.fill(getX(), getY(), getX() + width, getY() + height, 0x80000000);
            int start = scrollRow * cols;
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    int idx = start + r * cols + c;
                    if (idx >= items.size()) {
                        break;
                    }
                    int x = getX() + 1 + c * 18;
                    int y = getY() + 1 + r * 18;
                    if (mx >= x && mx < x + 18 && my >= y && my < y + 18) {
                        g.fill(x, y, x + 18, y + 18, 0x40FFFFFF);
                    }
                    g.renderItem(new ItemStack(items.get(idx)), x + 1, y + 1);
                }
            }
            int max = maxScroll();
            if (max > 0) {
                int barH = Math.max(10, height * rows / (rows + max));
                int barY = getY() + (height - barH) * scrollRow / max;
                g.fill(getX() + width - 4, barY, getX() + width - 1, barY + barH, 0xFFAAAAAA);
            }
        }

        // ---- ドラッグでのスクロール
        // 一覧部分: 押したまま上下に動かすとスクロール（少し動かすまではクリック扱い。選択は離したときに確定）
        // 右端のバー: つかんで動かすとスクロール
        private boolean pressed;
        private boolean dragged;
        private boolean onScrollbar;
        private double pressY;
        private int pressScrollRow;
        @Nullable
        private Item pressedItem;

        private boolean isOnScrollbar(double mx) {
            return maxScroll() > 0 && mx >= getX() + width - 6;
        }

        private void scrollToMouse(double my) {
            double ratio = (my - getY()) / Math.max(1, height);
            scrollRow = Mth.clamp((int) Math.round(ratio * maxScroll()), 0, maxScroll());
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            if (!isMouseOver(mx, my)) {
                return false;
            }
            if (button == 1) {
                held = null;
                return true;
            }
            if (button != 0) {
                return false;
            }
            pressed = true;
            dragged = false;
            onScrollbar = isOnScrollbar(mx);
            pressY = my;
            pressScrollRow = scrollRow;
            pressedItem = onScrollbar ? null : itemAt(mx, my);
            if (onScrollbar) {
                scrollToMouse(my);
            }
            return true;
        }

        @Override
        public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
            if (!pressed || button != 0) {
                return false;
            }
            if (onScrollbar) {
                scrollToMouse(my);
                return true;
            }
            if (!dragged && Math.abs(my - pressY) > 4) {
                dragged = true;
            }
            if (dragged) {
                int rowsMoved = (int) Math.round((my - pressY) / 18.0);
                scrollRow = Mth.clamp(pressScrollRow - rowsMoved, 0, maxScroll());
            }
            return true;
        }

        /** 画面から呼ばれる（一覧の外で離しても状態を戻すため）。 */
        boolean handleRelease(int button) {
            if (!pressed || button != 0) {
                return false;
            }
            boolean click = !dragged && !onScrollbar;
            Item item = pressedItem;
            pressed = false;
            dragged = false;
            onScrollbar = false;
            pressedItem = null;
            if (click && item != null) {
                onPickerClick(item);
            }
            return true;
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
            scrollRow = Mth.clamp(scrollRow - (int) Math.signum(scrollY), 0, maxScroll());
            return true;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
        }
    }

    // ================================================================== レシピ一覧

    private class RecipeList extends ObjectSelectionList<RecipeList.Entry> {
        RecipeList(Minecraft minecraft, int width, int height, int top, int bottom, int left) {
            super(minecraft, width, bottom - top, top, 20);
            this.setX(left);
        }

        @Override
        public int getRowWidth() {
            return this.width - 14;
        }

        void refresh(String query, boolean resetScroll) {
            double keep = this.getScrollAmount();
            this.clearEntries();
            seenVersion = RecipeIndex.version();
            // アイテムから絞り込み中は、そのアイテムが完成品のレシピだけ
            List<RecipeIndex.Row> found = outputFilter != null
                    ? RecipeIndex.recipesFor(outputFilter, MAX_ROWS) : RecipeIndex.search(query, MAX_ROWS);
            ResourceLocation current = ResourceLocation.tryParse(idText.trim());
            for (RecipeIndex.Row row : found) {
                Entry entry = new Entry(row);
                this.addEntry(entry);
                if (row.id().equals(current)) {
                    this.setSelected(entry);
                }
            }
            this.setScrollAmount(resetScroll ? 0 : keep);
        }

        private class Entry extends ObjectSelectionList.Entry<Entry> {
            final ResourceLocation id;
            /** 完成品の名前（完成品がないレシピはID）。 */
            final String name;
            /** 完成品。画面に出るときに初めて調べる。 */
            @Nullable
            private ItemStack icon;

            Entry(RecipeIndex.Row row) {
                this.id = row.id();
                this.name = row.label();
                this.icon = row.item() == null ? ItemStack.EMPTY : null;
            }

            private ItemStack icon() {
                if (icon == null) {
                    var level = Minecraft.getInstance().level;
                    icon = level == null ? ItemStack.EMPTY
                            : level.getRecipeManager().byKey(id).map(r -> RecipeIndex.resultOf(r)).orElse(ItemStack.EMPTY);
                }
                return icon;
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                               int mouseX, int mouseY, boolean hovered, float partialTick) {
                if (!icon().isEmpty()) {
                    graphics.renderItem(icon(), left, top + 1);
                }
                // 上の行: 完成品の名前 / 下の行: レシピID（灰色）
                var font = RecipeEditorScreen.this.font;
                graphics.drawString(font, font.plainSubstrByWidth(name, width - 24), left + 20, top + 1, 0xFFFFFF, false);
                graphics.drawString(font, font.plainSubstrByWidth(id.toString(), width - 24), left + 20, top + 10, 0x909090, false);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                if (button == 0) {
                    RecipeList.this.setSelected(this);
                    selectRecipe(id);
                    return true;
                }
                return false;
            }

            @Override
            public Component getNarration() {
                return Component.literal(id.toString());
            }
        }
    }
}
