package com.elongatedorange.ophone.core.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImageSizeTest {
    @TempDir Path dir;

    private static byte[] encode(String format, int w, int h) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    @Test void readsJpegAndPngHeaders() throws IOException {
        assertEquals(Optional.of(new ImageSize(400, 300)), ImageSize.of(encode("jpg", 400, 300)));
        assertEquals(Optional.of(new ImageSize(7, 1280)), ImageSize.of(encode("png", 7, 1280)));
    }

    @Test void hostileOrTruncatedInputGivesNothingAndNeverThrows() throws IOException {
        byte[] jpeg = encode("jpg", 64, 48);
        for (int n = 0; n < 40; n++) {
            ImageSize.of(Arrays.copyOf(jpeg, n));
        }
        assertEquals(Optional.empty(), ImageSize.of(new byte[0]));
        assertEquals(Optional.empty(), ImageSize.of(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3}));
        assertEquals(Optional.empty(), ImageSize.of(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xC0,
                0, 11, 8, 0, 0, 0, 0, 3, 1, 0x22, 0}));
        Random r = new Random(7);
        for (int i = 0; i < 2000; i++) {
            byte[] junk = new byte[r.nextInt(64)];
            r.nextBytes(junk);
            if (junk.length > 2) {
                junk[0] = (byte) 0xFF;
                junk[1] = (byte) 0xD8;
            }
            ImageSize.of(junk);
        }
    }

    @Test void hugeDeclaredSizeIsReadButDoesNotFitTheLimit() {
        byte[] sof = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xC0, 0, 11, 8, (byte) 0xFF, (byte) 0xFF,
                (byte) 0xFF, (byte) 0xFF, 3, 1, 0x22, 0};
        ImageSize s = ImageSize.of(sof).orElseThrow();
        assertEquals(65535, s.width());
        assertFalse(s.withinPhotoLimit());
        assertTrue(new ImageSize(1280, 720).withinPhotoLimit());
        assertFalse(new ImageSize(1281, 720).withinPhotoLimit());
    }

    private static byte[] synthetic(int sof, int scans) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xD8});
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) sof, 0, 11, 8, 0, 48, 0, 64, 1, 1, 0x11, 0});
        for (int i = 0; i < scans; i++) {
            out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xDA, 0, 8, 1, 1, 0, 0, 63, 0});
            out.writeBytes(new byte[] {0x12, (byte) 0xFF, 0x00, 0x34, (byte) 0xFF, (byte) 0xD0, 0x56});
        }
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xD9});
        return out.toByteArray();
    }

    private static byte[] progressive(int w, int h) throws IOException {
        javax.imageio.ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (javax.imageio.stream.ImageOutputStream ios = new javax.imageio.stream.MemoryCacheImageOutputStream(out)) {
            writer.setOutput(ios);
            javax.imageio.ImageWriteParam param = writer.getDefaultWriteParam();
            param.setProgressiveMode(javax.imageio.ImageWriteParam.MODE_DEFAULT);
            writer.write(null, new javax.imageio.IIOImage(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), null,
                    null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    @Test void baselineJpegIsAccepted() throws IOException {
        byte[] jpeg = encode("jpg", 400, 300);
        ImageSize.Jpeg j = ImageSize.jpegStructure(jpeg).orElseThrow();
        assertEquals(new ImageSize(400, 300), j.size());
        assertTrue(j.baseline());
        assertEquals(1, j.scans());
        assertTrue(ImageSize.acceptableReceivedPhoto(jpeg));
        assertTrue(ImageSize.acceptableReceivedPhoto(synthetic(0xC1, 4)), "extended sequential, 4 scans");
    }

    @Test void progressiveJpegIsRefused() throws IOException {
        byte[] jpeg = progressive(64, 48);
        ImageSize.Jpeg j = ImageSize.jpegStructure(jpeg).orElseThrow();
        assertFalse(j.baseline());
        assertTrue(j.scans() > 1, "progressive JPEGs have several scans: " + j.scans());
        assertFalse(ImageSize.acceptableReceivedPhoto(jpeg));
        assertFalse(ImageSize.acceptableReceivedPhoto(synthetic(0xC2, 1)), "SOF2 even with one scan");
        assertFalse(ImageSize.acceptableReceivedPhoto(synthetic(0xC3, 1)), "lossless");
        assertFalse(ImageSize.acceptableReceivedPhoto(synthetic(0xC9, 1)), "arithmetic");
    }

    @Test void manyScansAreRefused() {
        assertEquals(5, ImageSize.jpegStructure(synthetic(0xC0, 5)).orElseThrow().scans());
        assertFalse(ImageSize.acceptableReceivedPhoto(synthetic(0xC0, 5)));
        assertFalse(ImageSize.acceptableReceivedPhoto(synthetic(0xC0, 40_000)));
        assertFalse(ImageSize.acceptableReceivedPhoto(synthetic(0xC0, 0)), "no scan at all");
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.writeBytes(p);
        return out.toByteArray();
    }

    private static byte[] withoutSoi(byte[] jpeg) {
        return Arrays.copyOfRange(jpeg, 2, jpeg.length);
    }

    private static byte[] segment(int marker, byte[] payload) {
        int length = payload.length + 2;
        return concat(new byte[] {(byte) 0xFF, (byte) marker, (byte) (length >> 8), (byte) length}, payload);
    }

    @Test void aSecondFrameHeaderLaterInTheFileIsRefused() {
        byte[] baseline = synthetic(0xC0, 1);
        byte[] beforeEoi = Arrays.copyOf(baseline, baseline.length - 2);
        byte[] sof2 = {(byte) 0xFF, (byte) 0xC2, 0, 11, 8, 0, 48, 0, 64, 1, 1, 0x11, 0};
        byte[] scan = {(byte) 0xFF, (byte) 0xDA, 0, 8, 1, 1, 0, 0, 63, 0, 0x12, 0x34};
        byte[] twoFrames = concat(beforeEoi, sof2, scan, new byte[] {(byte) 0xFF, (byte) 0xD9});
        assertEquals(Optional.empty(), ImageSize.jpegStructure(twoFrames), "one frame only");
        assertFalse(ImageSize.acceptableReceivedPhoto(twoFrames));
    }

    @Test void markerBytesInsideAnApp1PayloadAreSkippedWithIt() throws IOException {
        byte[] fake = {'E', 'x', 'i', 'f', 0, 0, (byte) 0xFF, (byte) 0xC2, 0, 11, 8, 0x7F, 0x7F, 0x7F, 0x7F, 1, 1,
                0x11, 0, (byte) 0xFF, (byte) 0xDA, 0, 8, 1, 1, 0, 0, 63, 0};
        byte[] jpeg = encode("jpg", 64, 48);
        byte[] withApp1 = concat(new byte[] {(byte) 0xFF, (byte) 0xD8}, segment(0xE1, fake), withoutSoi(jpeg));
        ImageSize.Jpeg j = ImageSize.jpegStructure(withApp1).orElseThrow();
        assertEquals(new ImageSize(64, 48), j.size());
        assertTrue(j.baseline());
        assertEquals(1, j.scans());
        assertTrue(ImageSize.acceptableReceivedPhoto(withApp1), "otherwise valid: accepted as baseline");
    }

    @Test void onlyTheFirstImageCountsAnythingAfterItsEoiIsIgnored() throws IOException {
        byte[] first = encode("jpg", 64, 48);
        byte[] trailing = progressive(64, 48);
        byte[] both = concat(first, trailing);
        ImageSize.Jpeg j = ImageSize.jpegStructure(both).orElseThrow();
        assertTrue(j.baseline());
        assertEquals(1, j.scans(), "the trailing image's scans are not counted");
        assertTrue(ImageSize.acceptableReceivedPhoto(both));

        assertFalse(ImageSize.acceptableReceivedPhoto(concat(trailing, first)));
    }

    @Test void aTablesOnlyFirstImageIsRefused() throws IOException {
        byte[] dqt = new byte[65];
        byte[] tablesOnly = concat(new byte[] {(byte) 0xFF, (byte) 0xD8}, segment(0xDB, dqt),
                new byte[] {(byte) 0xFF, (byte) 0xD9});
        byte[] followed = concat(tablesOnly, encode("jpg", 64, 48));
        assertEquals(Optional.empty(), ImageSize.jpegStructure(tablesOnly));
        assertEquals(Optional.empty(), ImageSize.jpegStructure(followed), "no frame before the first EOI");
        assertFalse(ImageSize.acceptableReceivedPhoto(followed));
    }

    @Test void structureWalkNeverThrowsOrLoops() throws IOException {
        byte[] jpeg = encode("jpg", 64, 48);
        for (int n = 0; n <= jpeg.length; n++) {
            ImageSize.jpegStructure(Arrays.copyOf(jpeg, n));
            ImageSize.acceptableReceivedPhoto(Arrays.copyOf(jpeg, n));
        }
        byte[] fills = new byte[200_000];
        Arrays.fill(fills, (byte) 0xFF);
        fills[1] = (byte) 0xD8;
        assertEquals(Optional.empty(), ImageSize.jpegStructure(fills));
        byte[] scanToTheEnd = synthetic(0xC0, 1);
        scanToTheEnd = Arrays.copyOf(scanToTheEnd, scanToTheEnd.length - 2);
        assertEquals(1, ImageSize.jpegStructure(scanToTheEnd).orElseThrow().scans());
        Random r = new Random(11);
        for (int i = 0; i < 5000; i++) {
            byte[] junk = new byte[r.nextInt(200)];
            r.nextBytes(junk);
            if (junk.length > 2) {
                junk[0] = (byte) 0xFF;
                junk[1] = (byte) 0xD8;
            }
            ImageSize.jpegStructure(junk);
        }
        assertFalse(ImageSize.acceptableReceivedPhoto(null));
        assertFalse(ImageSize.acceptableReceivedPhoto(encode("png", 8, 8)));
    }

    @Test void readsAFileOrGivesNothing() throws IOException {
        Path f = dir.resolve("a.jpg");
        Files.write(f, encode("jpg", 30, 20));
        assertEquals(Optional.of(new ImageSize(30, 20)), ImageSize.read(f));
        assertEquals(Optional.empty(), ImageSize.read(dir.resolve("missing.jpg")));
    }
}
