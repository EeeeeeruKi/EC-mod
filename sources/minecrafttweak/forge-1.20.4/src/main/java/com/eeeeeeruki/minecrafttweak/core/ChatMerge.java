package com.eeeeeeruki.minecrafttweak.core;

import com.eeeeeeruki.minecrafttweak.feature.client.ChatExtrasFeature;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;

/**
 * 「チャットの画像」と「チャットのファイル添付」を「チャットの追加機能」にまとめた引き継ぎ。
 * - 設定ファイル: 古い節（client.chat_images / client.chat_files）の値を、新しい節（client.chat_extras）に書きかえる。
 * - 設定コード: 前の番号（9, 9a…, 40, 40a…）を、新しい番号として読む。
 * - ホストの設定: 古い版のサーバーやクライアントとも合うように、前の名前でもやり取りする。
 */
public final class ChatMerge {
    static final String OLD_IMAGES = "chat_images";
    static final String OLD_FILES = "chat_files";
    private static final String ID = "chat_extras";
    /** 前の「チャットの画像」「チャットのファイル添付」の詳細設定（前の英字の順）。 */
    private static final String[] IMAGE_OPTIONS = {"max_height", "max_upload_kb", "load_links", "compress", "compress_kb"};
    private static final String[] FILE_OPTIONS = {"max_file_kb", "scan", "folder"};
    private static final String[] EXTRA_OPTIONS = {"menu", "select", "links", "commands", "markdown"};

    private ChatMerge() {
    }

    // ---------------------------------------------------------------- 設定ファイル

    /** 読み込んだ設定ファイルの中身（「節.名前」→ 書いてある文字）を、新しい形に直す。 */
    static void migrate(Map<String, String> raw) {
        String images = "client." + OLD_IMAGES + ".";
        String files = "client." + OLD_FILES + ".";
        String merged = "client." + ID + ".";
        if (!raw.containsKey(images + "enabled") && !raw.containsKey(files + "enabled")) {
            return; // もう新しい形
        }
        for (String key : IMAGE_OPTIONS) {
            move(raw, images + key, merged + key);
        }
        for (String key : FILE_OPTIONS) {
            move(raw, files + key, merged + key);
        }
        boolean hadImages = isTrue(raw.remove(images + "enabled"));
        boolean hadFiles = isTrue(raw.remove(files + "enabled"));
        boolean hadExtras = ChatExtrasFeature.extrasAvailable() && isTrue(raw.get(merged + "enabled"));
        if (!hadImages && !hadFiles && !hadExtras) {
            raw.put(merged + "enabled", "false"); // 全部オフだった。中の設定は初期値（全部オン）のまま
            return;
        }
        // 前に使っていたものだけがオンになるようにする
        raw.put(merged + "enabled", "true");
        raw.put(merged + "images", String.valueOf(hadImages));
        raw.put(merged + "files", String.valueOf(hadFiles));
        if (!hadExtras) {
            for (String key : EXTRA_OPTIONS) {
                raw.put(merged + key, "false");
            }
        }
    }

    private static void move(Map<String, String> raw, String from, String to) {
        String value = raw.remove(from);
        if (value != null) {
            raw.put(to, value);
        }
    }

    private static boolean isTrue(String text) {
        return text != null && text.equalsIgnoreCase("true");
    }

    // ---------------------------------------------------------------- 設定コード

    /**
     * 前の番号が入っている設定コードを、新しい番号に直す。入っていなければ、そのまま返す。
     * resetFirst は、先に全部初期値に戻す入れ方か。onNow は、いま「チャットの追加機能」がオンか。
     */
    static String translate(String text, boolean resetFirst, boolean onNow) {
        ChatExtrasFeature feature = ChatExtrasFeature.INSTANCE;
        int imagesNo = numberOf(OLD_IMAGES);
        int filesNo = numberOf(OLD_FILES);
        int mergedNo = numberOf(ID);
        List<String> out = new ArrayList<>();
        Boolean images = null;
        Boolean files = null;
        Boolean extras = null;
        String extrasEntry = null;
        boolean legacy = false;
        for (String entry : text.split(",")) {
            int dash = entry.indexOf('-');
            if (dash <= 0 || dash == entry.length() - 1) {
                out.add(entry);
                continue;
            }
            Matcher m = TextSettings.KEY.matcher(entry.substring(0, dash).toLowerCase(Locale.ROOT));
            if (!m.matches() || !m.group(1).isEmpty()) {
                out.add(entry);
                continue;
            }
            int number;
            int option = 0;
            try {
                number = Integer.parseInt(m.group(2));
                if (m.group(3) != null) {
                    option = FeatureOption.indexOfLetters(m.group(3)) + 1;
                } else if (m.group(4) != null) {
                    option = Integer.parseInt(m.group(4));
                }
            } catch (NumberFormatException e) {
                out.add(entry);
                continue;
            }
            String raw = entry.substring(dash + 1);
            if (number == mergedNo && option == 0 && TextSettings.parseBool(raw) != null) {
                extras = TextSettings.parseBool(raw);
                extrasEntry = entry;
                continue;
            }
            if (number != imagesNo && number != filesNo) {
                out.add(entry);
                continue;
            }
            legacy = true;
            String[] names = number == imagesNo ? IMAGE_OPTIONS : FILE_OPTIONS;
            String part = number == imagesNo ? "images" : "files";
            if (option == 0) {
                Boolean value = TextSettings.parseBool(raw);
                if (value == null) {
                    out.add(key(feature, part) + "-" + raw); // 「オン/オフではない」と出す
                } else if (number == imagesNo) {
                    images = value;
                } else {
                    files = value;
                }
            } else if (option <= names.length) {
                out.add(key(feature, names[option - 1]) + "-" + raw);
            } else {
                out.add(entry);
            }
        }
        if (!legacy) {
            return text;
        }
        String merged = String.valueOf(mergedNo);
        boolean anyOn = Boolean.TRUE.equals(images) || Boolean.TRUE.equals(files) || Boolean.TRUE.equals(extras);
        boolean extrasOff = Boolean.FALSE.equals(extras);
        if (resetFirst) {
            // コードにないものは、前は初期値（オフ）だった
            if (!anyOn) {
                // 空のコードにならないように、オフだけは書いておく
                out.add(extrasEntry != null ? extrasEntry : merged + "-f");
                return String.join(",", out);
            }
            images = Boolean.TRUE.equals(images);
            files = Boolean.TRUE.equals(files);
            extrasOff = !Boolean.TRUE.equals(extras);
        } else if (!onNow && anyOn) {
            // 今はオフ。指定されていないものまでオンにならないようにする
            images = Boolean.TRUE.equals(images);
            files = Boolean.TRUE.equals(files);
            extrasOff = !Boolean.TRUE.equals(extras);
        }
        if (images != null) {
            out.add(key(feature, "images") + "-" + (images ? "t" : "f"));
        }
        if (files != null) {
            out.add(key(feature, "files") + "-" + (files ? "t" : "f"));
        }
        if (extrasOff && (anyOn || extras != null)) {
            for (String name : EXTRA_OPTIONS) {
                String target = key(feature, name);
                // 前のコードに入っていた値より、「追加機能はオフだった」を優先する
                for (int i = out.size() - 1; i >= 0; i--) {
                    if (out.get(i).toLowerCase(Locale.ROOT).startsWith(target + "-")) {
                        out.remove(i);
                    }
                }
                out.add(target + "-f");
            }
        }
        if (anyOn) {
            out.add(merged + "-t");
        } else if (Boolean.FALSE.equals(images) && Boolean.FALSE.equals(files) && extras != null) {
            out.add(merged + "-f");
        }
        return String.join(",", out);
    }

    private static int numberOf(String id) {
        List<Feature> all = Features.numbered(false);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(id)) {
                return i + 1;
            }
        }
        return -1;
    }

    private static String key(Feature feature, String optionId) {
        for (FeatureOption option : feature.options()) {
            if (option.id().equals(optionId)) {
                return option.number();
            }
        }
        throw new IllegalStateException("Unknown option: " + optionId);
    }

    // ---------------------------------------------------------------- ホストの設定

    /** サーバー: 古い版のクライアント向けに、前の名前でも知らせる。 */
    static void writeHost(JsonObject root) {
        ChatExtrasFeature f = ChatExtrasFeature.INSTANCE;
        if (f == null || !root.has(ID)) {
            return;
        }
        boolean on = f.isEnabledLocally();
        JsonObject merged = root.getAsJsonObject(ID);
        boolean extras = ChatExtrasFeature.extrasAvailable()
                && (f.menu.get() || f.select.get() || f.links.get() || f.commands.get() || f.markdown.get());
        // 「chat_extras」のオンは、前と同じく右クリックのメニューなどのこと。画像とファイルは下の2つで知らせる
        merged.addProperty("on", on && extras);
        JsonObject options = merged.getAsJsonObject("o");
        root.add(OLD_IMAGES, old(on && f.images.get(), options, IMAGE_OPTIONS));
        root.add(OLD_FILES, old(on && f.files.get(), options, FILE_OPTIONS));
    }

    private static JsonObject old(boolean on, JsonObject options, String[] names) {
        JsonObject o = new JsonObject();
        o.addProperty("on", on);
        JsonObject values = new JsonObject();
        for (String name : names) {
            if (options.has(name)) {
                values.add(name, options.get(name));
            }
        }
        o.add("o", values);
        return o;
    }

    /** クライアント: 届いたホストの設定を、まとめた形にする（古い版のサーバーのものも）。 */
    static void readHost(Map<String, Boolean> on, Map<String, String> options) {
        Boolean images = on.get(OLD_IMAGES);
        Boolean files = on.get(OLD_FILES);
        if (images == null && files == null) {
            return;
        }
        boolean extras = Boolean.TRUE.equals(on.get(ID));
        if (!options.containsKey(ID + ".images")) {
            // 古い版のサーバー: 画像・ファイル・追加機能が別々
            options.put(ID + ".images", Boolean.TRUE.equals(images) ? "t" : "f");
            options.put(ID + ".files", Boolean.TRUE.equals(files) ? "t" : "f");
            copy(options, OLD_IMAGES, IMAGE_OPTIONS);
            copy(options, OLD_FILES, FILE_OPTIONS);
            if (!extras) {
                for (String name : EXTRA_OPTIONS) {
                    options.put(ID + "." + name, "f");
                }
            }
        }
        on.put(ID, extras || Boolean.TRUE.equals(images) || Boolean.TRUE.equals(files));
    }

    private static void copy(Map<String, String> options, String from, String[] names) {
        for (String name : names) {
            String value = options.get(from + "." + name);
            if (value != null) {
                options.put(ID + "." + name, value);
            }
        }
    }
}
