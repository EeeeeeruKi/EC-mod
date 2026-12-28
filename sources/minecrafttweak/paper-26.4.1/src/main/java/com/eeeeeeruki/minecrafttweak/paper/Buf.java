package com.eeeeeeruki.minecrafttweak.paper;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** twEEk（mod 版）の通信と同じ形で、数字・文字・バイト列を読み書きする（Minecraft の FriendlyByteBuf と同じ並び）。 */
final class Buf {
    private final byte[] data;
    private int pos;

    Buf(byte[] data) {
        this.data = data;
    }

    int readVarInt() {
        int value = 0;
        int shift = 0;
        byte b;
        do {
            if (shift >= 35) {
                throw new IllegalStateException("VarInt too big");
            }
            b = data[pos++];
            value |= (b & 0x7F) << shift;
            shift += 7;
        } while ((b & 0x80) != 0);
        return value;
    }

    boolean readBoolean() {
        return data[pos++] != 0;
    }

    String readUtf(int max) {
        int len = readVarInt();
        if (len < 0 || len > max * 3) {
            throw new IllegalStateException("string too long");
        }
        String s = new String(data, pos, len, StandardCharsets.UTF_8);
        pos += len;
        return s;
    }

    byte[] readByteArray(int max) {
        int len = readVarInt();
        if (len < 0 || len > max) {
            throw new IllegalStateException("bytes too long");
        }
        byte[] out = new byte[len];
        System.arraycopy(data, pos, out, 0, len);
        pos += len;
        return out;
    }

    static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Writer varInt(int value) {
            while ((value & ~0x7F) != 0) {
                out.write((value & 0x7F) | 0x80);
                value >>>= 7;
            }
            out.write(value);
            return this;
        }

        Writer utf(String s) {
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            varInt(b.length);
            out.writeBytes(b);
            return this;
        }

        Writer bytes(byte[] b) {
            varInt(b.length);
            out.writeBytes(b);
            return this;
        }

        byte[] toBytes() {
            return out.toByteArray();
        }
    }
}
