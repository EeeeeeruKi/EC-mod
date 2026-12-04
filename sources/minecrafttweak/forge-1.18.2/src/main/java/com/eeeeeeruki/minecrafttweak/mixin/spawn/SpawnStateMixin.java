package com.eeeeeeruki.minecrafttweak.mixin.spawn;

import com.eeeeeeruki.minecrafttweak.feature.world.CustomSpawnFeature;
import net.minecraft.world.entity.MobCategory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** カスタムスポーン。ワールド全体のモブキャップ（その種類の mob がいくつまで湧くか）に倍率をかける。 */
@Mixin(targets = "net.minecraft.world.level.NaturalSpawner$SpawnState")
public abstract class SpawnStateMixin {
    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/MobCategory;getMaxInstancesPerChunk()I"))
    private int minecrafttweak$cap(MobCategory category) {
        return CustomSpawnFeature.scaleCap(category.getMaxInstancesPerChunk(), category);
    }
}
