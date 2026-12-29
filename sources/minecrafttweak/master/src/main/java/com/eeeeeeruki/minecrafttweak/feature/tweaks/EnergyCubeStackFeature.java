//#if MEKANISM and NEO21
package com.eeeeeeruki.minecrafttweak.feature.tweaks;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.capabilities.Capabilities;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Mekanism のエネルギーキューブを重ねられるようにする（クリエイティブは除く）。
 *
 * 仕様:
 * - 同じティアで、同じFEのキューブは重なる。
 * - 拾ったとき: 持っている同じティアのキューブとのFEの差が「拾ったときに合わせる範囲」（7b、%）以内なら、
 *   低いほうに合わせてFEを捨てて重ねる。0 にすると、拾ったときはFEを捨てない。
 * - 手で重ねたとき（インベントリでキューブをキューブの上に置いたとき）: 低いほうに合わせてFEを捨てて重ねる
 *   （例: 2% と 0% → 2% のFEを捨てて 0% にする。60% と 70% → 70% を 60% に）。
 *   「50%以上」「50%未満」「100%」の3つの組に分けて、組をまたいではFEを捨てない。
 * - どちらの場合も、100% のキューブはFEを捨てない（100%どうしはそのまま重なる）。
 * - 重ねられる数はゲームを起動したときに決まる（設定を変えたら再起動が必要）。
 */
public class EnergyCubeStackFeature extends Feature {
    public static EnergyCubeStackFeature INSTANCE;
    public ModConfigSpec.IntValue maxStack;
    public ModConfigSpec.IntValue pickupRange;

    private static final ResourceLocation ENERGY_COMPONENT = ResourceLocation.fromNamespaceAndPath("mekanism", "energy");

    public EnergyCubeStackFeature() {
        super("energy_cube_stack", FeatureCategory.TWEAKS,
                "Mekanism energy cubes of the same tier and the same energy stack. Picking up cubes that do not stack throws away energy so that they do (restart needed for the stack size).");
        INSTANCE = this;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        maxStack = intOption(builder, "max_stack", "How many energy cubes can be stacked (restart needed).", 64, 2, 64);
        pickupRange = intOption(builder, "pickup_range", "When picking up a cube, match cubes whose energy differs by at most this many percent (0 = never on pickup).", 10, 0, 100);
    }

    @Override
    public void register(IEventBus modBus) {
        modBus.addListener(this::onModifyComponents);
        NeoForge.EVENT_BUS.addListener(this::onPickup);
        NeoForge.EVENT_BUS.addListener(this::onStackedOn);
    }

    // ===== どれがエネルギーキューブか =====

    public static boolean isCube(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return id.getNamespace().equals("mekanism") && id.getPath().endsWith("energy_cube")
                && !id.getPath().startsWith("creative");
    }

    // ===== 重ねられる数（起動時） =====

    /** 設定がまだ読み込まれていないこともあるので、そのときはファイルを直接読む。 */
    private int startupStackSize() {
        if (com.eeeeeeruki.minecrafttweak.core.TweakConfig.SPEC.isLoaded()) {
            return isEnabled() ? maxStack.get() : 1;
        }
        Path file = FMLPaths.CONFIGDIR.get().resolve(MinecraftTweak.MODID + ".toml");
        if (!Files.isRegularFile(file)) {
            return 1;
        }
        try (CommentedFileConfig config = CommentedFileConfig.of(file)) {
            config.load();
            Object enabled = config.get(List.of(category().id(), id(), "enabled"));
            if (!Boolean.TRUE.equals(enabled)) {
                return 1;
            }
            Object size = config.get(List.of(category().id(), id(), "max_stack"));
            return size instanceof Number n ? Math.max(2, Math.min(64, n.intValue())) : 64;
        } catch (Exception e) {
            return 1;
        }
    }

    private void onModifyComponents(ModifyDefaultComponentsEvent event) {
        int size = startupStackSize();
        if (size <= 1 || BuiltInRegistries.ITEM.stream().noneMatch(EnergyCubeStackFeature::isCube) || !EnergyCubeGuard.readyOrWarn()) {
            return;
        }
        for (Item item : BuiltInRegistries.ITEM) {
            if (isCube(item)) {
                event.modify(item, builder -> builder.set(DataComponents.MAX_STACK_SIZE, size));
                MinecraftTweak.LOGGER.info("minEcraft twEEk: {} stacks to {}", BuiltInRegistries.ITEM.getKey(item), size);
            }
        }
    }

    // ===== FEの読み書き =====

    private enum Group { LOW, HIGH, FULL, UNKNOWN }

    private static double ratio(ItemStack stack) {
        IEnergyStorage energy = stack.getCapability(Capabilities.EnergyStorage.ITEM);
        if (energy == null || energy.getMaxEnergyStored() <= 0) {
            return -1;
        }
        return (double) energy.getEnergyStored() / energy.getMaxEnergyStored();
    }

    private static Group group(ItemStack stack) {
        IEnergyStorage energy = stack.getCapability(Capabilities.EnergyStorage.ITEM);
        if (energy == null || energy.getMaxEnergyStored() <= 0) {
            return Group.UNKNOWN;
        }
        if (energy.getEnergyStored() >= energy.getMaxEnergyStored()) {
            return Group.FULL;
        }
        return (double) energy.getEnergyStored() / energy.getMaxEnergyStored() >= 0.5 ? Group.HIGH : Group.LOW;
    }

    @SuppressWarnings("unchecked")
    private static DataComponentType<Object> energyType() {
        return (DataComponentType<Object>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(ENERGY_COMPONENT);
    }

    private static boolean sameEnergy(ItemStack a, ItemStack b) {
        DataComponentType<Object> type = energyType();
        return type != null && Objects.equals(a.get(type), b.get(type));
    }

    /** from のFEを to にそのまま写す（to のFEは捨てる）。 */
    private static void copyEnergy(ItemStack from, ItemStack to) {
        DataComponentType<Object> type = energyType();
        if (type == null) {
            return;
        }
        Object value = from.get(type);
        if (value != null) {
            to.set(type, value);
        } else {
            to.remove(type);
        }
    }

    // ===== 拾ったとき =====

    private void onPickup(ItemEntityPickupEvent.Pre event) {
        if (!isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        ItemEntity entity = event.getItemEntity();
        ItemStack incoming = entity.getItem();
        if (player.level().isClientSide() || incoming.isEmpty() || !isCube(incoming.getItem()) || energyType() == null) {
            return;
        }
        if (incoming.getMaxStackSize() <= 1) {
            return; // 重ねられる数が変わっていない（再起動していない）
        }
        Group group = group(incoming);
        int range = pickupRange.get();
        if (group == Group.FULL || group == Group.UNKNOWN || range <= 0) {
            return;
        }
        double mine = ratio(incoming);
        Inventory inv = player.getInventory();
        List<ItemStack> same = new ArrayList<>();
        List<ItemStack> all = new ArrayList<>(inv.items);
        all.addAll(inv.offhand);
        for (ItemStack s : all) {
            if (s.isEmpty() || s.getItem() != incoming.getItem()) {
                continue;
            }
            Group g = group(s);
            double r = ratio(s);
            if (g != Group.FULL && g != Group.UNKNOWN && Math.abs(r - mine) * 100.0 <= range + 1e-9) {
                same.add(s);
            }
        }
        if (same.isEmpty()) {
            return;
        }
        // 範囲の中でいちばん低いキューブに合わせる
        ItemStack lowest = incoming;
        double low = ratio(incoming);
        for (ItemStack s : same) {
            double r = ratio(s);
            if (r >= 0 && r < low) {
                lowest = s;
                low = r;
            }
        }
        boolean changed = false;
        if (lowest != incoming && !sameEnergy(lowest, incoming)) {
            ItemStack copy = incoming.copy();
            copyEnergy(lowest, copy);
            entity.setItem(copy);
            incoming = copy;
            changed = true;
        }
        for (ItemStack s : same) {
            if (s != lowest && !sameEnergy(lowest, s)) {
                copyEnergy(lowest, s);
                changed = true;
            }
        }
        if (changed) {
            compact(inv, incoming.getItem());
            inv.setChanged();
        }
    }

    // ===== 手で重ねたとき =====

    /**
     * インベントリでキューブを持って、同じティアのキューブの上に置いたとき。
     * 50%未満・50%以上の同じ組なら、低いほうに合わせてFEを捨てる（100% のキューブは捨てない）。
     * FEをそろえたあとは、バニラの「重ねる」がそのまま動いて重なる。
     */
    private void onStackedOn(ItemStackedOnOtherEvent event) {
        if (!isEnabled() || event.getClickAction() != ClickAction.PRIMARY) {
            return;
        }
        ItemStack carried = event.getCarriedItem();
        ItemStack target = event.getStackedOnItem();
        if (carried.isEmpty() || target.isEmpty() || carried.getItem() != target.getItem() || !isCube(carried.getItem())) {
            return;
        }
        if (carried.getMaxStackSize() <= 1 || sameEnergy(carried, target)) {
            return;
        }
        Group a = group(carried);
        Group b = group(target);
        if (a != b || a == Group.FULL || a == Group.UNKNOWN) {
            return;
        }
        if (ratio(carried) <= ratio(target)) {
            copyEnergy(carried, target);
        } else {
            copyEnergy(target, carried);
        }
    }

    /** 同じになったキューブを、インベントリの中で1つの山にまとめる。 */
    private static void compact(Inventory inv, Item item) {
        List<ItemStack> slots = new ArrayList<>(inv.items);
        slots.addAll(inv.offhand);
        for (int i = 0; i < slots.size(); i++) {
            ItemStack a = slots.get(i);
            if (a.isEmpty() || a.getItem() != item) {
                continue;
            }
            for (int j = i + 1; j < slots.size() && a.getCount() < a.getMaxStackSize(); j++) {
                ItemStack b = slots.get(j);
                if (!b.isEmpty() && ItemStack.isSameItemSameComponents(a, b)) {
                    int move = Math.min(b.getCount(), a.getMaxStackSize() - a.getCount());
                    a.grow(move);
                    b.shrink(move);
                }
            }
        }
    }
}
//#elif not MEKANISM
package com.eeeeeeruki.minecrafttweak.feature.tweaks;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * Mekanism のエネルギーキューブを重ねる機能。
 * Mekanism は Fabric にないので、この版では動かない（機能の番号と設定コードを Forge / NeoForge 版とそろえるために残している）。
 */
public class EnergyCubeStackFeature extends Feature {
    public static EnergyCubeStackFeature INSTANCE;
    public ModConfigSpec.IntValue maxStack;
    public ModConfigSpec.IntValue pickupRange;

    public EnergyCubeStackFeature() {
        super("energy_cube_stack", FeatureCategory.TWEAKS,
                "Mekanism energy cubes of the same tier and the same energy stack. (Mekanism is not available for Fabric, so this does nothing here.)");
        INSTANCE = this;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public boolean available() {
        return false;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        maxStack = intOption(builder, "max_stack", "How many energy cubes can be stacked (restart needed).", 64, 2, 64);
        pickupRange = intOption(builder, "pickup_range", "When picking up a cube, match cubes whose energy differs by at most this many percent (0 = never on pickup).", 10, 0, 100);
    }
}
//#else
package com.eeeeeeruki.minecrafttweak.feature.tweaks;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

import net.minecraftforge.event.ItemStackedOnOtherEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Mekanism のエネルギーキューブを重ねられるようにする（クリエイティブは除く）。
 *
 * 仕様:
 * - 同じティアで、同じFEのキューブは重なる。
 * - 拾ったとき: 持っている同じティアのキューブとのFEの差が「拾ったときに合わせる範囲」（7b、%）以内なら、
 *   低いほうに合わせてFEを捨てて重ねる。0 にすると、拾ったときはFEを捨てない。
 * - 手で重ねたとき（インベントリでキューブをキューブの上に置いたとき）: 低いほうに合わせてFEを捨てて重ねる
 *   （例: 2% と 0% → 2% のFEを捨てて 0% にする。60% と 70% → 70% を 60% に）。
 *   「50%以上」「50%未満」「100%」の3つの組に分けて、組をまたいではFEを捨てない。
 * - どちらの場合も、100% のキューブはFEを捨てない（100%どうしはそのまま重なる）。
 * - 重ねられる数はゲームを起動したときに決まる（設定を変えたら再起動が必要）。
 *
 * 1.20.1 の Mekanism は、FEを NBT の mekData.EnergyContainers に入れている。
 */
public class EnergyCubeStackFeature extends Feature {
    public static EnergyCubeStackFeature INSTANCE;
    public ModConfigSpec.IntValue maxStack;
    public ModConfigSpec.IntValue pickupRange;

    private static final String MEK_DATA = "mekData";
    private static final String ENERGY = "EnergyContainers";

    public EnergyCubeStackFeature() {
        super("energy_cube_stack", FeatureCategory.TWEAKS,
                "Mekanism energy cubes of the same tier and the same energy stack. Picking up cubes that do not stack throws away energy so that they do (restart needed for the stack size).");
        INSTANCE = this;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        maxStack = intOption(builder, "max_stack", "How many energy cubes can be stacked (restart needed).", 64, 2, 64);
        pickupRange = intOption(builder, "pickup_range", "When picking up a cube, match cubes whose energy differs by at most this many percent (0 = never on pickup).", 10, 0, 100);
    }

    @Override
    public void register(IEventBus modBus) {
        modBus.addListener(this::onSetup);
        MinecraftForge.EVENT_BUS.addListener(this::onPickup);
        MinecraftForge.EVENT_BUS.addListener(this::onStackedOn);
    }

    public static boolean isCube(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return id.getNamespace().equals("mekanism") && id.getPath().endsWith("energy_cube")
                && !id.getPath().startsWith("creative");
    }

    // ===== 重ねられる数（起動時） =====

    /** Item の「重ねられる数」のフィールド。名前に頼らず、バニラのアイテムの値で見分ける。 */
    private static Field stackSizeField() {
        for (Field f : Item.class.getDeclaredFields()) {
            if (f.getType() != int.class || Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            try {
                f.setAccessible(true);
                if (f.getInt(Items.DIRT) == 64 && f.getInt(Items.ENDER_PEARL) == 16 && f.getInt(Items.DIAMOND_SWORD) == 1) {
                    return f;
                }
            } catch (Throwable ignored) {
                // 次のフィールドへ
            }
        }
        return null;
    }

    private void onSetup(FMLCommonSetupEvent event) {
        if (!isEnabled()) {
            return;
        }
        int size = maxStack.get();
        event.enqueueWork(() -> {
            if (BuiltInRegistries.ITEM.stream().noneMatch(EnergyCubeStackFeature::isCube) || !EnergyCubeGuard.readyOrWarn()) {
                return;
            }
            Field field = stackSizeField();
            if (field == null) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not change the stack size of energy cubes");
                return;
            }
            for (Item item : BuiltInRegistries.ITEM) {
                if (isCube(item)) {
                    try {
                        field.setInt(item, size);
                        MinecraftTweak.LOGGER.info("minEcraft twEEk: {} stacks to {}", BuiltInRegistries.ITEM.getKey(item), size);
                    } catch (Throwable t) {
                        MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not change the stack size of {}", item, t);
                    }
                }
            }
        });
    }

    // ===== FEの読み書き =====

    private enum Group { LOW, HIGH, FULL, UNKNOWN }

    private static IEnergyStorage energy(ItemStack stack) {
        return stack.getCapability(ForgeCapabilities.ENERGY).orElse(null);
    }

    private static double ratio(ItemStack stack) {
        IEnergyStorage e = energy(stack);
        if (e == null || e.getMaxEnergyStored() <= 0) {
            return -1;
        }
        return (double) e.getEnergyStored() / e.getMaxEnergyStored();
    }

    private static Group group(ItemStack stack) {
        IEnergyStorage e = energy(stack);
        if (e == null || e.getMaxEnergyStored() <= 0) {
            return Group.UNKNOWN;
        }
        if (e.getEnergyStored() >= e.getMaxEnergyStored()) {
            return Group.FULL;
        }
        return (double) e.getEnergyStored() / e.getMaxEnergyStored() >= 0.5 ? Group.HIGH : Group.LOW;
    }

    private static Tag energyTag(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(MEK_DATA, Tag.TAG_COMPOUND)) {
            return null;
        }
        return tag.getCompound(MEK_DATA).get(ENERGY);
    }

    private static boolean sameEnergy(ItemStack a, ItemStack b) {
        return Objects.equals(energyTag(a), energyTag(b));
    }

    /** from のFEを to にそのまま写す（to のFEは捨てる）。 */
    private static void copyEnergy(ItemStack from, ItemStack to) {
        Tag value = energyTag(from);
        CompoundTag tag = to.getOrCreateTag();
        CompoundTag mek = tag.getCompound(MEK_DATA);
        if (value != null) {
            mek.put(ENERGY, value.copy());
        } else {
            mek.remove(ENERGY);
        }
        if (mek.isEmpty()) {
            tag.remove(MEK_DATA);
        } else {
            tag.put(MEK_DATA, mek);
        }
        if (tag.isEmpty()) {
            to.setTag(null);
        }
    }

    // ===== 拾ったとき =====

    private void onPickup(EntityItemPickupEvent event) {
        if (!isEnabled()) {
            return;
        }
        Player player = event.getEntity();
        ItemEntity entity = event.getItem();
        ItemStack incoming = entity.getItem();
        if (player.level().isClientSide() || incoming.isEmpty() || !isCube(incoming.getItem())) {
            return;
        }
        if (incoming.getMaxStackSize() <= 1) {
            return; // 重ねられる数が変わっていない（再起動していない）
        }
        Group group = group(incoming);
        int range = pickupRange.get();
        if (group == Group.FULL || group == Group.UNKNOWN || range <= 0) {
            return;
        }
        double mine = ratio(incoming);
        Inventory inv = player.getInventory();
        List<ItemStack> same = new ArrayList<>();
        List<ItemStack> all = new ArrayList<>(inv.items);
        all.addAll(inv.offhand);
        for (ItemStack s : all) {
            if (s.isEmpty() || s.getItem() != incoming.getItem()) {
                continue;
            }
            Group g = group(s);
            double r = ratio(s);
            if (g != Group.FULL && g != Group.UNKNOWN && Math.abs(r - mine) * 100.0 <= range + 1e-9) {
                same.add(s);
            }
        }
        if (same.isEmpty()) {
            return;
        }
        // 範囲の中でいちばん低いキューブに合わせる
        ItemStack lowest = incoming;
        double low = ratio(incoming);
        for (ItemStack s : same) {
            double r = ratio(s);
            if (r >= 0 && r < low) {
                lowest = s;
                low = r;
            }
        }
        boolean changed = false;
        if (lowest != incoming && !sameEnergy(lowest, incoming)) {
            ItemStack copy = incoming.copy();
            copyEnergy(lowest, copy);
            entity.setItem(copy);
            incoming = copy;
            changed = true;
        }
        for (ItemStack s : same) {
            if (s != lowest && !sameEnergy(lowest, s)) {
                copyEnergy(lowest, s);
                changed = true;
            }
        }
        if (changed) {
            compact(inv, incoming.getItem());
            inv.setChanged();
        }
    }

    // ===== 手で重ねたとき =====

    /**
     * インベントリでキューブを持って、同じティアのキューブの上に置いたとき。
     * 50%未満・50%以上の同じ組なら、低いほうに合わせてFEを捨てる（100% のキューブは捨てない）。
     * FEをそろえたあとは、バニラの「重ねる」がそのまま動いて重なる。
     */
    private void onStackedOn(ItemStackedOnOtherEvent event) {
        if (!isEnabled() || event.getClickAction() != ClickAction.PRIMARY) {
            return;
        }
        ItemStack carried = event.getCarriedItem();
        ItemStack target = event.getStackedOnItem();
        if (carried.isEmpty() || target.isEmpty() || carried.getItem() != target.getItem() || !isCube(carried.getItem())) {
            return;
        }
        if (carried.getMaxStackSize() <= 1 || sameEnergy(carried, target)) {
            return;
        }
        Group a = group(carried);
        Group b = group(target);
        if (a != b || a == Group.FULL || a == Group.UNKNOWN) {
            return;
        }
        if (ratio(carried) <= ratio(target)) {
            copyEnergy(carried, target);
        } else {
            copyEnergy(target, carried);
        }
    }

    /** 同じになったキューブを、インベントリの中で1つの山にまとめる。 */
    private static void compact(Inventory inv, Item item) {
        List<ItemStack> slots = new ArrayList<>(inv.items);
        slots.addAll(inv.offhand);
        for (int i = 0; i < slots.size(); i++) {
            ItemStack a = slots.get(i);
            if (a.isEmpty() || a.getItem() != item) {
                continue;
            }
            for (int j = i + 1; j < slots.size() && a.getCount() < a.getMaxStackSize(); j++) {
                ItemStack b = slots.get(j);
                if (!b.isEmpty() && ItemStack.isSameItemSameTags(a, b)) {
                    int move = Math.min(b.getCount(), a.getMaxStackSize() - a.getCount());
                    a.grow(move);
                    b.shrink(move);
                }
            }
        }
    }
}
//#endif
