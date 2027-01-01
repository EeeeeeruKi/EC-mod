package com.eeeeeeruki.minecrafttweak.mixin.section;

import com.eeeeeeruki.minecrafttweak.feature.client.SectionCodesFeature;
import net.minecraft.util.StringUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 「§」を、文字の入力で使える文字にする（入力欄・貼り付け・金床の名前など、どれもここを通る）。 */
@Mixin(StringUtil.class)
public abstract class SectionCharMixin {
    @Inject(method = "isAllowedChatCharacter(C)Z", at = @At("HEAD"), cancellable = true)
    private static void minecrafttweak$section(char c, CallbackInfoReturnable<Boolean> cir) {
        if (c == '\u00a7' && SectionCodesFeature.on()) {
            cir.setReturnValue(true);
        }
    }

    /** 1.21.9 からは、文字を int で渡す。 */
    @Inject(method = "isAllowedChatCharacter(I)Z", at = @At("HEAD"), cancellable = true)
    private static void minecrafttweak$sectionCode(int c, CallbackInfoReturnable<Boolean> cir) {
        if (c == '\u00a7' && SectionCodesFeature.on()) {
            cir.setReturnValue(true);
        }
    }
}
