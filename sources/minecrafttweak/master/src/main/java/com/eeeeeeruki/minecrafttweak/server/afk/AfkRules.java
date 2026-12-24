//#file-if AFK
package com.eeeeeeruki.minecrafttweak.server.afk;

import com.eeeeeeruki.minecrafttweak.feature.world.AfkFeature;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/**
 * AFK状態のプレイヤーは、サーバーでは「スペクテイター」として扱う（ServerPlayer.isSpectator を true にする）。
 * そのままだと困る所（ほかの人から見える・農場が動く など）は、ここで元の扱いに戻す。
 */
public final class AfkRules {
    /** 農場（自然湧き・スポナー・デスポーン）の判定中か。スポナーの判定は描画側のスレッドでも動くので、スレッドごとに数える。 */
    private static final ThreadLocal<int[]> FARM_SCOPE = ThreadLocal.withInitial(() -> new int[1]);

    private AfkRules() {
    }

    public static boolean isAway(Object entity) {
        return entity instanceof AfkPlayer p && p.minecrafttweak$isAway();
    }

    /** ゲームモードが本当にスペクテイターか（AFK は含めない）。 */
    public static boolean realSpectator(ServerPlayer player) {
        return player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR;
    }

    public static boolean farms() {
        return AfkFeature.INSTANCE != null && AfkFeature.get(AfkFeature.INSTANCE.farms, true);
    }

    /** 湧き・作物の成長の判定で、このプレイヤーを数えないか。 */
    public static boolean spectatorForFarms(ServerPlayer player) {
        return realSpectator(player) || (isAway(player) && !farms());
    }

    public static void enterFarm() {
        FARM_SCOPE.get()[0]++;
    }

    public static void exitFarm() {
        int[] n = FARM_SCOPE.get();
        if (n[0] > 0) {
            n[0]--;
        }
    }

    public static boolean inFarm() {
        return FARM_SCOPE.get()[0] > 0 && farms();
    }

    /** 例外などで数がずれても、次の tick で戻るように。 */
    static void resetScope() {
        FARM_SCOPE.get()[0] = 0;
    }
}
