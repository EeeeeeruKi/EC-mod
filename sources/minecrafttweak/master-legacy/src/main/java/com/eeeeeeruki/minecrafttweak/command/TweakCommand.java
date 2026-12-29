package com.eeeeeeruki.minecrafttweak.command;

import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraft.util.text.event.HoverEvent;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * /minecrafttweak list … 番号つきの一覧と、今の設定コードを表示
 * /minecrafttweak import &lt;設定コード&gt; … 例: /minecrafttweak import 1-t,1a-0
 * （1.12.2 版はコマンドの仕組みが古いので CommandBase で作る）
 */
public final class TweakCommand extends CommandBase {
    @Override
    public String getName() {
        return "minecrafttweak";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/minecrafttweak <list|import <code>>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 3; // ほかの版と同じ（設定を変えられるので、OP でも強い人だけ）
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws WrongUsageException {
        if (args.length == 0) {
            throw new WrongUsageException(getUsage(sender));
        }
        if (args[0].equalsIgnoreCase("list")) {
            sender.sendMessage(Component.translatable("minecrafttweak.command.list_header").withStyle(TextFormatting.AQUA).toVanilla());
            for (Component line : TextSettings.listLines()) {
                sender.sendMessage(line.toVanilla());
            }
            String now = TextSettings.currentText();
            Component code = Component.literal(now).withStyle(TextFormatting.WHITE);
            // 1.12.2 には「クリックでコピー」がないので、クリックするとチャット欄に入るようにする
            code.getStyle().setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/minecrafttweak import " + now));
            code.getStyle().setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    Component.translatable("minecrafttweak.command.click_copy").toVanilla()));
            sender.sendMessage(Component.translatable("minecrafttweak.command.current", code).withStyle(TextFormatting.GRAY).toVanilla());
            return;
        }
        if (args[0].equalsIgnoreCase("import") && args.length >= 2) {
            String text = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            TextSettings.Result result = TextSettings.apply(text);
            for (Component msg : result.messages()) {
                notifyCommandListener(sender, this, "%s", msg.toVanilla());
            }
            for (Component err : result.errors()) {
                sender.sendMessage(err.copy().withStyle(TextFormatting.RED).toVanilla());
            }
            return;
        }
        throw new WrongUsageException(getUsage(sender));
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, BlockPos targetPos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "list", "import");
        }
        return Collections.emptyList();
    }
}
