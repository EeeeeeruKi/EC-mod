package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

import javax.swing.JFileChooser;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.io.File;
import java.util.function.Consumer;

/**
 * ファイルを選ぶ窓（1.12.2 版）。1.12.2 の LWJGL 2 には TinyFileDialogs がないので、Java の Swing の窓を使う。
 * 別のスレッドで開き、選んだファイルはゲームのメインスレッドで渡す。
 */
public final class FilePicker {
    private static volatile boolean open;

    private FilePicker() {
    }

    public static void open(String[] patterns, String current, Consumer<String> onPicked) {
        openIn(patterns, startPath(current), onPicked);
    }

    public static void openIn(String[] patterns, String start, Consumer<String> onPicked) {
        if (open) {
            return;
        }
        open = true;
        String title = I18n.format("minecrafttweak.config.browse.title");
        String description = I18n.format("minecrafttweak.config.browse.filter", String.join(", ", patterns));
        Thread thread = new Thread(() -> {
            try {
                try {
                    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                } catch (Throwable ignored) {
                }
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle(title);
                File startFile = new File(start);
                if (startFile.isDirectory()) {
                    chooser.setCurrentDirectory(startFile);
                } else {
                    chooser.setSelectedFile(startFile);
                }
                String[] exts = new String[patterns.length];
                for (int i = 0; i < patterns.length; i++) {
                    exts[i] = patterns[i].replace("*.", "");
                }
                if (exts.length > 0) {
                    chooser.setFileFilter(new FileNameExtensionFilter(description, exts));
                } // 空なら、どんなファイルでも選べる
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                    String result = chooser.getSelectedFile().getAbsolutePath();
                    Minecraft.getMinecraft().addScheduledTask(() -> onPicked.accept(result));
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
        String title = I18n.format("minecrafttweak.config.browse.folder_title");
        String start = current == null || current.trim().isEmpty() ? System.getProperty("user.home") : current.trim();
        Thread thread = new Thread(() -> {
            try {
                try {
                    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                } catch (Throwable ignored) {
                }
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle(title);
                chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                File startFile = new File(start);
                if (startFile.isDirectory()) {
                    chooser.setCurrentDirectory(startFile);
                }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                    String result = chooser.getSelectedFile().getAbsolutePath();
                    Minecraft.getMinecraft().addScheduledTask(() -> onPicked.accept(result));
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
        if (current != null && !current.trim().isEmpty() && !current.startsWith("http")) {
            File f = new File(current.trim());
            if (f.getParentFile() != null && f.getParentFile().isDirectory()) {
                return f.getAbsolutePath();
            }
        }
        File music = new File(System.getProperty("user.home"), "Music");
        if (music.isDirectory()) {
            return music.getAbsolutePath();
        }
        return System.getProperty("user.home");
    }
}
