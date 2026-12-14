package com.elongatedorange.ophone.core.data;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

public final class RollImport {
    private RollImport() {
    }

    public static boolean photo(PhotoIndex photos, Path image) {
        try {
            photos.add(png(Files.readAllBytes(image)), false);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    public static boolean clip(ClipIndex clips, Path video, long nowMillis) {
        if (!clips.available()) {
            return false;
        }
        String id = clips.newId();
        Path file = null, poster = null;
        try (ClipFile.Reader reader = ClipFile.Reader.open(video)) {
            if (reader.frames() == 0) {
                return false;
            }
            byte[] first = reader.frame(0);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(first));
            if (image == null) {
                return false;
            }
            file = clips.fileFor(id);
            poster = clips.posterFor(id);
            Files.copy(video, file);
            Files.write(poster, png(first));
            long millis = Math.max(1, (long) reader.frames() * reader.microsPerFrame() / 1000);
            clips.add(new Clip(id, id + ClipFile.EXTENSION, nowMillis, false, millis, reader.frames(),
                    image.getWidth(), image.getHeight()));
            return true;
        } catch (IOException | RuntimeException e) {
            if (file != null) {
                FileStoreIO.deleteQuietly(file);
            }
            if (poster != null) {
                FileStoreIO.deleteQuietly(poster);
            }
            return false;
        }
    }

    private static byte[] png(byte[] encoded) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(encoded));
        if (image == null) {
            throw new IOException("image unreadable");
        }
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        rgb.getGraphics().drawImage(image, 0, 0, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(rgb, "png", out)) {
            throw new IOException("no PNG writer");
        }
        return out.toByteArray();
    }
}
