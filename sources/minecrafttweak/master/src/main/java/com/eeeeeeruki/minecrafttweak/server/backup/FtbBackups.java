//#file-if FTBB
package com.eeeeeeruki.minecrafttweak.server.backup;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * FTB Backups 2 のバックアップ（backups/backups.json と、そこに書かれた zip・フォルダ）を読む。
 * zip の中は「サーバーのフォルダからの場所」（サーバーなら world/…、一人用なら saves/ワールド名/…）で入っている。
 */
public final class FtbBackups {
    private FtbBackups() {
    }

    /** バックアップ1つ。 */
    public record Entry(String worldName, long createTime, Path location, String format, String name, boolean snapshot) {
        public boolean zip() {
            return "ZIP".equals(format);
        }

        public String label() {
            String time = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss").format(new Date(createTime));
            return name != null && !name.isBlank() ? time + " " + name : time;
        }
    }

    // ---------------------------------------------------------------- 一覧

    /** backups.json がありそうな場所（FTB Backups 2 の設定 backup_location も見る）。 */
    private static List<Path> jsonCandidates(Path world) {
        List<Path> list = new ArrayList<>();
        Path abs = world.toAbsolutePath().normalize();
        Path cwd = Path.of("").toAbsolutePath();
        for (Path root : new Path[]{cwd, abs.getParent(), abs.getParent() == null ? null : abs.getParent().getParent()}) {
            if (root == null) {
                continue;
            }
            list.add(root.resolve("backups").resolve("backups.json"));
            Path config = root.resolve("config").resolve("ftbbackups2.json");
            try {
                if (Files.isRegularFile(config)) {
                    JsonElement e = JsonParser.parseString(Files.readString(config, StandardCharsets.UTF_8));
                    if (e.isJsonObject() && e.getAsJsonObject().has("backup_location")) {
                        String loc = e.getAsJsonObject().get("backup_location").getAsString();
                        if (!loc.isBlank() && !".".equals(loc)) {
                            Path p = Path.of(loc);
                            list.add(0, (p.isAbsolute() ? p : root.resolve(p)).resolve("backups.json"));
                            list.add(1, root.resolve("backups").resolve("backups.json"));
                        }
                    }
                }
            } catch (Exception ignored) {
                // 設定が読めなければ、ふつうの場所だけ見る
            }
        }
        return list;
    }

    /** そのワールドのバックアップ（新しい順。zip とフォルダで、ファイルがあるものだけ）。 */
    public static List<Entry> list(Path world) {
        String worldName = world.toAbsolutePath().normalize().getFileName().toString();
        Map<String, Entry> found = new LinkedHashMap<>();
        for (Path json : jsonCandidates(world)) {
            if (!Files.isRegularFile(json)) {
                continue;
            }
            try {
                JsonElement root = JsonParser.parseString(Files.readString(json, StandardCharsets.UTF_8));
                JsonArray arr = root.isJsonArray() ? root.getAsJsonArray()
                        : root.isJsonObject() && root.getAsJsonObject().has("backups") ? root.getAsJsonObject().getAsJsonArray("backups") : null;
                if (arr == null) {
                    continue;
                }
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) {
                        continue;
                    }
                    JsonObject o = el.getAsJsonObject();
                    if (!worldName.equals(str(o, "worldName"))) {
                        continue;
                    }
                    if (o.has("complete") && !o.get("complete").getAsBoolean()) {
                        continue;
                    }
                    String format = str(o, "backupFormat");
                    String loc = str(o, "backupLocation");
                    if (loc == null) {
                        continue;
                    }
                    Path location = Path.of(loc);
                    if (!location.isAbsolute()) {
                        location = json.getParent().resolve(location);
                    }
                    if (format == null) {
                        format = loc.endsWith(".zip") ? "ZIP" : Files.isDirectory(location) ? "DIRECTORY" : "?";
                    }
                    if (!("ZIP".equals(format) && Files.isRegularFile(location)) && !("DIRECTORY".equals(format) && Files.isDirectory(location))) {
                        continue;
                    }
                    long time = o.has("createTime") ? o.get("createTime").getAsLong() : 0;
                    if (time > 0 && time < 100_000_000_000L) {
                        time *= 1000; // 秒で書かれていたとき
                    }
                    found.putIfAbsent(location.toAbsolutePath().normalize().toString(),
                            new Entry(worldName, time, location, format, str(o, "backupName"), o.has("snapshot") && o.get("snapshot").getAsBoolean()));
                }
            } catch (Exception e) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read {}", json, e);
            }
        }
        List<Entry> list = new ArrayList<>(found.values());
        list.sort(Comparator.comparingLong(Entry::createTime).reversed());
        return list;
    }

    private static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    // ---------------------------------------------------------------- ワールドを戻す

    /**
     * ワールドをバックアップの中身に入れかえる（サーバーが止まってファイルを閉じたあとに呼ぶ）。
     * 今のワールドは「ワールド名_before_restore_日時」に名前を変えて残す（消さない）。戻した後の場所を返す。
     */
    public static Path restore(Path world, Entry backup) throws IOException {
        world = world.toAbsolutePath().normalize();
        Path parent = world.getParent();
        String name = world.getFileName().toString();
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
        Path tmp = parent.resolve(name + "_twEEk_restoring_" + stamp);
        Files.createDirectories(tmp);
        if (backup.zip()) {
            extractZip(backup.location(), name, tmp);
        } else {
            copyDirectory(backup.location(), name, tmp);
        }
        if (!Files.isRegularFile(tmp.resolve("level.dat"))) {
            throw new IOException("level.dat not found in the backup");
        }
        Path old = parent.resolve(name + "_before_restore_" + stamp);
        if (Files.exists(world)) {
            Files.move(world, old);
        }
        try {
            Files.move(tmp, world);
        } catch (IOException e) {
            if (Files.exists(old) && !Files.exists(world)) {
                Files.move(old, world); // 入れかえに失敗したら元に戻す
            }
            throw e;
        }
        return old;
    }

    /** zip の中で、そのワールドのフォルダの頭（「…/ワールド名/」）を探す。 */
    private static String worldPrefix(List<String> names, String worldName) {
        String best = null;
        for (String n : names) {
            String s = n.replace('\\', '/');
            if (s.equals(worldName + "/level.dat") || s.endsWith("/" + worldName + "/level.dat")) {
                String prefix = s.substring(0, s.length() - "level.dat".length());
                if (best == null || prefix.length() < best.length()) {
                    best = prefix;
                }
            }
        }
        if (best == null) {
            for (String n : names) {
                if (n.replace('\\', '/').equals("level.dat")) {
                    return ""; // ワールドの中身がそのまま入っている zip
                }
            }
        }
        return best;
    }

    private static void extractZip(Path zip, String worldName, Path target) throws IOException {
        try (ZipFile file = new ZipFile(zip.toFile())) {
            List<String> names = new ArrayList<>();
            for (Enumeration<? extends ZipEntry> en = file.entries(); en.hasMoreElements(); ) {
                names.add(en.nextElement().getName());
            }
            String prefix = worldPrefix(names, worldName);
            if (prefix == null) {
                throw new IOException("the world was not found in the backup");
            }
            Path base = target.toAbsolutePath().normalize();
            for (Enumeration<? extends ZipEntry> en = file.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                String n = e.getName().replace('\\', '/');
                if (!n.startsWith(prefix) || n.length() == prefix.length()) {
                    continue;
                }
                Path out = base.resolve(n.substring(prefix.length())).normalize();
                if (!out.startsWith(base)) {
                    continue; // zip の外に出る名前は使わない
                }
                if (e.isDirectory()) {
                    Files.createDirectories(out);
                    continue;
                }
                Files.createDirectories(out.getParent());
                try (InputStream in = file.getInputStream(e)) {
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    /** フォルダ形式のバックアップの中で、そのワールドのフォルダを探す。 */
    private static Path worldDir(Path dir, String worldName) throws IOException {
        if (Files.isRegularFile(dir.resolve(worldName).resolve("level.dat"))) {
            return dir.resolve(worldName);
        }
        try (Stream<Path> s = Files.walk(dir, 4)) {
            return s.filter(p -> p.getFileName() != null && p.getFileName().toString().equals("level.dat")
                            && p.getParent() != null && p.getParent().getFileName().toString().equals(worldName))
                    .map(Path::getParent).findFirst()
                    .orElse(Files.isRegularFile(dir.resolve("level.dat")) ? dir : null);
        }
    }

    private static void copyDirectory(Path dir, String worldName, Path target) throws IOException {
        Path src = worldDir(dir, worldName);
        if (src == null) {
            throw new IOException("the world was not found in the backup");
        }
        try (Stream<Path> s = Files.walk(src)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                Path out = target.resolve(src.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    Files.copy(p, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    // ---------------------------------------------------------------- チャンクを1つ読む

    /** 最後に読んだリージョンファイル（同じファイルの壊れたチャンクが続くことが多いので）。 */
    private static final Map<String, byte[]> REGION_CACHE = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > 4;
        }
    };

    /** バックアップの中のファイル（ワールドからの場所 rel）を読む。なければ null。 */
    static byte[] readFile(Entry backup, String rel) throws IOException {
        String key = backup.location() + "|" + rel;
        synchronized (REGION_CACHE) {
            byte[] cached = REGION_CACHE.get(key);
            if (cached != null) {
                return cached.length == 0 ? null : cached;
            }
        }
        byte[] data = null;
        if (backup.zip()) {
            try (ZipFile file = new ZipFile(backup.location().toFile())) {
                String suffix = backup.worldName() + "/" + rel;
                ZipEntry best = null;
                for (Enumeration<? extends ZipEntry> en = file.entries(); en.hasMoreElements(); ) {
                    ZipEntry e = en.nextElement();
                    String n = e.getName().replace('\\', '/');
                    if (n.equals(suffix) || n.endsWith("/" + suffix)) {
                        if (best == null || n.length() < best.getName().length()) {
                            best = e;
                        }
                    }
                }
                if (best != null) {
                    try (InputStream in = file.getInputStream(best)) {
                        data = in.readAllBytes();
                    }
                }
            }
        } else {
            Path dir = worldDir(backup.location(), backup.worldName());
            if (dir != null) {
                Path p = dir.resolve(rel).normalize();
                if (p.startsWith(dir) && Files.isRegularFile(p)) {
                    data = Files.readAllBytes(p);
                }
            }
        }
        synchronized (REGION_CACHE) {
            REGION_CACHE.put(key, data == null ? new byte[0] : data);
        }
        return data;
    }

    /**
     * リージョンファイル（.mca）の中身から、チャンク（x, z はワールドのチャンク座標）の NBT（解凍したもの）を取り出す。
     * 中にないときは null。大きすぎて外に出してあるチャンク（.mcc）は external で読む。
     */
    static byte[] chunkFromRegion(byte[] region, int x, int z, java.util.function.Function<String, byte[]> external) throws IOException {
        if (region == null || region.length < 8192) {
            return null;
        }
        int index = ((x & 31) + (z & 31) * 32) * 4;
        int offset = ((region[index] & 0xFF) << 24) | ((region[index + 1] & 0xFF) << 16) | ((region[index + 2] & 0xFF) << 8) | (region[index + 3] & 0xFF);
        if (offset == 0) {
            return null;
        }
        int sector = offset >>> 8;
        long start = (long) sector * 4096L;
        if (start + 5 > region.length) {
            return null;
        }
        int pos = (int) start;
        int length = ((region[pos] & 0xFF) << 24) | ((region[pos + 1] & 0xFF) << 16) | ((region[pos + 2] & 0xFF) << 8) | (region[pos + 3] & 0xFF);
        int type = region[pos + 4] & 0xFF;
        byte[] payload;
        if ((type & 128) != 0) {
            payload = external.apply("c." + x + "." + z + ".mcc");
            if (payload == null) {
                return null;
            }
            type &= 127;
        } else {
            if (length <= 1 || pos + 4 + length > region.length) {
                return null;
            }
            payload = java.util.Arrays.copyOfRange(region, pos + 5, pos + 4 + length);
        }
        InputStream in;
        switch (type) {
            case 1 -> in = new GZIPInputStream(new ByteArrayInputStream(payload));
            case 2 -> in = new InflaterInputStream(new ByteArrayInputStream(payload));
            case 3 -> in = new ByteArrayInputStream(payload);
            default -> {
                return null; // LZ4 などは読まない
            }
        }
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(payload.length * 3);
            s.transferTo(out);
            return out.toByteArray();
        }
    }

    /** NBT として読めるか確かめる。 */
    static boolean validNbt(byte[] nbt) {
        try {
            return net.minecraft.nbt.NbtIo.read(new DataInputStream(new ByteArrayInputStream(nbt))) != null;
        } catch (Exception e) {
            return false;
        }
    }
}
