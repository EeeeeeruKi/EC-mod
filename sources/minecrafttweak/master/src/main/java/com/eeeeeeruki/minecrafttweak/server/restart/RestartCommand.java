//#file-if RESTART
package com.eeeeeeruki.minecrafttweak.server.restart;

import com.eeeeeeruki.minecrafttweak.feature.world.RestartNoticeFeature;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * /minecrafttweak restart … いまの予約を表示
 * /minecrafttweak restart &lt;分&gt; … その分あとに再起動（0 は 10 秒後）
 * /minecrafttweak restart cancel … 取りやめ
 */
public final class RestartCommand {
    private RestartCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("restart")
                .executes(ctx -> status(ctx.getSource()))
                .then(Commands.literal("cancel").executes(ctx -> cancel(ctx.getSource())))
                .then(Commands.argument("minutes", IntegerArgumentType.integer(0, 1440))
                        .executes(ctx -> schedule(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "minutes"))));
    }

    private static boolean check(CommandSourceStack source) {
        if (!RestartNoticeFeature.on()) {
            source.sendFailure(Component.translatableWithFallback("minecrafttweak.restart.off",
                    "「再起動の予告」の機能がオフです。"));
            return false;
        }
        if (!source.getServer().isDedicatedServer()) {
            source.sendFailure(Component.translatableWithFallback("minecrafttweak.restart.not_dedicated",
                    "再起動の予告は、専用サーバーでだけ使えます。"));
            return false;
        }
        return true;
    }

    private static int status(CommandSourceStack source) {
        if (!check(source)) {
            return 0;
        }
        int r = RestartScheduler.remaining();
        if (r < 0) {
            source.sendSuccess(() -> Component.translatableWithFallback("minecrafttweak.restart.none",
                    "再起動の予約はありません。"), false);
            return 0;
        }
        String t = RestartScheduler.jp(r);
        source.sendSuccess(() -> Component.translatableWithFallback("minecrafttweak.restart.status",
                "あと%sで再起動します。", t), false);
        return r;
    }

    private static int schedule(CommandSourceStack source, int minutes) {
        if (!check(source)) {
            return 0;
        }
        int seconds = minutes == 0 ? 10 : minutes * 60;
        RestartScheduler.start(source.getServer(), System.currentTimeMillis() + seconds * 1000L, true);
        String t = RestartScheduler.jp(seconds);
        source.sendSuccess(() -> Component.translatableWithFallback("minecrafttweak.restart.scheduled",
                "%s後に再起動します。", t), true);
        return seconds;
    }

    private static int cancel(CommandSourceStack source) {
        if (!check(source)) {
            return 0;
        }
        if (!RestartScheduler.cancel(source.getServer())) {
            source.sendFailure(Component.translatableWithFallback("minecrafttweak.restart.none",
                    "再起動の予約はありません。"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatableWithFallback("minecrafttweak.restart.cancel_done",
                "再起動を取りやめました。"), true);
        return 1;
    }
}
