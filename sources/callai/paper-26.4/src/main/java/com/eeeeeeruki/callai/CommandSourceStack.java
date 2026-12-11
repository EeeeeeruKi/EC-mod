package com.eeeeeeruki.callai;

import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;

import java.util.function.Supplier;

/** /ai コマンドを使った人（プレイヤー・コンソール・コマンドブロック） */
public final class CommandSourceStack {
    private static final SimpleCommandExceptionType NOT_PLAYER =
            new SimpleCommandExceptionType(new LiteralMessage("このコマンドはプレイヤーだけが使えます。"));

    private final CommandSender sender;

    public CommandSourceStack(CommandSender sender) {
        this.sender = sender;
    }

    public CommandSender sender() {
        return sender;
    }

    public void sendSuccess(Supplier<Component> message, boolean broadcast) {
        Component c = message.get();
        sender.sendMessage(c.adv());
        if (broadcast && !(sender instanceof ConsoleCommandSender)) {
            CallAI.LOGGER.info("[{}: {}]", sender.getName(), c.getString());
        }
    }

    public void sendFailure(Component message) {
        net.kyori.adventure.text.Component a = message.adv();
        if (a.color() == null) a = a.color(NamedTextColor.RED);
        sender.sendMessage(a);
    }

    public ServerPlayer getPlayerOrException() throws CommandSyntaxException {
        if (sender instanceof Player p) return ServerPlayer.of(p);
        throw NOT_PLAYER.create();
    }

    public ServerPlayer getPlayer() {
        return sender instanceof Player p ? ServerPlayer.of(p) : null;
    }

    /** プレイヤーなら ServerPlayer、それ以外は null */
    public Object getEntity() {
        return getPlayer();
    }

    public MinecraftServer getServer() {
        return MinecraftServer.get();
    }

    public String getTextName() {
        return sender.getName();
    }

    public boolean hasPermission(int level) {
        if (level <= 0) return true;
        if (sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender) return true;
        if (sender instanceof BlockCommandSender) return level <= 2;
        if (sender instanceof Player p) return ServerPlayer.of(p).hasPermissions(level);
        return sender.isOp();
    }
}
