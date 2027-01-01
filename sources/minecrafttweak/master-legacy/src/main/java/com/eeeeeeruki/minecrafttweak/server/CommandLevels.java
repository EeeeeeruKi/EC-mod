package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.feature.world.CommandLevelFeature;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommand;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * コマンドの権限レベルを差し替える（1.12.2）。コマンドの一覧の中身を、条件だけ違う包みに入れ替える。
 * オフにするか指定を消すと元に戻す。プレイヤー以外（コンソール・コマンドブロック）は元のまま。
 */
public final class CommandLevels {
    private static boolean registered;
    private int ticks;

    public static void register() {
        if (!registered) {
            registered = true;
            MinecraftForge.EVENT_BUS.register(new CommandLevels());
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++ticks % 20 != 0) {
            return;
        }
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null) {
            return;
        }
        Map<String, Integer> rules = CommandRules.parse(CommandLevelFeature.activeRules());
        Map<String, ICommand> commands = server.getCommandManager().getCommands();
        // 別名はどれに指定しても、本体と全部の別名に効く
        Map<ICommand, Integer> levels = new HashMap<ICommand, Integer>();
        for (Map.Entry<String, Integer> rule : rules.entrySet()) {
            ICommand c = commands.get(rule.getKey());
            if (c != null) {
                levels.put(unwrap(c), rule.getValue());
            }
        }
        List<Map.Entry<String, ICommand>> entries = new ArrayList<Map.Entry<String, ICommand>>(commands.entrySet());
        for (Map.Entry<String, ICommand> e : entries) {
            ICommand original = unwrap(e.getValue());
            Integer level = levels.get(original);
            if (level == null) {
                if (original != e.getValue()) {
                    commands.put(e.getKey(), original);
                }
            } else if (original == e.getValue() || ((Wrapper) e.getValue()).level != level) {
                commands.put(e.getKey(), new Wrapper(original, level));
            }
        }
    }

    private static ICommand unwrap(ICommand command) {
        return command instanceof Wrapper ? ((Wrapper) command).original : command;
    }

    private static final class Wrapper implements ICommand {
        final ICommand original;
        final int level;

        Wrapper(ICommand original, int level) {
            this.original = original;
            this.level = level;
        }

        @Override
        public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
            if (!(sender.getCommandSenderEntity() instanceof EntityPlayerMP)) {
                return original.checkPermission(server, sender);
            }
            // 1.12.2 の canUseCommand はレベル0でも OP でない人を断るので、0 は先に通す
            boolean ok = level <= 0 || sender.canUseCommand(level, "minecrafttweak.command_level");
            return CommandRules.raiseOnly(original.getName()) ? ok && original.checkPermission(server, sender) : ok;
        }

        @Override
        public String getName() {
            return original.getName();
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return original.getUsage(sender);
        }

        @Override
        public List<String> getAliases() {
            return original.getAliases();
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            original.execute(server, sender, args);
        }

        @Override
        public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, BlockPos targetPos) {
            return original.getTabCompletions(server, sender, args, targetPos);
        }

        @Override
        public boolean isUsernameIndex(String[] args, int index) {
            return original.isUsernameIndex(args, index);
        }

        @Override
        public int compareTo(ICommand other) {
            return original.compareTo(unwrap(other));
        }
    }
}
