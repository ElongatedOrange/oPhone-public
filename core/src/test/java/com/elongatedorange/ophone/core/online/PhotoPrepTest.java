package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.Random;
import com.elongatedorange.ophone.core.ui.ImageSize;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.junit.jupiter.api.Test;

class PhotoPrepTest {
    static byte[] baselineJpeg() throws IOException {
        return PhotoPrep.toSendableJpeg(noisePng(64, 48)).orElseThrow();
    }

    static byte[] progressiveJpeg(int w, int h) throws IOException {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(noisePng(w, h)));
        BufferedImage rgb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        rgb.setRGB(0, 0, w, h, img.getRGB(0, 0, w, h, null, 0, w), 0, w);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream ios = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            writer.write(null, new IIOImage(rgb, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    @Test
    void whatASenderProducesIsAnAcceptableReceivedPhoto() throws IOException {
        for (byte[] png : new byte[][] {noisePng(64, 48), noisePng(2000, 3000)}) {
            byte[] jpeg = PhotoPrep.toSendableJpeg(png).orElseThrow();
            ImageSize.Jpeg j = ImageSize.jpegStructure(jpeg).orElseThrow();
            assertTrue(j.baseline(), "baseline");
            assertEquals(1, j.scans());
            assertTrue(ImageSize.acceptableReceivedPhoto(jpeg));
        }
    }

    static byte[] noisePng(int w, int h) throws IOException {
        Random r = new Random(42);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int red = clamp(x * 255 / w + r.nextInt(41) - 20);
                int green = clamp(y * 255 / h + r.nextInt(41) - 20);
                int blue = clamp(128 + r.nextInt(41) - 20);
                img.setRGB(x, y, 0xFF000000 | red << 16 | green << 8 | blue);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private static BufferedImage decode(byte[] jpeg) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(jpeg));
    }

    private static boolean startsWithJpegMagic(byte[] b) {
        return b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    @Test
    void largePngBecomesJpegUnderLimitWithLongestSide1280() throws IOException {
        Optional<byte[]> jpeg = PhotoPrep.toSendableJpeg(noisePng(2000, 3000));
        assertTrue(jpeg.isPresent());
        assertTrue(startsWithJpegMagic(jpeg.get()));
        assertTrue(jpeg.get().length <= 262_144, "was " + jpeg.get().length);
        BufferedImage img = decode(jpeg.get());
        assertEquals(1280, Math.max(img.getWidth(), img.getHeight()));
        assertEquals(1280, img.getHeight());
        assertEquals(853, img.getWidth());
    }

    @Test
    void smallPngKeepsItsSize() throws IOException {
        Optional<byte[]> jpeg = PhotoPrep.toSendableJpeg(noisePng(200, 100));
        assertTrue(jpeg.isPresent());
        assertTrue(startsWithJpegMagic(jpeg.get()));
        BufferedImage img = decode(jpeg.get());
        assertEquals(200, img.getWidth());
        assertEquals(100, img.getHeight());
    }

    @Test
    void garbageBytesAreEmpty() {
        assertTrue(PhotoPrep.toSendableJpeg(new byte[] {1, 2, 3, 4, 5}).isEmpty());
        assertTrue(PhotoPrep.toSendableJpeg(new byte[0]).isEmpty());
        assertTrue(PhotoPrep.toSendableJpeg(null).isEmpty());
    }
}
