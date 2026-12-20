//#file-if FTBB
package com.eeeeeeruki.minecrafttweak.client.backup;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.backup.BackupManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;

/**
 * 一人用でワールドをバックアップから戻すとき: ワールドを出て（サーバーが止まって戻し終わるのを待ち）、開きなおす。
 */
public final class BackupClient {
    private BackupClient() {
    }

    public static void leaveAndReopen(String worldFolder) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.level != null) {
                mc.level.disconnect(); // ふつうの「保存して終了」と同じ流れで、内蔵サーバーを止める
            }
        });
        Thread wait = new Thread(() -> {
            long until = System.currentTimeMillis() + 10 * 60_000L;
            while (System.currentTimeMillis() < until) {
                String done = BackupManager.restoredWorld;
                if (done != null && mc.level == null && mc.getSingleplayerServer() == null) {
                    if (done.isEmpty()) {
                        return; // 失敗したときはログに書いてあるので、開きなおさない
                    }
                    mc.execute(() -> open(mc, done));
                    return;
                }
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "minEcraft twEEk backup restore");
        wait.setDaemon(true);
        wait.start();
    }

    private static void open(Minecraft mc, String worldFolder) {
        try {
//#if MC>=12005
            mc.createWorldOpenFlows().openWorld(worldFolder, () -> mc.setScreen(new TitleScreen()));
//#elif MC>=12003
            mc.createWorldOpenFlows().checkForBackupAndLoad(worldFolder, () -> mc.setScreen(new TitleScreen()));
//#elif MC>=11900
            mc.createWorldOpenFlows().loadLevel(new TitleScreen(), worldFolder);
//#else
            mc.loadLevel(worldFolder);
//#endif
        } catch (Exception e) {
            MinecraftTweak.LOGGER.error("minEcraft twEEk: could not open the restored world {}", worldFolder, e);
        }
    }
}
