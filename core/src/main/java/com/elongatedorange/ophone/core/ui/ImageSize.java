package com.elongatedorange.ophone.core.ui;

import com.elongatedorange.ophone.protocol.Limits;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

public record ImageSize(int width, int height) {
    public static final int MAX_SCANS = 4;

    public record Jpeg(ImageSize size, boolean baseline, int scans) {}

    public static boolean acceptableReceivedPhoto(byte[] b) {
        if (b == null || b.length > Limits.PHOTO_MAX_BYTES) return false;
        Optional<Jpeg> j = jpegStructure(b);
        return j.isPresent() && j.get().baseline() && j.get().scans() >= 1 && j.get().scans() <= MAX_SCANS
                && j.get().size().withinPhotoLimit();
    }

    public static Optional<Jpeg> jpegStructure(byte[] b) {
        try {
            return Optional.ofNullable(walkJpeg(b));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public boolean withinPhotoLimit() {
        return width >= 1 && height >= 1 && width <= Limits.PHOTO_MAX_SIDE && height <= Limits.PHOTO_MAX_SIDE;
    }

    public static Optional<ImageSize> of(byte[] b) {
        try {
            ImageSize s = isPng(b) ? png(b) : jpeg(b);
            return s != null && s.width > 0 && s.height > 0 ? Optional.of(s) : Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public static Optional<ImageSize> read(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return of(in.readNBytes(Limits.PHOTO_MAX_BYTES));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private static boolean isPng(byte[] b) {
        if (b.length < PNG_MAGIC.length) return false;
        for (int i = 0; i < PNG_MAGIC.length; i++) {
            if (b[i] != PNG_MAGIC[i]) return false;
        }
        return true;
    }

    private static ImageSize png(byte[] b) {
        if (b.length < 24 || b[12] != 'I' || b[13] != 'H' || b[14] != 'D' || b[15] != 'R') return null;
        int w = u32(b, 16), h = u32(b, 20);
        return w > 0 && h > 0 ? new ImageSize(w, h) : null;
    }

    private static ImageSize jpeg(byte[] b) {
        if (b.length < 4 || u8(b, 0) != 0xFF || u8(b, 1) != 0xD8) return null;
        int i = 2;
        while (i + 2 <= b.length) {
            if (u8(b, i) != 0xFF) return null;
            int marker = u8(b, i + 1);
            if (marker == 0xFF) {
                i++;
                continue;
            }
            i += 2;
            if (standalone(marker)) continue;
            if (marker == 0xD9 || marker == 0xDA) return null;
            if (i + 2 > b.length) return null;
            int length = u16(b, i);
            if (length < 2) return null;
            if (isFrame(marker)) {
                if (length < 7 || i + 7 > b.length) return null;
                return new ImageSize(u16(b, i + 5), u16(b, i + 3));
            }
            i += length;
        }
        return null;
    }

    private static Jpeg walkJpeg(byte[] b) {
        if (b.length < 4 || u8(b, 0) != 0xFF || u8(b, 1) != 0xD8) return null;
        ImageSize size = null;
        boolean baseline = false;
        int scans = 0;
        int i = 2;
        while (i + 2 <= b.length) {
            if (u8(b, i) != 0xFF) return null;
            int marker = u8(b, i + 1);
            if (marker == 0xFF) {
                i++;
                continue;
            }
            i += 2;
            if (standalone(marker)) continue;
            if (marker == 0xD9) break;
            if (i + 2 > b.length) return null;
            int length = u16(b, i);
            if (length < 2 || i + length > b.length) return null;
            if (isFrame(marker)) {
                if (size != null || length < 7) return null;
                size = new ImageSize(u16(b, i + 5), u16(b, i + 3));
                baseline = marker == 0xC0 || marker == 0xC1;
            }
            i += length;
            if (marker == 0xDA) {
                if (size == null) return null;
                scans++;
                i = skipEntropyData(b, i);
            }
        }
        if (size == null || size.width <= 0 || size.height <= 0) return null;
        return new Jpeg(size, baseline, scans);
    }

    private static int skipEntropyData(byte[] b, int i) {
        while (i + 1 < b.length) {
            if (u8(b, i) == 0xFF) {
                int next = u8(b, i + 1);
                if (next != 0x00 && next != 0xFF && !(next >= 0xD0 && next <= 0xD7)) return i;
            }
            i++;
        }
        return b.length;
    }

    private static boolean standalone(int marker) {
        return marker == 0x01 || (marker >= 0xD0 && marker <= 0xD8);
    }

    private static boolean isFrame(int marker) {
        return marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC;
    }

    private static int u8(byte[] b, int i) {
        return b[i] & 0xFF;
    }

    private static int u16(byte[] b, int i) {
        return u8(b, i) << 8 | u8(b, i + 1);
    }

    private static int u32(byte[] b, int i) {
        return u16(b, i) << 16 | u16(b, i + 2);
    }
}
