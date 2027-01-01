//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.world.CommandLevelFeature;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * コマンドの権限レベルを差し替える（サーバー側）。1秒ごとに、指定のあるコマンドの「使える条件」を入れ替える。
 * オフにするか指定を消すと、元の条件に戻す。データパックの読み直しでコマンドが作り直されても、また入れ替える。
 * /tp と /teleport のような別名は、どちらに指定しても両方に効く。
 */
public final class CommandLevels {
    private static Field requirement;
    private static boolean broken;

    private CommandLevels() {
    }

    private static final class LevelCheck implements Predicate<CommandSourceStack> {
        final Predicate<CommandSourceStack> original;
        final int level;
        final boolean raiseOnly;

        LevelCheck(Predicate<CommandSourceStack> original, int level, boolean raiseOnly) {
            this.original = original;
            this.level = level;
            this.raiseOnly = raiseOnly;
        }

        @Override
        public boolean test(CommandSourceStack source) {
            if (!(source.getEntity() instanceof ServerPlayer)) {
                return original.test(source); // コンソール・コマンドブロック・ファンクションは元のまま
            }
            boolean ok = has(source, level);
            return raiseOnly ? ok && original.test(source) : ok;
        }
    }

    private static boolean has(CommandSourceStack source, int level) {
        if (level <= 0) {
            return true;
        }
//#if MC>=260400
        return source.permissions().hasPermission(level == 1 ? net.minecraft.server.permissions.Permissions.COMMANDS_MODERATOR
                : level == 2 ? net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER
                : level == 3 ? net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN
                : net.minecraft.server.permissions.Permissions.COMMANDS_OWNER);
//#elif MC>=12111
        return (level == 1 ? net.minecraft.commands.Commands.LEVEL_MODERATORS
                : level == 2 ? net.minecraft.commands.Commands.LEVEL_GAMEMASTERS
                : level == 3 ? net.minecraft.commands.Commands.LEVEL_ADMINS
                : net.minecraft.commands.Commands.LEVEL_OWNERS).check(source.permissions());
//#else
        return source.hasPermission(level);
//#endif
    }

    /** サーバーの毎 tick（mixin/command/CommandLevelMixin）。 */
    public static void tick(MinecraftServer server) {
//#if MC<260400
        if (broken || server.getTickCount() % 20 != 0) {
            return;
        }
        try {
            if (apply(server.getCommands().getDispatcher().getRoot())) {
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    server.getCommands().sendCommands(p); // 入力の候補も変える
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            MinecraftTweak.LOGGER.warn("[twEEk] could not change command permission levels", e);
        }
//#endif
    }

    /** 指定に合わせる。何か変えたら true。 */
    @SuppressWarnings("unchecked")
    private static boolean apply(CommandNode<CommandSourceStack> root) throws ReflectiveOperationException {
        Map<String, Integer> rules = CommandRules.parse(CommandLevelFeature.activeRules());
        Map<String, Integer> levels = new HashMap<String, Integer>(rules);
        // 別名（/tp → /teleport など）は、本体と同じ指定にする
        for (CommandNode<CommandSourceStack> node : root.getChildren()) {
            CommandNode<CommandSourceStack> target = node.getRedirect();
            if (target != null && root.getChild(target.getName()) == target && rules.containsKey(node.getName())
                    && !levels.containsKey(target.getName())) {
                levels.put(target.getName(), rules.get(node.getName()));
            }
        }
        for (CommandNode<CommandSourceStack> node : root.getChildren()) {
            CommandNode<CommandSourceStack> target = node.getRedirect();
            if (target != null && root.getChild(target.getName()) == target && !levels.containsKey(node.getName())
                    && levels.containsKey(target.getName())) {
                levels.put(node.getName(), levels.get(target.getName()));
            }
        }
        if (requirement == null) {
            Field f = CommandNode.class.getDeclaredField("requirement");
            f.setAccessible(true);
            requirement = f;
        }
        boolean changed = false;
        for (CommandNode<CommandSourceStack> node : root.getChildren()) {
            Predicate<CommandSourceStack> now = (Predicate<CommandSourceStack>) requirement.get(node);
            LevelCheck mine = now instanceof LevelCheck ? (LevelCheck) now : null;
            Integer level = levels.get(node.getName());
            if (level == null) {
                if (mine != null) {
                    requirement.set(node, mine.original);
                    changed = true;
                }
            } else if (mine == null || mine.level != level) {
                CommandNode<CommandSourceStack> target = node.getRedirect();
                boolean raiseOnly = CommandRules.raiseOnly(node.getName())
                        || target != null && CommandRules.raiseOnly(target.getName());
                requirement.set(node, new LevelCheck(mine == null ? now : mine.original, level, raiseOnly));
                changed = true;
            }
        }
        return changed;
    }
}
