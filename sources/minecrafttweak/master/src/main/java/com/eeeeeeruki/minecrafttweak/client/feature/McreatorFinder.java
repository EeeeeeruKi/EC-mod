package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.McreatorFinderFeature;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
//#if NEO21
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforgespi.language.IModInfo;
//#elif FORGELIKE
import net.minecraftforge.fml.ModList;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.forgespi.language.IModInfo;
//#else
import com.eeeeeeruki.minecrafttweak.platform.Platform;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
//#endif

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * MCreator製modさがし。
 * MCreator で作ったmodは、ふつう次のどちらかでわかる。
 * - クラスが net/mcreator/ の下にある（MCreator が最初に付けるパッケージ）
 * - mods.toml / neoforge.mods.toml に「MCreator」と書いてある（credits の「Created using mod maker MCreator」など）
 */
public final class McreatorFinder {
    private static final Map<Path, Boolean> CACHE = new HashMap<>();
    private static boolean registered;

    private McreatorFinder() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
//#if NEO21
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> registerCommand(e.getDispatcher()));
//#elif FORGE and MC<11700
        // 1.16 の Forge にはクライアントのコマンドがないので、チャットに打った「/mcreator」を先に受け取る
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.ClientChatEvent e) -> {
            String m = e.getMessage().trim();
            if (m.equals("/mcreator") || m.equals("/mcreator check")) {
                e.setCanceled(true);
                run(m.equals("/mcreator"));
            }
        });
//#elif FORGELIKE
        MinecraftForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> registerCommand(e.getDispatcher()));
//#else
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> registerCommand(dispatcher));
//#endif
    }

    private static boolean enabled() {
        return McreatorFinderFeature.INSTANCE != null && McreatorFinderFeature.INSTANCE.isEnabled();
    }

//#if not FABRIC
    private static void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("mcreator")
//#else
    private static void registerCommand(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(ClientCommandManager.literal("mcreator")
//#endif
                .executes(ctx -> run(true))
//#if not FABRIC
                .then(Commands.literal("check").executes(ctx -> run(false))));
//#else
                .then(ClientCommandManager.literal("check").executes(ctx -> run(false))));
//#endif
    }

    private static int run(boolean toChat) {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled()) {
            mc.gui.getChat().addMessage(Component.translatable("minecrafttweak.mcreator.off").withStyle(ChatFormatting.RED));
            return 0;
        }
        List<String> names = find();
        String text = names.isEmpty()
                ? I18n.get("minecrafttweak.mcreator.none")
                : I18n.get("minecrafttweak.mcreator.found", names.size(), String.join(", ", names));
        if (toChat && mc.getConnection() != null) {
            LongChat.sendText(text);
        } else {
            mc.gui.getChat().addMessage(Component.literal(text).withStyle(ChatFormatting.YELLOW));
        }
        return names.size();
    }

    /** MCreator製のmodの名前（同じjarのmodは1つにまとめる）。 */
    public static List<String> find() {
        Map<Path, String> byFile = new LinkedHashMap<>();
//#if not FABRIC
        for (IModInfo info : ModList.get().getMods()) {
            String id = info.getModId();
            if (id.equals("minecraft") || id.equals("neoforge") || id.equals("forge")) {
//#else
        for (Platform.ModFile info : Platform.mods()) {
            String id = info.id();
            if (id.equals("minecraft") || id.equals("java") || id.equals("fabricloader") || id.startsWith("fabric-")) {
//#endif
//#if MC>=12100 or not FABRIC
                continue;
            }
//#endif
//#if not FABRIC
            Path path;
            try {
                path = info.getOwningFile().getFile().getFilePath();
            } catch (Throwable t) {
//#endif
//#if not FABRIC or MC<12100
                continue;
            }
//#endif
//#if FABRIC
            Path path = info.path();
//#endif
            if (path == null || byFile.containsKey(path)) {
                continue;
            }
            if (isMcreator(path)) {
//#if not FABRIC
                byFile.put(path, info.getDisplayName());
//#else
                byFile.put(path, info.name());
//#endif
            }
        }
        List<String> names = new ArrayList<>(byFile.values());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private static boolean isMcreator(Path path) {
        return CACHE.computeIfAbsent(path, p -> {
            if (!Files.isRegularFile(p) || !p.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                return false;
            }
            try (ZipFile zip = new ZipFile(p.toFile())) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry e = entries.nextElement();
                    if (e.getName().startsWith("net/mcreator/")) {
                        return true;
                    }
                }
//#if not FABRIC
                for (String toml : new String[]{"META-INF/neoforge.mods.toml", "META-INF/mods.toml"}) {
//#else
                for (String toml : new String[]{"fabric.mod.json", "META-INF/neoforge.mods.toml", "META-INF/mods.toml"}) {
//#endif
                    ZipEntry e = zip.getEntry(toml);
                    if (e != null && e.getSize() < 1_000_000) {
                        try (InputStream in = zip.getInputStream(e)) {
                            String s = new String(in.readAllBytes(), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                            if (s.contains("mcreator")) {
                                return true;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
                // 読めないファイルは飛ばす
            }
            return false;
        });
    }
}
