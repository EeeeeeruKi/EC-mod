//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import com.eeeeeeruki.minecrafttweak.server.afk.AfkRules;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AFK状態のあいだは、クライアントが動いたと言っても元の場所に戻す（サーバーからのテレポートは通す）。 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class AfkMoveMixin {
    @Shadow
    public ServerPlayer player;
    @Shadow
    private Vec3 awaitingPositionFromClient;

    @Shadow
    public abstract void teleport(double x, double y, double z, float yRot, float xRot);

    @Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$afkStay(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (!player.server.isSameThread() || awaitingPositionFromClient != null || !AfkRules.isAway(player) || !packet.hasPosition()) {
            return;
        }
        double dx = packet.getX(player.getX()) - player.getX();
        double dy = packet.getY(player.getY()) - player.getY();
        double dz = packet.getZ(player.getZ()) - player.getZ();
        if (dx * dx + dy * dy + dz * dz > 0.25) {
            teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
            ci.cancel();
        }
    }
}
