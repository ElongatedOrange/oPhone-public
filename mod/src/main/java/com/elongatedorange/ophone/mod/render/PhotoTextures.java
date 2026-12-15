package com.elongatedorange.ophone.mod.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.elongatedorange.ophone.core.ui.ImageSize;
import com.elongatedorange.ophone.core.ui.PixelFilter;
import com.elongatedorange.ophone.mod.OPhoneClient;
import com.elongatedorange.ophone.mod.compat.Compat;
import com.elongatedorange.ophone.protocol.Limits;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

public final class PhotoTextures {
    static final int THUMB_W = 270, THUMB_H = 480;
    static final int FULL_W = 720, FULL_H = 1280;
    static final int MESSAGE_W = 400, MESSAGE_H = 600;
    static final int MAX_THUMBS = 30;
    static final int MAX_FULL = 3;
    static final int MAX_MESSAGE = 12;
    static final int OG_PHOTO_SIDE = 1280;
    static final int MAX_OG_THUMBS = 36;
    static final int MAX_OG_PHOTOS = 4;
    static final int MAX_FILTERED_THUMBS = 8;
    static final int MAX_FILTERED_FULL = 2;
    static final int DECODE_QUEUE = 8;
    static final int REMEMBERED_FAILURES = 256;
    private static final Pattern MESSAGE_FILE = Pattern.compile("[a-z0-9-]{1,64}\\.jpg");

    private final Function<String, Optional<Path>> files;
    private final BiFunction<UUID, String, Optional<Path>> messageFiles;
    private final Function<String, Optional<Path>> ogThumbFiles;
    private final Function<String, Optional<Path>> ogPhotoFiles;
    private final Map<String, Entry> ogThumbs = new LinkedHashMap<>(32, 0.75f, true);
    private final Map<String, Entry> ogPhotos = new LinkedHashMap<>(4, 0.75f, true);
    private final Map<String, Entry> thumbs = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<String, Entry> full = new LinkedHashMap<>(4, 0.75f, true);
    private final Map<String, Entry> messages = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<String, Entry> filteredThumbs = new LinkedHashMap<>(8, 0.75f, true);
    private final Map<String, Entry> filteredFull = new LinkedHashMap<>(4, 0.75f, true);
    private final Set<String> failures = new LinkedHashSet<>();
    private final ThreadPoolExecutor messageDecoder = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(DECODE_QUEUE), task -> {
                Thread t = new Thread(task, "oPhone message photo decoder");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            }, new ThreadPoolExecutor.AbortPolicy());

    public PhotoTextures(Function<String, Optional<Path>> files,
                         BiFunction<UUID, String, Optional<Path>> messageFiles,
                         Function<String, Optional<Path>> ogThumbFiles,
                         Function<String, Optional<Path>> ogPhotoFiles) {
        this.files = files;
        this.messageFiles = messageFiles;
        this.ogThumbFiles = ogThumbFiles;
        this.ogPhotoFiles = ogPhotoFiles;
    }

    public @Nullable GpuTextureView view(String id, float widthPx, float heightPx) {
        if (widthPx > THUMB_W || heightPx > THUMB_H) {
            GpuTextureView large = lookup(full, id, () -> files.apply(id), false, FULL_W, FULL_H, null);
            if (large != null) return large;
        }
        return lookup(thumbs, id, () -> files.apply(id), false, THUMB_W, THUMB_H, null);
    }

    public @Nullable GpuTextureView viewFiltered(String id, @Nullable PixelFilter filter, float widthPx,
                                                 float heightPx) {
        if (filter == null) return view(id, widthPx, heightPx);
        String key = filteredKey(id) + filter;
        if (widthPx > THUMB_W || heightPx > THUMB_H) {
            GpuTextureView large = lookup(filteredFull, key, () -> files.apply(id), false, FULL_W, FULL_H, filter);
            if (large != null) return large;
        }
        return lookup(filteredThumbs, key, () -> files.apply(id), false, THUMB_W, THUMB_H, filter);
    }

    private static String filteredKey(String id) {
        return id + "/";
    }

    public @Nullable GpuTextureView viewMessagePhoto(UUID peer, String file) {
        return lookup(messages, messageKey(peer, file), () -> messageFile(peer, file), true, MESSAGE_W, MESSAGE_H,
                null);
    }

    public boolean messagePhotoFailed(UUID peer, String file) {
        return failures.contains(failureKey(messages, messageKey(peer, file)));
    }

    public @Nullable GpuTextureView viewOgThumb(String postId) {
        return lookup(ogThumbs, postId, () -> ogThumbFiles.apply(postId), true, THUMB_W, THUMB_H, null);
    }

    public boolean ogThumbFailed(String postId) {
        return failures.contains(failureKey(ogThumbs, postId));
    }

    public void retryOgThumb(String postId) {
        failures.remove(failureKey(ogThumbs, postId));
    }

    public @Nullable GpuTextureView viewOgPhoto(String postId) {
        return lookup(ogPhotos, postId, () -> ogPhotoFiles.apply(postId), true, OG_PHOTO_SIDE, OG_PHOTO_SIDE, null);
    }

    public boolean ogPhotoFailed(String postId) {
        return failures.contains(failureKey(ogPhotos, postId));
    }

    public void retryOgPhoto(String postId) {
        failures.remove(failureKey(ogPhotos, postId));
    }

    private String failureKey(Map<String, Entry> cache, String key) {
        return (cache == thumbs ? "thumb:" : cache == full ? "full:" : cache == ogThumbs ? "og-thumb:"
                : cache == ogPhotos ? "og-photo:" : cache == filteredThumbs ? "filtered-thumb:"
                : cache == filteredFull ? "filtered-full:" : "message:") + key;
    }

    private int capacity(Map<String, Entry> cache) {
        return cache == thumbs ? MAX_THUMBS : cache == full ? MAX_FULL : cache == ogThumbs ? MAX_OG_THUMBS
                : cache == ogPhotos ? MAX_OG_PHOTOS : cache == filteredThumbs ? MAX_FILTERED_THUMBS
                : cache == filteredFull ? MAX_FILTERED_FULL : MAX_MESSAGE;
    }

    private void failed(Map<String, Entry> cache, String key) {
        cache.remove(key);
        failures.add(failureKey(cache, key));
        Iterator<String> oldest = failures.iterator();
        while (failures.size() > REMEMBERED_FAILURES && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }

    private static String messageKey(UUID peer, String file) {
        return peer + "/" + file;
    }

    private Optional<Path> messageFile(UUID peer, String file) {
        if (peer == null || file == null || !MESSAGE_FILE.matcher(file).matches()) return Optional.empty();
        return messageFiles.apply(peer, file).filter(p -> p.getFileName() != null
                && p.getFileName().toString().equals(file)
                && p.getParent() != null && p.getParent().getFileName() != null
                && p.getParent().getFileName().toString().equals(peer.toString()));
    }

    private @Nullable GpuTextureView lookup(Map<String, Entry> cache, String key, PathSource file, boolean untrusted,
                                            int maxW, int maxH, @Nullable PixelFilter filter) {
        Entry e = cache.get(key);
        if (e == null) {
            if (failures.contains(failureKey(cache, key))) return null;
            e = new Entry();
            cache.put(key, e);
            load(cache, key, e, file, untrusted, maxW, maxH, filter);
        }
        return e.texture == null ? null : e.texture.getTextureView();
    }

    private interface PathSource { Optional<Path> get(); }

    private void load(Map<String, Entry> cache, String key, Entry entry, PathSource file, boolean untrusted,
                      int maxW, int maxH, @Nullable PixelFilter filter) {
        Optional<Path> found;
        try {
            found = file.get();
        } catch (RuntimeException e) {
            found = Optional.empty();
        }
        if (found.isEmpty()) {
            failed(cache, key);
            return;
        }
        Path path = found.get();
        int max = capacity(cache);
        if (untrusted && messageDecoder.getQueue().remainingCapacity() == 0) {
            cache.remove(key);
            return;
        }
        CompletableFuture<@Nullable NativeImage> decoding;
        try {
            decoding = untrusted
                    ? CompletableFuture.supplyAsync(() -> decodeUntrusted(path, maxW, maxH), messageDecoder)
                    : CompletableFuture.supplyAsync(() -> filtered(decode(path, maxW, maxH), filter),
                            Util.backgroundExecutor());
        } catch (RejectedExecutionException e) {
            cache.remove(key);
            return;
        }
        decoding.whenComplete((image, error) -> Minecraft.getInstance().schedule(() -> {
            if (error != null) {
                OPhoneClient.LOGGER.warn("oPhone: could not load photo {}", key, error);
            }
            finish(cache, key, entry, image, max);
        }));
    }

    private static @Nullable NativeImage decode(Path path, int maxW, int maxH) {
        try {
            return scaleToFit(NativeImage.read(Files.readAllBytes(path)), maxW, maxH);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static @Nullable NativeImage filtered(@Nullable NativeImage image, @Nullable PixelFilter filter) {
        if (image == null || filter == null) return image;
        try {
            java.nio.ByteBuffer bytes = Compat.pixelBytes(image);
            int pixels = image.getWidth() * image.getHeight();
            for (int i = 0, p = 0; i < pixels; i++, p += 4) {
                int rgb = filter.apply((bytes.get(p) & 0xFF) << 16 | (bytes.get(p + 1) & 0xFF) << 8
                        | bytes.get(p + 2) & 0xFF);
                bytes.put(p, (byte) (rgb >> 16));
                bytes.put(p + 1, (byte) (rgb >> 8));
                bytes.put(p + 2, (byte) rgb);
            }
            return image;
        } catch (RuntimeException e) {
            image.close();
            return null;
        }
    }

    static @Nullable NativeImage decodeUntrusted(Path path, int maxW, int maxH) {
        try {
            if (Files.size(path) > Limits.PHOTO_MAX_BYTES) return null;
            byte[] bytes = Files.readAllBytes(path);
            if (bytes.length < 3 || bytes.length > Limits.PHOTO_MAX_BYTES
                    || (bytes[0] & 0xFF) != 0xFF || (bytes[1] & 0xFF) != 0xD8 || (bytes[2] & 0xFF) != 0xFF) {
                return null;
            }
            if (!ImageSize.acceptableReceivedPhoto(bytes)) return null;
            ImageSize declared = ImageSize.jpegStructure(bytes).orElseThrow().size();
            BufferedImage img = readJpeg(bytes, declared);
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            NativeImage source = new NativeImage(w, h, false);
            try {
                int[] row = new int[w];
                for (int y = 0; y < h; y++) {
                    img.getRGB(0, y, w, 1, row, 0, w);
                    for (int x = 0; x < w; x++) source.setPixel(x, y, row[x] | 0xFF000000);
                }
            } catch (RuntimeException e) {
                source.close();
                throw e;
            }
            return scaleToFit(source, maxW, maxH);
        } catch (Exception | LinkageError | OutOfMemoryError e) {
            return null;
        }
    }

    private static @Nullable BufferedImage readJpeg(byte[] bytes, ImageSize declared) throws IOException {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("jpeg");
        if (!readers.hasNext()) return null;
        ImageReader reader = readers.next();
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(in, true, true);
            if (reader.getWidth(0) != declared.width() || reader.getHeight(0) != declared.height()) return null;
            BufferedImage img = reader.read(0);
            return img.getWidth() == declared.width() && img.getHeight() == declared.height() ? img : null;
        } finally {
            reader.dispose();
        }
    }

    private static NativeImage scaleToFit(NativeImage source, int maxW, int maxH) {
        float scale = Math.min(1f, Math.min((float) maxW / source.getWidth(), (float) maxH / source.getHeight()));
        if (scale >= 1f) return source;
        int w = Math.max(1, Math.round(source.getWidth() * scale));
        int h = Math.max(1, Math.round(source.getHeight() * scale));
        NativeImage scaled = new NativeImage(w, h, false);
        try (source) {
            source.resizeSubRectTo(0, 0, source.getWidth(), source.getHeight(), scaled);
        } catch (RuntimeException e) {
            scaled.close();
            throw e;
        }
        return scaled;
    }

    private void finish(Map<String, Entry> cache, String key, Entry entry, @Nullable NativeImage image, int max) {
        if (cache.get(key) != entry) {
            if (image != null) image.close();
            return;
        }
        if (image == null) {
            failed(cache, key);
            return;
        }
        try {
            entry.texture = new DynamicTexture(() -> "oPhone photo " + key, image);
        } catch (RuntimeException e) {
            image.close();
            failed(cache, key);
            OPhoneClient.LOGGER.warn("oPhone: could not upload photo {}", key, e);
            return;
        }
        Iterator<Map.Entry<String, Entry>> it = cache.entrySet().iterator();
        while (cache.size() > max && it.hasNext()) {
            Entry eldest = it.next().getValue();
            if (eldest == entry || eldest.texture == null) continue;
            eldest.close();
            it.remove();
        }
    }

    public void release(String id) {
        failures.remove(failureKey(thumbs, id));
        failures.remove(failureKey(full, id));
        Entry t = thumbs.remove(id);
        if (t != null) t.close();
        Entry f = full.remove(id);
        if (f != null) f.close();
        for (Map<String, Entry> cache : List.of(filteredThumbs, filteredFull)) {
            Iterator<Map.Entry<String, Entry>> it = cache.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Entry> each = it.next();
                if (!each.getKey().startsWith(filteredKey(id))) continue;
                failures.remove(failureKey(cache, each.getKey()));
                each.getValue().close();
                it.remove();
            }
        }
        failures.removeIf(key -> key.startsWith("filtered-thumb:" + filteredKey(id))
                || key.startsWith("filtered-full:" + filteredKey(id)));
    }

    public void close() {
        messageDecoder.shutdownNow();
        for (Map<String, Entry> cache : List.of(thumbs, full, messages, ogThumbs, ogPhotos, filteredThumbs,
                filteredFull)) {
            cache.values().forEach(Entry::close);
            cache.clear();
        }
    }

    private static final class Entry {
        @Nullable DynamicTexture texture;

        void close() {
            if (texture != null) texture.close();
            texture = null;
        }
    }
}
