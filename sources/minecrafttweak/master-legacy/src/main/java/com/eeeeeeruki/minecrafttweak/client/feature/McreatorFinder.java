package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.McreatorFinderFeature;
import com.eeeeeeruki.minecrafttweak.legacy.ClientEvents;
import com.eeeeeeruki.minecrafttweak.legacy.Component;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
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
 * /mcreator: 入っている MCreator 製のmodを探して、チャットに送る（/mcreator check は自分にだけ見せる）。
 * （1.12.2 版: チャットを送るときに横取りする。mod の一覧は FML の Loader から取る）
 */
public final class McreatorFinder {
    private static final Map<File, Boolean> CACHE = new HashMap<>();
    private static boolean registered;

    private McreatorFinder() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ClientEvents.onSend(message -> {
            String m = message.trim();
            if (m.equals("/mcreator") || m.equals("/mcreator check")) {
                Minecraft.getMinecraft().ingameGUI.getChatGUI().addToSentMessages(m);
                run(m.equals("/mcreator"));
                return true;
            }
            return false;
        });
    }

    private static boolean enabled() {
        return McreatorFinderFeature.INSTANCE != null && McreatorFinderFeature.INSTANCE.isEnabled();
    }

    private static void addMessage(Component text) {
        Minecraft.getMinecraft().ingameGUI.getChatGUI().printChatMessage(text.toVanilla());
    }

    private static int run(boolean toChat) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!enabled()) {
            addMessage(Component.translatable("minecrafttweak.mcreator.off").withStyle(TextFormatting.RED));
            return 0;
        }
        List<String> names = find();
        String text = names.isEmpty()
                ? I18n.format("minecrafttweak.mcreator.none")
                : I18n.format("minecrafttweak.mcreator.found", names.size(), String.join(", ", names));
        if (toChat && mc.getConnection() != null) {
            LongChat.sendText(text);
        } else {
            addMessage(Component.literal(text).withStyle(TextFormatting.YELLOW));
        }
        return names.size();
    }

    /** MCreator製のmodの名前（同じjarのmodは1つにまとめる）。 */
    public static List<String> find() {
        Map<File, String> byFile = new LinkedHashMap<>();
        for (ModContainer mod : Loader.instance().getActiveModList()) {
            String id = mod.getModId();
            if (id.equals("minecraft") || id.equals("mcp") || id.equals("FML") || id.equals("forge")) {
                continue;
            }
            File file = mod.getSource();
            if (file == null || byFile.containsKey(file)) {
                continue;
            }
            if (isMcreator(file)) {
                byFile.put(file, mod.getName());
            }
        }
        List<String> names = new ArrayList<>(byFile.values());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private static boolean isMcreator(File file) {
        return CACHE.computeIfAbsent(file, f -> {
            if (!f.isFile() || !f.getName().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                return false;
            }
            try (ZipFile zip = new ZipFile(f)) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry e = entries.nextElement();
                    if (e.getName().startsWith("net/mcreator/")) {
                        return true;
                    }
                }
                ZipEntry info = zip.getEntry("mcmod.info");
                if (info != null && info.getSize() < 1_000_000) {
                    try (InputStream in = zip.getInputStream(info)) {
                        String s = new String(com.google.common.io.ByteStreams.toByteArray(in), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                        if (s.contains("mcreator")) {
                            return true;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            return false;
        });
    }
}
