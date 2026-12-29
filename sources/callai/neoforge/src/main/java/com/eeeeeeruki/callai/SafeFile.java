package com.eeeeeeruki.callai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 保存の途中で止まったり、読めないファイルを空で上書きしたりして、中身をなくさないようにします */
final class SafeFile {
    /** 読めなくて、別の名前で残すこともできなかったファイル。上書きしない */
    private static final Set<Path> LOCKED = ConcurrentHashMap.newKeySet();

    private SafeFile() {}

    /** 読めなかったファイルを、別の名前で残します */
    static void broken(Path file) {
        if (!Files.exists(file)) return;
        Path keep = file.resolveSibling(file.getFileName() + ".broken-" + System.currentTimeMillis());
        try {
            Files.move(file, keep);
            CallAI.LOGGER.warn("[Call AI] 読めなかったファイルを {} に残しました。", keep);
        } catch (Exception e) {
            LOCKED.add(file.toAbsolutePath());
            CallAI.LOGGER.error("[Call AI] {} を読めず、別の名前で残すこともできませんでした。中身を守るため、このファイルには保存しません: {}", file, e.toString());
        }
    }

    /** 一時ファイルに全部書いてから入れ替えます */
    static void write(Path file, String text) throws IOException {
        if (LOCKED.contains(file.toAbsolutePath())) throw new IOException("読めなかったファイルなので、上書きしません");
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, text, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
