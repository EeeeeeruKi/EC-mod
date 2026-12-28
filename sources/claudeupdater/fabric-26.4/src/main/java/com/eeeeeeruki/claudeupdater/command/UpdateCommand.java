package com.eeeeeeruki.claudeupdater.command;

import com.eeeeeeruki.claudeupdater.core.ServerCommand;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.LiteralMessage;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * /update on the server (a dedicated server, and the world of single player too):
 * /update all, /update &lt;MOD&gt;, /update &lt;MOD&gt; &lt;version&gt;. The work is in {@link ServerCommand}.
 */
public final class UpdateCommand {
    private UpdateCommand() {
    }

    private static final SuggestionProvider<CommandSourceStack> MODS =
            SuggestionProviders.serverOnly((server, ctx, b) -> {
        String typed = b.getRemaining().toLowerCase(Locale.ROOT);
        for (String id : ServerCommand.modIds()) if (id.startsWith(typed)) b.suggest(id);
        return b.buildFuture();
    });

    private static final SuggestionProvider<CommandSourceStack> VERSIONS =
            SuggestionProviders.serverOnly((server, ctx, b) -> {
        String typed = b.getRemaining().toLowerCase(Locale.ROOT);
        for (String[] v : ServerCommand.versions(arg(ctx, "mod"))) {
            if (!v[0].toLowerCase(Locale.ROOT).startsWith(typed)) continue;
            if (v[1] != null) b.suggest(v[0], new LiteralMessage(v[1]));
            else b.suggest(v[0]);
        }
        return b.buildFuture();
    });

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("update")
                // 26.4: commands are written with codecs, so a plain predicate, Brigadier arguments or lambdas crash the world load
                .requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(
                        net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN)))
                .executes(ctx -> {
                    ServerCommand.help(out(ctx.getSource()));
                    return 1;
                })
                .then(Commands.literal("all").executes(ctx -> {
                    ServerCommand.all(out(ctx.getSource()));
                    return 1;
                }))
                .then(Commands.argument("mod", word()).suggests(MODS)
                        .executes(ctx -> {
                            ServerCommand.pick(out(ctx.getSource()), arg(ctx, "mod"), null);
                            return 1;
                        })
                        .then(Commands.argument("version", word()).suggests(VERSIONS)
                                .executes(ctx -> {
                                    ServerCommand.pick(out(ctx.getSource()), arg(ctx, "mod"),
                                            arg(ctx, "version"));
                                    return 1;
                                }))));
    }

    /** Lines come from another thread: send them on the server thread. */
    private static ServerCommand.Out out(CommandSourceStack src) {
        boolean english = !(src.getEntity() instanceof net.minecraft.world.entity.player.Player);
        return new ServerCommand.Out() {
            @Override
            public void send(String line) {
                src.getServer().execute(() -> UpdateCommand.send(src, line));
            }

            @Override
            public boolean english() {
                return english;
            }
        };
    }

    private static com.mojang.brigadier.arguments.ArgumentType<String> word() {
        return StringArgument.word();
    }

    private static String arg(com.mojang.brigadier.context.CommandContext<?> ctx, String name) {
        return StringArgument.getString(ctx, name);
    }

    private static void send(CommandSourceStack src, String line) {
        src.sendSuccess(() -> Component.literal(line), false);
    }
}
