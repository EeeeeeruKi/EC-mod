package com.eeeeeeruki.minecrafttweak.core;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * チャットの画像を、決めた大きさ以下に圧縮する。透明な所がなければ JPEG、あれば PNG にして、
 * 入らなければ画質を下げ、それでも入らなければ縦横を縮める。重いので、別のスレッドで呼ぶ。
 */
public final class ImageShrink {
    /** 圧縮する前のファイルは、この大きさまで読む。 */
    public static final int MAX_SOURCE = 32 * 1024 * 1024;
    private static final int MAX_SIDE = 2048;
    private static final int MIN_SIDE = 32;
    private static final float[] QUALITY = {0.88F, 0.75F, 0.6F, 0.45F};

    private ImageShrink() {
    }

    /** target バイト以下にした画像。もう小さい・動くGIF・読めない・縮められないときは、元のまま返す。 */
    public static byte[] shrink(byte[] bytes, int target) {
        if (bytes.length <= target) {
            return bytes;
        }
        try {
            if (animated(bytes)) {
                return bytes; // 1コマだけになってしまうので、動くGIFは変えない
            }
            BufferedImage source = SafeImage.read(bytes, MAX_SIDE);
            if (source == null) {
                return bytes;
            }
            boolean alpha = transparent(source);
            int side = Math.min(MAX_SIDE, Math.max(source.getWidth(), source.getHeight()));
            while (true) {
                BufferedImage image = scaled(source, side, alpha);
                if (alpha) {
                    byte[] png = png(image);
                    if (png.length <= target) {
                        return png;
                    }
                } else {
                    for (float q : QUALITY) {
                        byte[] jpeg = jpeg(image, q);
                        if (jpeg.length <= target) {
                            return jpeg;
                        }
                    }
                }
                if (side <= MIN_SIDE) {
                    return bytes;
                }
                side = Math.max(MIN_SIDE, side * 3 / 4);
            }
        } catch (Exception | OutOfMemoryError e) {
            return bytes;
        }
    }

    private static boolean animated(byte[] b) throws IOException {
        if (b.length < 3 || b[0] != 'G' || b[1] != 'I' || b[2] != 'F') {
            return false;
        }
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(b))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return true;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, false, true);
                return reader.getNumImages(true) > 1;
            } finally {
                reader.dispose();
            }
        }
    }

    private static boolean transparent(BufferedImage image) {
        if (!image.getColorModel().hasAlpha()) {
            return false;
        }
        int w = image.getWidth();
        int[] row = new int[w];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, w, 1, row, 0, w);
            for (int c : row) {
                if (c >>> 24 != 255) {
                    return true;
                }
            }
        }
        return false;
    }

    private static BufferedImage scaled(BufferedImage src, int side, boolean alpha) {
        double s = Math.min(1.0, side / (double) Math.max(src.getWidth(), src.getHeight()));
        int w = Math.max(1, (int) Math.round(src.getWidth() * s));
        int h = Math.max(1, (int) Math.round(src.getHeight() * s));
        BufferedImage dst = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return dst;
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", out)) {
            throw new IOException("no PNG writer");
        }
        return out.toByteArray();
    }

    private static byte[] jpeg(BufferedImage image, float quality) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
