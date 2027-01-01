package com.eeeeeeruki.minecrafttweak.paper;

// mod 版の server/ChatFileStore.java のコピー（直すときは両方直す）

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * サーバーがチャットのファイルを置いておく場所（ディスク）。受け取った分から順に書くので、大きいファイルでもメモリを使わない。
 * 置き場はサーバーを立ち上げ直すたびに空にする。合計が増えすぎたら、古いものから消す。
 * Minecraft のクラスを使わない。サーバーのメインスレッドだけで使う。
 */
public final class ChatFileStore {
    /** 置いておく合計の目安（送れる最大の2倍のほうが大きければ、そちら）。 */
    private static final long MIN_TOTAL = 8L * 1024 * 1024 * 1024;
    /** これだけはディスクを空けておく。 */
    private static final long FREE_MARGIN = 512L * 1024 * 1024;

    public enum Error { TOO_BIG, NO_SPACE, BROKEN }

    public static final class Entry {
        public final String id;
        public final String name;
        public final long size;
        private final File file;

        private Entry(String id, String name, long size, File file) {
            this.id = id;
            this.name = name;
            this.size = size;
            this.file = file;
        }
    }

    /** 中身を1個受け取った結果。全部そろったら entry が入る。 */
    public static final class Received {
        public final int next;
        public final int total;
        public final String text;
        public final Entry entry;

        private Received(int next, int total, String text, Entry entry) {
            this.next = next;
            this.total = total;
            this.text = text;
            this.entry = entry;
        }
    }

    private static final class Upload {
        String id;
        String name;
        String text;
        long size;
        long written;
        int total;
        int next;
        File part;
        OutputStream out;
    }

    private final File dir;
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<UUID, Upload> uploads = new HashMap<>();

    private final int downChunk;

    public ChatFileStore(File dir) {
        this(dir, ChatFileFormat.DOWN_CHUNK);
    }

    public ChatFileStore(File dir, int downChunk) {
        this.dir = dir;
        this.downChunk = downChunk;
        File[] old = dir.listFiles();
        if (old != null) {
            for (File f : old) {
                if (f.getName().matches("[0-9a-f]{20}\\.(bin|part)")) { // 自分が作ったものだけ消す
                    delete(f);
                }
            }
        }
    }

    /** 受け取り始める。始められれば null。 */
    public Error begin(UUID who, int total, ChatFileFormat.Header header, long max) {
        abort(who);
        if (header == null || total != ChatFileFormat.chunks(header.size, ChatFileFormat.UP_CHUNK)) {
            return Error.BROKEN;
        }
        if (header.size > max) {
            return Error.TOO_BIG;
        }
        trim(Math.max(MIN_TOTAL, max * 2) - header.size);
        long reserved = 0;
        for (Upload u : uploads.values()) {
            reserved += u.size - u.written;
        }
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return Error.NO_SPACE;
        }
        if (dir.getUsableSpace() < header.size + reserved + FREE_MARGIN) {
            return Error.NO_SPACE;
        }
        Upload u = new Upload();
        u.id = ChatFileFormat.newId();
        u.name = header.name;
        u.text = header.text;
        u.size = header.size;
        u.total = total;
        u.part = new File(dir, u.id + ".part");
        try {
            u.out = new FileOutputStream(u.part);
        } catch (IOException e) {
            return Error.NO_SPACE;
        }
        uploads.put(who, u);
        return null;
    }

    /** 中身を受け取る。順番や大きさがおかしい・書けないときは、やめて null。 */
    public Received chunk(UUID who, int index, byte[] data) {
        Upload u = uploads.get(who);
        if (u == null) {
            return null;
        }
        if (index != u.next || data.length == 0 || u.written + data.length > u.size) {
            abort(who);
            return null;
        }
        try {
            u.out.write(data);
            u.written += data.length;
            u.next++;
            if (u.next < u.total) {
                return new Received(u.next, u.total, u.text, null);
            }
            u.out.close();
            File done = new File(dir, u.id + ".bin");
            if (u.written != u.size || !u.part.renameTo(done)) {
                abort(who);
                return null;
            }
            uploads.remove(who);
            Entry entry = new Entry(u.id, u.name, u.size, done);
            entries.put(u.id, entry);
            return new Received(u.next, u.total, u.text, entry);
        } catch (IOException e) {
            abort(who);
            return null;
        }
    }

    public boolean uploading(UUID who) {
        return uploads.containsKey(who);
    }

    /** 途中のものを捨てる。 */
    public void abort(UUID who) {
        Upload u = uploads.remove(who);
        if (u != null) {
            try {
                u.out.close();
            } catch (IOException ignored) {
            }
            delete(u.part);
        }
    }

    /** 置いてあるファイル。なければ null。 */
    public Entry find(String id) {
        Entry e = entries.get(id);
        if (e != null && !e.file.isFile()) {
            entries.remove(id);
            return null;
        }
        return e;
    }

    public void remove(String id) {
        Entry e = entries.remove(id);
        if (e != null) {
            delete(e.file);
        }
    }

    /** index 番目（downChunk バイトずつ）の中身。読めなければ null。 */
    public byte[] read(Entry e, int index) {
        long from = (long) index * downChunk;
        if (index < 0 || from >= e.size) {
            return null;
        }
        byte[] out = new byte[(int) Math.min(downChunk, e.size - from)];
        try (RandomAccessFile file = new RandomAccessFile(e.file, "r")) {
            file.seek(from);
            file.readFully(out);
            return out;
        } catch (IOException x) {
            return null;
        }
    }

    /** サーバーを止めるときに全部消す。 */
    public void clear() {
        for (UUID who : uploads.keySet().toArray(new UUID[0])) {
            abort(who);
        }
        for (String id : entries.keySet().toArray(new String[0])) {
            remove(id);
        }
    }

    private void trim(long room) {
        long sum = 0;
        for (Entry e : entries.values()) {
            sum += e.size;
        }
        for (Upload u : uploads.values()) {
            sum += u.size;
        }
        Iterator<Entry> it = entries.values().iterator();
        while (sum > room && it.hasNext()) {
            Entry e = it.next();
            sum -= e.size;
            it.remove();
            delete(e.file);
        }
    }

    private static void delete(File f) {
        try {
            Files.deleteIfExists(f.toPath());
        } catch (IOException e) {
            f.deleteOnExit();
        }
    }
}
