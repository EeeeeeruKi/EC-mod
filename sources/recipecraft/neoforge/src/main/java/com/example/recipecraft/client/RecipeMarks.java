package com.example.recipecraft.client;

import com.example.recipecraft.RecipeCraft;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * RecipeCrafter で変えたレシピのIDの一覧（サーバーから届く）。
 * JEI / EMI の完成品のツールチップに「RecipeCrafterによるレシピ」と出すために使う（{@code mixin} パッケージから呼ばれる）。
 */
public final class RecipeMarks {
    private static final Set<ResourceLocation> EDITED = new HashSet<>();
    /** JEI に渡すときだけ付けている番号（JeiBridge）。 */
    private static final Pattern ALIAS = Pattern.compile("/recipecraft_\\d+$");
    @Nullable
    private static Boolean rich;

    private RecipeMarks() {
    }

    public static void update(boolean clear, List<ResourceLocation> on, List<ResourceLocation> off) {
        if (clear) {
            EDITED.clear();
        }
        off.forEach(EDITED::remove);
        EDITED.addAll(on);
    }

    public static void clear() {
        EDITED.clear();
    }

    public static boolean isEdited(@Nullable ResourceLocation id) {
        if (id == null || EDITED.isEmpty()) {
            return false;
        }
        if (EDITED.contains(id)) {
            return true;
        }
        String path = ALIAS.matcher(id.getPath()).replaceFirst("");
        return path.length() != id.getPath().length() && EDITED.contains(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), path));
    }

    public static Component label() {
        return Component.translatable("gui.recipecraft.recipe_by",
                Component.literal("RecipeCrafter").withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC))
                .withStyle(ChatFormatting.GRAY);
    }

    // ---------------------------------------------------------------- JEI

    /** JEI の OutputSlotTooltipCallback に出すか。IDが recipecraft: のものは JEI が自分で出すので、重ねない。 */
    public static boolean showInJei(Object callback) {
        ResourceLocation id = field(callback);
        return id != null && !id.getNamespace().equals(RecipeCraft.MODID) && isEdited(id);
    }

    /** 新しい形のツールチップ（onRichTooltip）がある JEI か。両方ある版で2回出さないため。 */
    public static boolean hasRichTooltip(Object callback) {
        if (rich == null) {
            boolean found = false;
            for (Method m : callback.getClass().getDeclaredMethods()) {
                found |= m.getName().equals("onRichTooltip");
            }
            rich = found;
        }
        return rich;
    }

    /** レシピのIDの入っている欄（JEI の版によって recipeName だったり recipeId だったりする）。 */
    @Nullable
    private static ResourceLocation field(Object callback) {
        try {
            for (Field f : callback.getClass().getDeclaredFields()) {
                if (f.getType() == ResourceLocation.class && !Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    return (ResourceLocation) f.get(callback);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            RecipeCraft.LOGGER.debug("Could not read the JEI recipe id", e);
        }
        return null;
    }

    // ---------------------------------------------------------------- EMI

    /** EMI の枠（SlotWidget）に出すか。EMI には「○○によるレシピ」の表示が無いので、新規作成したレシピにも出す。 */
    public static boolean showInEmi(Object slotWidget) {
        try {
            Object recipe = Class.forName("dev.emi.emi.api.widget.SlotWidget").getMethod("getRecipe").invoke(slotWidget);
            if (recipe == null) {
                return false; // 完成品の枠ではない
            }
            Object id = Class.forName("dev.emi.emi.api.recipe.EmiRecipe").getMethod("getId").invoke(recipe);
            return id instanceof ResourceLocation rl && (rl.getNamespace().equals(RecipeCraft.MODID) || isEdited(rl));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }
}
