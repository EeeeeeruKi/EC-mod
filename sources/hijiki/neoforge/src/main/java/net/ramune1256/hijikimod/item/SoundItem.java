package net.ramune1256.hijikimod.item;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.ramune1256.hijikimod.HijikiConfig;

/** ひじき豆。右クリックで声が鳴って、目の前にランダムなエンティティが1体出る（config/hijiki-common.toml で変えられる）。 */
public class SoundItem extends Item {
    private static List<EntityType<?>> candidates;
    private static final Set<EntityType<?>> mobTypes = new HashSet<>();

    public SoundItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    ModSoundEvents.HIJIKI_VOICE.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
            if (level instanceof ServerLevel serverLevel) {
                summonRandomMob(serverLevel, player);
            }
            player.getCooldowns().addCooldown(this, 20);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    private static void summonRandomMob(ServerLevel level, Player player) {
        List<EntityType<?>> list = filterByConfig(getCandidates(level));
        if (list.isEmpty()) return;
        EntityType<?> type = list.get(level.getRandom().nextInt(list.size()));
        Vec3 look = player.getViewVector(1.0F);
        BlockPos pos = BlockPos.containing(player.getX() + look.x * 2.0D, player.getY(), player.getZ() + look.z * 2.0D);
        try {
            type.spawn(level, pos, MobSpawnType.MOB_SUMMONED);
        } catch (Throwable ignored) {
            // 出すのに失敗するエンティティがあっても、ゲームは止めない
        }
    }

    /** /summon で出せるエンティティを全部集める（他のmodのものも入る）。 */
    private static synchronized List<EntityType<?>> getCandidates(ServerLevel level) {
        if (candidates != null) return candidates;
        List<EntityType<?>> found = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (!type.canSummon()) continue;
            try {
                Entity test = type.create(level);
                if (test != null) found.add(type);
                if (test instanceof Mob) mobTypes.add(type);
                if (test != null) test.discard();
            } catch (Throwable ignored) {
                // 作るのに失敗するモブは候補に入れない
            }
        }
        candidates = List.copyOf(found);
        return candidates;
    }

    /** コンフィグの設定で候補をしぼる。 */
    private static List<EntityType<?>> filterByConfig(List<EntityType<?>> all) {
        boolean mobsOnly = HijikiConfig.MOBS_ONLY.get();
        Set<ResourceLocation> ids = new HashSet<>();
        for (String id : HijikiConfig.EXCLUDED_ENTITIES.get()) {
            ResourceLocation key = ResourceLocation.tryParse(id);
            if (key != null) ids.add(key);
        }
        List<TagKey<EntityType<?>>> tags = new ArrayList<>();
        for (String id : HijikiConfig.EXCLUDED_TAGS.get()) {
            ResourceLocation key = ResourceLocation.tryParse(id.startsWith("#") ? id.substring(1) : id);
            if (key != null) tags.add(TagKey.create(Registries.ENTITY_TYPE, key));
        }
        List<EntityType<?>> result = new ArrayList<>();
        for (EntityType<?> type : all) {
            if (mobsOnly && !mobTypes.contains(type)) continue;
            if (ids.contains(BuiltInRegistries.ENTITY_TYPE.getKey(type))) continue;
            if (tags.stream().anyMatch(type::is)) continue;
            result.add(type);
        }
        return result;
    }
}
