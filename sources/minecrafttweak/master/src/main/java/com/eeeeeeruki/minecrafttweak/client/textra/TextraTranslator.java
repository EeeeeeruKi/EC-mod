//#file-if TEXTRA
package com.eeeeeeruki.minecrafttweak.client.textra;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.client.CategoryScreen;
import com.eeeeeeruki.minecrafttweak.client.FeatureDetailScreen;
import com.eeeeeeruki.minecrafttweak.client.TweakConfigScreen;
import com.eeeeeeruki.minecrafttweak.core.TweakConfig;
import com.eeeeeeruki.minecrafttweak.feature.client.TextraTranslateFeature;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.Resource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 同意の確認、翻訳する文の収集、ja_jp.json の書き出し。
 * 書き出し先はゲームフォルダの minecrafttweak-textra（いちばん下の優先度のリソースパック）。
 * 同意していない間は、何も送らない。
 */
public final class TextraTranslator {
    private static final String PACK_ID = "minecrafttweak_textra";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** 前の版が「50% chance」の「% c」を書式とまちがえて、おかしく訳した文。 */
    private static final java.util.regex.Pattern OLD_PERCENT = java.util.regex.Pattern.compile("% +[a-zA-Z]");
    private static final String CACHE_VERSION = "#version";
    private static final int BATCH_LINES = 20;
    private static final int BATCH_CHARS = 1500;

    private static TextraTranslateFeature feature;
    private static Boolean consented;
    private static boolean using;
    /** このゲームを起動してから翻訳を始めたときのキー（キーを入れ直したら、もう一度始める）。 */
    private static String startedWith;
    private static volatile boolean running;
    /** 画面に重ねている訳。読み込み直しで消えたら、重ね直す（ゲームのスレッドだけで触る）。 */
    private static final Map<String, String> shown = new java.util.HashMap<>();
    /** 調べている途中の名前空間。終わっていれば null。 */
    private static java.util.Deque<String> scanning;
    private static Map<String, Map<String, String>> found;
    private static Runnable afterScan;

    private TextraTranslator() {
    }

    public static void register(TextraTranslateFeature owner, IEventBus modBus) {
        feature = owner;
        modBus.addListener(TextraTranslator::onPackFinders);
        // 詳細設定の画面に「TexTraに登録」のボタンを出す（開く前に確認の画面が出る）
        FeatureDetailScreen.EXTRA.put(owner.id(), parent -> new ConfirmLinkScreen(open -> {
            if (open) {
                Util.getPlatform().openUri(TextraClient.BASE);
            }
            Minecraft.getInstance().setScreen(parent);
        }, TextraClient.BASE, true));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> onTick());
    }

    private static Path root() {
        return FMLPaths.GAMEDIR.get().resolve("minecrafttweak-textra");
    }

    private static Path consentFile() {
        return FMLPaths.CONFIGDIR.get().resolve("minecrafttweak-textra.json");
    }

    private static String instance() {
        return FMLPaths.GAMEDIR.get().toAbsolutePath().normalize().toString();
    }

    /** この起動構成（ゲームフォルダ）で同意したか。設定ごと別の起動構成にコピーしたときは false。 */
    private static boolean consented() {
        if (consented == null) {
            try {
                JsonObject json = JsonParser.parseString(Files.readString(consentFile(), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                consented = instance().equals(json.get("instance").getAsString());
                using = consented && (!json.has("use") || json.get("use").getAsBoolean());
            } catch (IOException | RuntimeException e) {
                consented = false;
                using = false;
            }
        }
        return consented;
    }

    static void accept() {
        consented = true;
        save(true);
    }

    /** 同意は残したまま、使っているかどうかを記録する（次の起動でリソースパックを読むかの判断に使う）。 */
    private static void save(boolean use) {
        using = use;
        JsonObject json = new JsonObject();
        json.addProperty("instance", instance());
        json.addProperty("use", use);
        try {
            Files.writeString(consentFile(), GSON.toJson(json), StandardCharsets.UTF_8);
        } catch (IOException e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not save the TexTra consent: {}", e.toString());
        }
    }

    static void decline() {
        feature.setEnabled(false);
    }

    /** オフにしたとき。一度した同意は残すので、次にオンにしても警告は出ない。 */
    private static void stop() {
        if (consented() && using) {
            save(false);
        }
        startedWith = null;
        shown.clear();
        if (scanning != null) {
            scanning = null;
            afterScan = null;
            running = false;
        }
        TextraLanguage.remove();
    }

    private static boolean active() {
        return feature.isEnabledLocally() && consented();
    }

    private static void onPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }
        event.addRepositorySource(consumer -> {
            // 起動直後は設定がまだ読み込まれていないので、同意の記録で判断する
            if (!consented() || !using || !Files.isRegularFile(root().resolve("pack.mcmeta"))) {
                return;
            }
            Pack pack = Pack.readMetaAndCreate(
                    new PackLocationInfo(PACK_ID, Component.literal("TexTra ja_jp (Powered by NICT)"),
                            PackSource.BUILT_IN, Optional.empty()),
                    new PathPackResources.PathResourcesSupplier(root()),
                    PackType.CLIENT_RESOURCES,
                    new PackSelectionConfig(true, Pack.Position.BOTTOM, false));
            if (pack != null) {
                consumer.accept(pack);
            }
        });
    }

    private static void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (!TweakConfig.SPEC.isLoaded() || mc.getOverlay() != null) {
            return;
        }
        if (!feature.isEnabledLocally()) {
            stop();
            return;
        }
        Screen screen = mc.screen;
        if (!consented()) {
            if (screen == null || screen instanceof TitleScreen || screen instanceof TweakConfigScreen
                    || screen instanceof CategoryScreen || screen instanceof FeatureDetailScreen) {
                mc.setScreen(new TextraNoticeScreen(screen));
            }
            return;
        }
        if (!using) {
            save(true);
        }
        // F3+T や言語の切り替えで読み込み直すと重ねた訳が消えるので、重ね直す
        if (!shown.isEmpty() && "ja_jp".equals(mc.getLanguageManager().getSelected()) && !TextraLanguage.applied()) {
            TextraLanguage.apply(shown);
        }
        if (scanning != null) {
            scan(mc);
            return;
        }
        if (running || !(screen instanceof TitleScreen || mc.level != null && screen == null)) {
            return;
        }
        String userId = feature.userId.get().trim();
        String key = feature.apiKey.get().trim();
        String secret = feature.apiSecret.get().trim();
        String signature = userId + "\n" + key + "\n" + secret;
        if (signature.equals(startedWith)) {
            return;
        }
        startedWith = signature;
        if (userId.isEmpty() || key.isEmpty() || secret.isEmpty()) {
            toast(Component.translatable("minecrafttweak.textra.no_key"));
            return;
        }
        running = true;
        int limit = feature.perLaunch.get();
        found = new LinkedHashMap<>();
        scanning = new java.util.ArrayDeque<>(mc.getResourceManager().getNamespaces().stream().sorted().toList());
        Map<String, Map<String, String>> targets = found;
        afterScan = () -> {
            Thread thread = new Thread(
                    () -> run(new TextraClient(TextraClient.BASE, userId, key, secret), targets, limit),
                    "minEcraft twEEk TexTra");
            thread.setDaemon(true);
            thread.start();
        };
    }

    /** ゲームが固まらないように、1回のtickでは5ミリ秒くらいずつ調べる。 */
    private static void scan(Minecraft mc) {
        long end = System.nanoTime() + 5_000_000L;
        while (!scanning.isEmpty() && System.nanoTime() < end) {
            collect(mc, scanning.poll(), found);
        }
        if (scanning.isEmpty()) {
            scanning = null;
            afterScan.run();
            afterScan = null;
        }
    }

    /** ja_jp.json がどこにもない名前空間の、en_us の中身。 */
    private static void collect(Minecraft mc, String namespace, Map<String, Map<String, String>> targets) {
        if (namespace.equals("minecraft") || namespace.equals("realms")) {
            return;
        }
        ResourceLocation ja = ResourceLocation.fromNamespaceAndPath(namespace, "lang/ja_jp.json");
        if (mc.getResourceManager().getResourceStack(ja).stream()
                .anyMatch(r -> !PACK_ID.equals(r.sourcePackId()))) {
            // そのmodに日本語が付いたら、作ったものは消す
            try {
                Files.deleteIfExists(output(namespace));
            } catch (IOException ignored) {
                // 残っていても、優先度が低いので表示には出ない
            }
            return;
        }
        Map<String, String> english = new LinkedHashMap<>();
        ResourceLocation en = ResourceLocation.fromNamespaceAndPath(namespace, "lang/en_us.json");
        for (Resource resource : mc.getResourceManager().getResourceStack(en)) {
            try (Reader reader = resource.openAsReader()) {
                for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                    if (e.getValue().isJsonPrimitive()) {
                        english.put(e.getKey(), e.getValue().getAsString());
                    }
                }
            } catch (IOException | RuntimeException e) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read {}: {}", en, e.toString());
            }
        }
        if (!english.isEmpty()) {
            targets.put(namespace, english);
        }
    }

    private static Path output(String namespace) {
        return root().resolve("assets").resolve(namespace).resolve("lang").resolve("ja_jp.json");
    }

    /** 背景のスレッド。訳した文は cache.json にためて、同じ文は2回送らない。 */
    private static void run(TextraClient client, Map<String, Map<String, String>> targets, int limit) {
        Map<String, String> cache = new LinkedHashMap<>();
        int sentLines = 0;
        String error = null;
        try {
            Files.createDirectories(root());
            Path cacheFile = root().resolve("cache.json");
            if (Files.isRegularFile(cacheFile)) {
                try {
                    JsonParser.parseString(Files.readString(cacheFile, StandardCharsets.UTF_8)).getAsJsonObject()
                            .entrySet().forEach(e -> cache.put(e.getKey(), e.getValue().getAsString()));
                } catch (RuntimeException e) {
                    MinecraftTweak.LOGGER.warn("minEcraft twEEk: ignoring a broken TexTra cache");
                }
            }
            if (!"2".equals(cache.put(CACHE_VERSION, "2"))) {
                cache.keySet().removeIf(line -> OLD_PERCENT.matcher(line).find()); // 1回だけ訳し直す
            }
            write(root().resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\":34,\"description\":\"Machine translation. Powered by NICT\"}}");

            java.util.Set<String> unique = new java.util.LinkedHashSet<>();
            targets.values().forEach(map -> map.values().forEach(value -> {
                for (String line : value.split("\n", -1)) {
                    if (translatable(line) && !cache.containsKey(line) && unique.size() < limit) {
                        unique.add(line);
                    }
                }
            }));
            List<String> pending = new ArrayList<>(unique);

            // 前の起動の途中でゲームを閉じていても、訳してある分はここで書き出す
            show(export(targets, cache, true));

            try {
                int from = 0;
                while (from < pending.size() && feature.isEnabledLocally()) {
                    List<String> lines = new ArrayList<>();
                    List<List<String>> kept = new ArrayList<>();
                    List<String> sent = new ArrayList<>();
                    int chars = 0;
                    while (from < pending.size() && lines.size() < BATCH_LINES
                            && (lines.isEmpty() || chars + pending.get(from).length() <= BATCH_CHARS)) {
                        String line = pending.get(from++);
                        List<String> k = new ArrayList<>();
                        lines.add(line);
                        sent.add(TextraClient.protect(line, k));
                        kept.add(k);
                        chars += line.length();
                    }
                    List<String> result = client.translateLines(sent);
                    if (result == null) {
                        result = new ArrayList<>();
                        for (String one : sent) {
                            Thread.sleep(1000);
                            result.add(client.translate(one).replace("\r", "").replace('\n', ' '));
                        }
                    }
                    for (int i = 0; i < lines.size(); i++) {
                        String done = TextraClient.restore(result.get(i), kept.get(i));
                        // 書式が壊れた訳は使わない（英語のまま。同じ文は送り直さない）
                        cache.put(lines.get(i), done == null ? lines.get(i) : done);
                    }
                    write(cacheFile, GSON.toJson(cache));
                    sentLines += lines.size();
                    // 全部終わる前にゲームを閉じても残るように、まとまりごとに書き出す
                    show(export(targets, cache, false));
                    Thread.sleep(1000); // サーバーに負荷をかけない
                }
            } catch (IOException e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: TexTra translation stopped: {}", error);
            }

        } catch (IOException e) {
            error = e.getClass().getSimpleName();
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not write the translation: {}", e.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            running = false;
        }
        boolean translated = sentLines > 0;
        String failed = error;
        Minecraft.getInstance().execute(() -> {
            if (failed != null) {
                toast(Component.translatable("minecrafttweak.textra.failed", failed));
            } else if (translated && active()) {
                toast(Component.translatable("minecrafttweak.textra.done"));
            }
        });
    }

    /** 訳せた文だけを画面に反映する（全体の読み込み直しはしない）。 */
    private static void show(Map<String, String> japanese) {
        if (japanese.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (active()) {
                shown.putAll(japanese);
                if ("ja_jp".equals(mc.getLanguageManager().getSelected())) {
                    TextraLanguage.apply(japanese);
                }
            }
        });
    }

    /** 訳せたところまで ja_jp.json に書き出す（残りは英語）。中身が変わったファイルの文（all のときは全部）を返す。 */
    private static Map<String, String> export(Map<String, Map<String, String>> targets, Map<String, String> cache,
            boolean all) throws IOException {
        Map<String, String> changed = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, String>> target : targets.entrySet()) {
            Map<String, String> japanese = new LinkedHashMap<>();
            target.getValue().forEach((key, value) -> {
                String[] lines = value.split("\n", -1);
                boolean any = false;
                for (int i = 0; i < lines.length; i++) {
                    String ja = cache.get(lines[i]);
                    if (ja != null && !ja.equals(lines[i])) {
                        lines[i] = ja;
                        any = true;
                    }
                }
                if (any) {
                    japanese.put(key, String.join("\n", lines));
                }
            });
            if (!japanese.isEmpty()) {
                Path file = output(target.getKey());
                String json = GSON.toJson(japanese);
                if (!Files.isRegularFile(file) || !Files.readString(file, StandardCharsets.UTF_8).equals(json)) {
                    Files.createDirectories(file.getParent());
                    write(file, json);
                    changed.putAll(japanese);
                } else if (all) {
                    changed.putAll(japanese);
                }
            }
        }
        return changed;
    }

    private static boolean translatable(String line) {
        return line.length() <= BATCH_CHARS && line.chars().anyMatch(c -> c < 128 && Character.isLetter(c));
    }

    private static void write(Path file, String text) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void toast(Component message) {
        Minecraft mc = Minecraft.getInstance();
        mc.getToasts().addToast(SystemToast.multiline(mc, SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                Component.literal("TexTra (Powered by NICT)"), message));
    }
}
