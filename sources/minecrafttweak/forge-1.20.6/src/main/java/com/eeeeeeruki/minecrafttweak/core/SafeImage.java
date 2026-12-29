package com.eeeeeeruki.minecrafttweak.core;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * ほかの人が送った画像を、メモリを使いすぎずに読む。
 * ファイルが小さくても縦横がとても大きい画像があるので、先に幅と高さだけを読んで確かめる。
 */
public final class SafeImage {
    private static final int MAX_SIDE = 16384;
    private static final long MAX_PIXELS = 50_000_000L;
    /** GIF は全部の大きさのまま広げて重ねるので、上限を小さくする（2048×2048）。 */
    private static final long MAX_GIF_PIXELS = 2048L * 2048;

    public static final class TooLargeException extends IOException {
        TooLargeException(int width, int height) {
            super("image is too large: " + width + "x" + height);
        }
    }

    private SafeImage() {
    }

    /** 画像を読む。使う大きさ（wantSide）よりずっと大きければ、間引きながら読む。読めない形式なら null。 */
    public static BufferedImage read(byte[] bytes, int wantSide) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                if (w <= 0 || h <= 0 || w > MAX_SIDE || h > MAX_SIDE || (long) w * h > MAX_PIXELS) {
                    throw new TooLargeException(w, h);
                }
                ImageReadParam param = reader.getDefaultReadParam();
                int step = Math.max(1, Math.max(w, h) / (wantSide * 2));
                param.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    /** GIF の全体の大きさか、1コマの大きさを確かめる。 */
    public static void checkGif(int width, int height) throws TooLargeException {
        if (width < 0 || height < 0 || (long) width * height > MAX_GIF_PIXELS) {
            throw new TooLargeException(width, height);
        }
    }
}
