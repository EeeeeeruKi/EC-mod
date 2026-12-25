//#file-if XMAS
package com.eeeeeeruki.minecrafttweak.mixin.xmas;

import com.eeeeeeruki.minecrafttweak.core.ChristmasPeriod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sophisticated Storage のチェストの本体だけをプレゼント箱にする。
 * 強化の枠と錠前はあとから別に描かれるので、そのまま残る。染めた色は期間中は出さない。
 */
@Pseudo
@Mixin(targets = "net.p3pp3rf1y.sophisticatedstorage.client.render.ChestRenderer$ChestSubRenderer", remap = false)
public abstract class XmasStorageChestMixin {
    @Shadow(remap = false)
    @Final
    private ChestType chestType;

    @Shadow(remap = false)
    private void renderBottomAndLid(PoseStack poseStack, float lidAngle, int light, int overlay, VertexConsumer consumer) {
        throw new AssertionError();
    }

    private void mt$present(PoseStack poseStack, MultiBufferSource buffer, float lidAngle, int light, int overlay) {
        VertexConsumer consumer = Sheets.chooseMaterial(null, chestType, true).buffer(buffer, RenderType::entityCutout);
        renderBottomAndLid(poseStack, lidAngle, light, overlay, consumer);
    }

    @Inject(method = "renderBottomAndLid(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;FIILnet/p3pp3rf1y/sophisticatedstorage/client/StorageTextureManager$ChestMaterial;)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mt$base(PoseStack poseStack, MultiBufferSource buffer, float lidAngle, int light, int overlay,
                         @Coerce Object material, CallbackInfo ci) {
        // 梱包中の帯（PACKED）はそのまま描く
        if (((Enum<?>) material).name().equals("BASE") && ChristmasPeriod.chests()) {
            mt$present(poseStack, buffer, lidAngle, light, overlay);
            ci.cancel();
        }
    }

    @Inject(method = "renderBottomAndLidWithTint", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mt$tint(PoseStack poseStack, MultiBufferSource buffer, float lidAngle, int light, int overlay, int tint,
                         @Coerce Object material, CallbackInfo ci) {
        if (ChristmasPeriod.chests()) {
            // 2色で染めたチェストは本体（BASE）が描かれないので、主な色の代わりにプレゼント箱を描く
            if (((Enum<?>) material).name().equals("TINTABLE_MAIN")) {
                mt$present(poseStack, buffer, lidAngle, light, overlay);
            }
            ci.cancel();
        }
    }
}
