package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.legacy.Component;
import com.eeeeeeruki.minecrafttweak.legacy.LButton;
import com.eeeeeeruki.minecrafttweak.legacy.LScreen;
import com.eeeeeeruki.minecrafttweak.legacy.LTextBox;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.init.Items;
import net.minecraft.init.Blocks;
import net.minecraft.util.text.TextFormatting;
import org.lwjgl.input.Keyboard;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.OtherSection;
import com.eeeeeeruki.minecrafttweak.compat.Tooltip;

import java.util.ArrayList;
import java.util.List;

/**
 * minEcraft twEEk の設定のホーム画面（MOD一覧の「設定」・タイトル画面のボタン・Q メニューから開く）。
 * Quark の Q メニューと同じ並べ方: 1行に3つずつ、アイコン付きの分類ボタンを真ん中に並べ、
 * いちばん下に大きな「完了」ボタンを置く。最初のボタンは「設定コード」。
 */
public class TweakConfigScreen extends LScreen {
    // Quark（Zeta）の Q メニューと同じ数字
    private static final int BUTTON_WIDTH = 120, BUTTON_HEIGHT = 20, GAP = 10, ROW_HEIGHT = 23, FIRST_ROW_Y = 70;

    private final GuiScreen parent;

    public TweakConfigScreen(GuiScreen parent) {
        super(Component.translatable("minecrafttweak.config.title"));
        this.parent = parent;
    }

    public static ItemStack icon(FeatureCategory category) {
        // 1.12.2 にはオウムガイの殻がないので、プリズマリンの欠片にする
        return switch (category) {
            case TWEAKS -> new ItemStack(Items.PRISMARINE_SHARD);
            case BUILDING -> new ItemStack(Blocks.BRICK_BLOCK);
            case TOOLS -> new ItemStack(Items.IRON_PICKAXE);
            case MANAGEMENT -> new ItemStack(Blocks.CHEST);
            case WORLD -> new ItemStack(Blocks.GRASS);
            case CLIENT -> new ItemStack(Items.ENDER_EYE);
            case FIXES -> new ItemStack(Blocks.ANVIL);
        };
    }

    public static ItemStack icon(OtherSection section) {
        return switch (section) {
            case FIXES -> new ItemStack(Blocks.ANVIL);
            case FEATURES -> new ItemStack(Items.REDSTONE);
            case SERVER -> new ItemStack(Items.IRON_DOOR);
        };
    }

    @Override
    protected void init() {
        // 「ほかのmodの修正」は、右下の「その他の設定」の中に出す
        FeatureCategory[] categories = java.util.Arrays.stream(FeatureCategory.values())
                .filter(c -> c != FeatureCategory.FIXES).toArray(FeatureCategory[]::new);
        int count = 1 + categories.length;
        List<Integer> xs = new ArrayList<>();
        for (int i = 0; i < count; i += 3) {
            xs.addAll(centeredRow(width / 2, Math.min(3, count - i)));
        }

        // 1つ目: 設定コード（Quark の「一般設定」の場所）
        int x0 = xs.get(0);
        LButton codeButton = addButton(new LButton(x0, FIRST_ROW_Y, BUTTON_WIDTH, BUTTON_HEIGHT,
                Component.translatable("minecrafttweak.config.code_screen"),
                b -> open(new CodeScreen(this))).icon(new ItemStack(Items.WRITABLE_BOOK)));
        com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(codeButton, Tooltip.create(Component.translatable("minecrafttweak.config.code_screen.tooltip")));

        // 分類
        for (int i = 0; i < categories.length; i++) {
            FeatureCategory c = categories[i];
            int slot = i + 1;
            int x = xs.get(slot);
            int y = FIRST_ROW_Y + (slot / 3) * ROW_HEIGHT;
            List<Feature> features = Features.visibleInCategory(c);
            long on = features.stream().filter(Feature::isEnabled).count();
            Component label = Component.translatable(c.translationKey());
            if (!features.isEmpty()) {
                label = label.copy().append(Component.literal(" (" + on + "/" + features.size() + ")")
                        .withStyle(on > 0 ? TextFormatting.GREEN : TextFormatting.GRAY));
            }
            LButton button = addButton(new LButton(x, y, BUTTON_WIDTH, BUTTON_HEIGHT, label,
                    b -> open(new CategoryScreen(this, c))).icon(icon(c)));
            button.enabled = !features.isEmpty();
            if (features.isEmpty()) {
                com.eeeeeeruki.minecrafttweak.compat.Buttons.setTooltip(button, Tooltip.create(Component.translatable("minecrafttweak.config.empty")));
            }
        }

        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 - 100, height - 30, 200, 20).build());

        // 右下: その他の設定（画面が狭くて「完了」と重なるときは、1段上に置く）
        addButton(com.eeeeeeruki.minecrafttweak.compat.Buttons.builder(Component.translatable("minecrafttweak.other"),
                        b -> open(new OtherSettingsScreen(this)))
                .bounds(width - 94, width / 2 - 104 >= 94 ? height - 30 : height - 54, 90, 20)
                .tooltip(Tooltip.create(Component.translatable("minecrafttweak.other.tooltip")))
                .build());
    }

    /** n 個のボタンを、中心 center のまわりに等しい間隔で並べたときの左端（Zeta と同じ計算）。 */
    private static List<Integer> centeredRow(int center, int n) {
        int total = n * BUTTON_WIDTH + (n - 1) * GAP;
        int left = center - total / 2;
        List<Integer> xs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            xs.add(left + i * (BUTTON_WIDTH + GAP));
        }
        return xs;
    }

    private void open(GuiScreen screen) {
        if (mc != null) {
            mc.displayGuiScreen(screen);
        }
    }

    @Override
    protected void render(int mouseX, int mouseY, float partialTick) {
        drawCentered(title, width / 2, 15, 0xFFFFFF);
        drawCentered(Component.translatable("minecrafttweak.config.home_help"), width / 2, 40, 0xAAAAAA);
    }

    @Override
    protected GuiScreen parentScreen() {
        return parent;
    }

    @Override
    public void onClose() {
        if (mc != null) {
            mc.displayGuiScreen(parent);
        }
    }
}
