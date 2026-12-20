package com.eeeeeeruki.minecrafttweak.server.backup;

import com.eeeeeeruki.minecrafttweak.feature.world.FtbBackupsFeature;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;

/**
 * /minecrafttweak backups … FTB Backups 2 のバックアップのメニュー（クリックで選べる一覧）
 * /minecrafttweak backups restore &lt;番号&gt; … 確認を出す
 * /minecrafttweak backups restore &lt;番号&gt; confirm … ワールドを戻して開きなおす（サーバーは止める）
 */
public final class BackupCommand {
    private BackupCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("backups")
                .executes(ctx -> list(ctx.getSource()))
                .then(Commands.literal("restore")
                        .then(Commands.argument("number", IntegerArgumentType.integer(1))
                                .executes(ctx -> confirm(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "number")))
                                .then(Commands.literal("confirm")
                                        .executes(ctx -> restore(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "number"))))));
    }

    private static boolean check(CommandSourceStack source) {
        if (!FtbBackupsFeature.on()) {
            source.sendFailure(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.ftb_backups.off"));
            return false;
        }
        return true;
    }

    private static int list(CommandSourceStack source) {
        if (!check(source)) {
            return 0;
        }
        List<FtbBackups.Entry> list = BackupManager.backups(source.getServer());
        if (list.isEmpty()) {
            source.sendFailure(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.ftb_backups.none"));
            return 0;
        }
        source.sendSuccess(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.ftb_backups.menu").withStyle(ChatFormatting.AQUA), false);
        int shown = Math.min(list.size(), 20);
        for (int i = 0; i < shown; i++) {
            FtbBackups.Entry e = list.get(i);
            String cmd = "/minecrafttweak backups restore " + (i + 1);
            MutableComponent line = new net.minecraft.network.chat.TextComponent(" " + (i + 1) + ". " + e.label()
                            + (e.snapshot() ? " ★" : "") + (e.zip() ? "" : " [folder]"))
                    .withStyle(s -> s.withColor(ChatFormatting.WHITE)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.ftb_backups.click"))));
            source.sendSuccess(line, false);
        }
        if (list.size() > shown) {
            int more = list.size() - shown;
            source.sendSuccess(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.ftb_backups.more", more).withStyle(ChatFormatting.GRAY), false);
        }
        return list.size();
    }

    private static FtbBackups.Entry pick(CommandSourceStack source, int number) {
        List<FtbBackups.Entry> list = BackupManager.backups(source.getServer());
        if (number < 1 || number > list.size()) {
            source.sendFailure(new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.ftb_backups.bad_number"));
            return null;
        }
        return list.get(number - 1);
    }

    private static int confirm(CommandSourceStack source, int number) {
        if (!check(source)) {
            return 0;
        }
        FtbBackups.Entry e = pick(source, number);
        if (e == null) {
            return 0;
        }
        String cmd = "/minecrafttweak backups restore " + number + " confirm";
        boolean dedicated = source.getServer().isDedicatedServer();
        source.sendSuccess(new net.minecraft.network.chat.TranslatableComponent(dedicated ? "minecrafttweak.ftb_backups.confirm_server"
                : "minecrafttweak.ftb_backups.confirm_single", e.label()).withStyle(ChatFormatting.YELLOW), false);
        MutableComponent button = new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.ftb_backups.confirm_button")
                .withStyle(s -> s.withColor(ChatFormatting.RED).withBold(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.ftb_backups.confirm_hover"))));
        source.sendSuccess(button, false);
        return 1;
    }

    private static int restore(CommandSourceStack source, int number) {
        if (!check(source)) {
            return 0;
        }
        FtbBackups.Entry e = pick(source, number);
        if (e == null) {
            return 0;
        }
        Component msg = com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback("minecrafttweak.ftb_backups.restoring",
                "Restoring the world from the backup %s. The server will stop.", e.label()).withStyle(ChatFormatting.GOLD);
        source.getServer().getPlayerList().broadcastMessage(msg, net.minecraft.network.chat.ChatType.SYSTEM, net.minecraft.Util.NIL_UUID);
        BackupManager.scheduleRestore(source.getServer(), e);
        return 1;
    }
}
