package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
//#if MC<260100
import org.lwjgl.util.tinyfd.TinyFileDialogs;
//#endif

import java.io.File;
import java.util.function.Consumer;

/** パソコンの「ファイルを開く」画面を出して、選んだファイルの場所を返す（別のスレッドで開くので、ゲームは止まらない）。 */
public final class FilePicker {
    private static volatile boolean open;

    private FilePicker() {
    }

    public static void open(String[] patterns, String current, Consumer<String> onPicked) {
        openIn(patterns, startPath(current), onPicked);
    }

    /** 開いたときの場所（フォルダなら最後に区切り文字を付ける）を決めて開く。 */
    public static void openIn(String[] patterns, String start, Consumer<String> onPicked) {
        if (open) {
            return;
        }
        open = true;
        String title = I18n.get("minecrafttweak.config.browse.title");
        String description = patterns.length == 0 ? null : I18n.get("minecrafttweak.config.browse.filter", String.join(", ", patterns));
        Thread thread = new Thread(() -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                // patterns が空なら、どんなファイルでも選べる
                PointerBuffer filters = patterns.length == 0 ? null : stack.mallocPointer(patterns.length);
                for (String p : patterns) {
                    filters.put(stack.UTF8(p));
                }
                if (filters != null) {
                    filters.flip();
                }
//#if MC>=260100
                // 26.1 からは LWJGL の tinyfd がコンパイルのときに見えないので、あるときだけリフレクションで呼ぶ
                Class<?> dialogs = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
                String result = (String) dialogs.getMethod("tinyfd_openFileDialog", CharSequence.class, CharSequence.class,
                        PointerBuffer.class, CharSequence.class, boolean.class).invoke(null, title, start, filters, description, false);
//#else
                String result = TinyFileDialogs.tinyfd_openFileDialog(title, start, filters, description, false);
//#endif
                if (result != null && !result.isEmpty()) {
                    Minecraft.getInstance().execute(() -> onPicked.accept(result));
                }
            } catch (Throwable t) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not open the file dialog", t);
            } finally {
                open = false;
            }
        }, "minEcraft twEEk file dialog");
        thread.setDaemon(true);
        thread.start();
    }

    /** 「フォルダを選ぶ」画面を出す。 */
    public static void chooseFolder(String current, Consumer<String> onPicked) {
        if (open) {
            return;
        }
        open = true;
        String title = I18n.get("minecrafttweak.config.browse.folder_title");
        File now = current == null || current.isBlank() ? null : new File(current.trim());
        String start = now != null && now.isDirectory() ? now.getAbsolutePath() : System.getProperty("user.home");
        Thread thread = new Thread(() -> {
            try {
//#if MC>=260100
                Class<?> dialogs = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
                String result = (String) dialogs.getMethod("tinyfd_selectFolderDialog", CharSequence.class, CharSequence.class)
                        .invoke(null, title, start);
//#else
                String result = TinyFileDialogs.tinyfd_selectFolderDialog(title, start);
//#endif
                if (result != null && !result.isEmpty()) {
                    Minecraft.getInstance().execute(() -> onPicked.accept(result));
                }
            } catch (Throwable t) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not open the folder dialog", t);
            } finally {
                open = false;
            }
        }, "minEcraft twEEk folder dialog");
        thread.setDaemon(true);
        thread.start();
    }

    private static String startPath(String current) {
        if (current != null && !current.isBlank() && !current.startsWith("http")) {
            File f = new File(current.trim());
            if (f.getParentFile() != null && f.getParentFile().isDirectory()) {
                return f.getAbsolutePath();
            }
        }
        File music = new File(System.getProperty("user.home"), "Music");
        if (music.isDirectory()) {
            return music.getAbsolutePath() + File.separator;
        }
        return System.getProperty("user.home") + File.separator;
    }
}
