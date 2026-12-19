package com.eeeeeeruki.claudeupdater.command;

import com.eeeeeeruki.claudeupdater.core.ServerCommand;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** /update on Forge 1.12.2 (the old command system, so CommandBase). The work is in {@link ServerCommand}. */
public class UpdateCommand extends CommandBase {
    @Override
    public String getName() {
        return "update";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/update [all | <MOD> [版]]";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 3;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
        ServerCommand.Out out = line -> server.addScheduledTask(() -> sender.sendMessage(new TextComponentString(line)));
        if (args.length == 0) ServerCommand.help(out);
        else if (args.length == 1 && args[0].equalsIgnoreCase("all")) ServerCommand.all(out);
        else ServerCommand.pick(out, args[0], args.length >= 2 ? args[1] : null);
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, BlockPos targetPos) {
        if (args.length == 1) {
            List<String> ids = new ArrayList<>();
            ids.add("all");
            ids.addAll(ServerCommand.modIds());
            return getListOfStringsMatchingLastWord(args, ids);
        }
        if (args.length == 2 && !args[0].equalsIgnoreCase("all")) {
            List<String> versions = new ArrayList<>();
            for (String[] v : ServerCommand.versions(args[0])) versions.add(v[0]);
            return getListOfStringsMatchingLastWord(args, versions);
        }
        return Collections.emptyList();
    }
}
