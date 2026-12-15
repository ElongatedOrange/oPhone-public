package com.elongatedorange.ophone.core.data;

import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class ClipFile {
    public static final String EXTENSION = ".avi";
    public static final int MAX_FRAME_BYTES = 4 << 20;
    public static final int MAX_FRAMES = 20_000;

    public static final int SOUND_RATE = 24_000;
    static final int MOVI_AT = 320, FIRST_FRAME_AT = 324;
    private static final int HEADER_LIST_SIZE = 292, STREAM_LIST_SIZE = 116, SOUND_LIST_SIZE = 92;
    private static final int SOUND_CHUNK_SAMPLES = SOUND_RATE / 2;
    private static final int RIFF = 0x46464952, LIST = 0x5453494C, MOVI = 0x69766F6D, IDX1 = 0x31786469;
    private static final int VIDEO_CHUNK = 0x63643030, SOUND_CHUNK = 0x62773130;
    private static final int HAS_INDEX = 0x10, KEY_FRAME = 0x10;

    private ClipFile() {
    }

    private static byte[] tag(String fourCc) {
        return fourCc.getBytes(StandardCharsets.US_ASCII);
    }

    public static final class Writer implements Closeable {
        private final RandomAccessFile file;
        private final int width, height;
        private final List<long[]> index = new ArrayList<>();
        private final List<long[]> soundIndex = new ArrayList<>();
        private int soundSamples;
        private long at = FIRST_FRAME_AT;
        private int largest;
        private boolean finished;

        public Writer(Path path, int width, int height) throws IOException {
            if (width <= 0 || height <= 0) throw new IOException("bad clip size " + width + "x" + height);
            this.width = width;
            this.height = height;
            this.file = new RandomAccessFile(path.toFile(), "rw");
            try {
                file.setLength(0);
                file.write(header(0, 1));
            } catch (IOException | RuntimeException e) {
                file.close();
                throw e;
            }
        }

        public int frames() {
            return index.size();
        }

        public void add(byte[] jpeg) throws IOException {
            if (finished) throw new IOException("clip already finished");
            if (jpeg.length == 0 || jpeg.length > MAX_FRAME_BYTES) throw new IOException("bad frame size");
            if (index.size() >= MAX_FRAMES) throw new IOException("clip is full");
            ByteBuffer head = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
            head.put(tag("00dc")).putInt(jpeg.length);
            file.seek(at);
            file.write(head.array());
            file.write(jpeg);
            if ((jpeg.length & 1) == 1) file.write(0);
            index.add(new long[] {at - MOVI_AT, jpeg.length});
            largest = Math.max(largest, jpeg.length);
            at += 8 + jpeg.length + (jpeg.length & 1);
        }

        public void finish(long durationMillis) throws IOException {
            finish(durationMillis, new short[0]);
        }

        public void finish(long durationMillis, short[] sound) throws IOException {
            if (finished) return;
            if (index.isEmpty()) throw new IOException("clip has no frames");
            finished = true;
            for (int from = 0; from < sound.length; from += SOUND_CHUNK_SAMPLES) {
                int count = Math.min(SOUND_CHUNK_SAMPLES, sound.length - from);
                ByteBuffer chunk = ByteBuffer.allocate(8 + count * 2).order(ByteOrder.LITTLE_ENDIAN);
                chunk.put(tag("01wb")).putInt(count * 2);
                chunk.asShortBuffer().put(sound, from, count);
                file.seek(at);
                file.write(chunk.array());
                soundIndex.add(new long[] {at - MOVI_AT, count * 2L});
                at += 8 + count * 2L;
            }
            soundSamples = sound.length;
            int entries = index.size() + soundIndex.size();
            ByteBuffer idx = ByteBuffer.allocate(8 + 16 * entries).order(ByteOrder.LITTLE_ENDIAN);
            idx.put(tag("idx1")).putInt(16 * entries);
            for (long[] entry : index) {
                idx.put(tag("00dc")).putInt(KEY_FRAME).putInt((int) entry[0]).putInt((int) entry[1]);
            }
            for (long[] entry : soundIndex) {
                idx.put(tag("01wb")).putInt(KEY_FRAME).putInt((int) entry[0]).putInt((int) entry[1]);
            }
            file.seek(at);
            file.write(idx.array());
            file.seek(0);
            file.write(header(index.size(), Math.max(1, durationMillis)));
            file.getFD().sync();
            file.close();
        }

        private byte[] header(int frames, long durationMillis) {
            long end = at + (frames == 0 ? 0 : 8 + 16L * (frames + soundIndex.size()));
            int micros = frames == 0 ? 50_000 : (int) Math.max(1, durationMillis * 1000 / frames);
            ByteBuffer b = ByteBuffer.allocate(FIRST_FRAME_AT).order(ByteOrder.LITTLE_ENDIAN);
            b.put(tag("RIFF")).putInt((int) (end - 8)).put(tag("AVI "));
            b.put(tag("LIST")).putInt(HEADER_LIST_SIZE).put(tag("hdrl"));
            b.put(tag("avih")).putInt(56);
            b.putInt(micros).putInt((int) Math.min(Integer.MAX_VALUE, (long) largest * 1_000_000 / micros)).putInt(0)
                    .putInt(HAS_INDEX).putInt(frames).putInt(0).putInt(2).putInt(largest).putInt(width).putInt(height);
            b.putInt(0).putInt(0).putInt(0).putInt(0);
            b.put(tag("LIST")).putInt(STREAM_LIST_SIZE).put(tag("strl"));
            b.put(tag("strh")).putInt(56);
            b.put(tag("vids")).put(tag("MJPG")).putInt(0).putInt(0).putInt(0);
            b.putInt((int) Math.min(Integer.MAX_VALUE, Math.max(1, durationMillis)))
                    .putInt(Math.max(1, frames) * 1000).putInt(0).putInt(frames).putInt(largest).putInt(-1).putInt(0);
            b.putShort((short) 0).putShort((short) 0).putShort((short) width).putShort((short) height);
            b.put(tag("strf")).putInt(40);
            b.putInt(40).putInt(width).putInt(height).putShort((short) 1).putShort((short) 24).put(tag("MJPG"))
                    .putInt(width * height * 3).putInt(0).putInt(0).putInt(0).putInt(0);
            b.put(tag("LIST")).putInt(SOUND_LIST_SIZE).put(tag("strl"));
            b.put(tag("strh")).putInt(56);
            b.put(tag("auds")).putInt(0).putInt(0).putInt(0).putInt(0);
            b.putInt(2).putInt(SOUND_RATE * 2).putInt(0).putInt(soundSamples).putInt(SOUND_CHUNK_SAMPLES * 2)
                    .putInt(-1).putInt(2);
            b.putShort((short) 0).putShort((short) 0).putShort((short) 0).putShort((short) 0);
            b.put(tag("strf")).putInt(16);
            b.putShort((short) 1).putShort((short) 1).putInt(SOUND_RATE).putInt(SOUND_RATE * 2).putShort((short) 2)
                    .putShort((short) 16);
            b.put(tag("LIST")).putInt((int) (at - MOVI_AT)).put(tag("movi"));
            return b.array();
        }

        @Override
        public void close() throws IOException {
            finished = true;
            file.close();
        }
    }

    public static final class Reader implements Closeable {
        private final RandomAccessFile file;
        private final long[] offsets;
        private final int[] sizes;
        private final long[] soundOffsets;
        private final int[] soundSizes;
        private final int microsPerFrame;

        private Reader(RandomAccessFile file, long[] offsets, int[] sizes, long[] soundOffsets, int[] soundSizes,
                       int microsPerFrame) {
            this.file = file;
            this.offsets = offsets;
            this.sizes = sizes;
            this.soundOffsets = soundOffsets;
            this.soundSizes = soundSizes;
            this.microsPerFrame = microsPerFrame;
        }

        public static Reader open(Path path) throws IOException {
            RandomAccessFile file = new RandomAccessFile(path.toFile(), "r");
            try {
                long length = file.length();
                byte[] start = new byte[36];
                file.readFully(start);
                ByteBuffer first = ByteBuffer.wrap(start).order(ByteOrder.LITTLE_ENDIAN);
                if (first.getInt(0) != RIFF) throw new IOException("not a clip");
                int micros = Math.max(1, first.getInt(32));
                long moviAt = -1, indexAt = -1;
                long at = 12;
                byte[] head = new byte[12];
                for (int guard = 0; guard < 64 && at + 12 <= length; guard++) {
                    file.seek(at);
                    file.readFully(head);
                    ByteBuffer h = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
                    long size = Integer.toUnsignedLong(h.getInt(4));
                    if (h.getInt(0) == LIST && h.getInt(8) == MOVI) {
                        moviAt = at + 8;
                        indexAt = moviAt + size;
                        break;
                    }
                    at += 8 + size + (size & 1);
                }
                if (moviAt < 0 || indexAt + 8 > length) throw new IOException("clip index missing");
                byte[] indexHead = new byte[8];
                file.seek(indexAt);
                file.readFully(indexHead);
                ByteBuffer ih = ByteBuffer.wrap(indexHead).order(ByteOrder.LITTLE_ENDIAN);
                long bytes = Integer.toUnsignedLong(ih.getInt(4));
                if (ih.getInt(0) != IDX1 || bytes % 16 != 0 || bytes / 16 > MAX_FRAMES + 4096
                        || indexAt + 8 + bytes > length) {
                    throw new IOException("clip index damaged");
                }
                int count = (int) (bytes / 16);
                byte[] raw = new byte[count * 16];
                file.readFully(raw);
                ByteBuffer entries = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
                long[] offsets = new long[count], soundOffsets = new long[count];
                int[] sizes = new int[count], soundSizes = new int[count];
                int frames = 0, sounds = 0;
                for (int i = 0; i < count; i++) {
                    int kind = entries.getInt(i * 16);
                    long offset = moviAt + Integer.toUnsignedLong(entries.getInt(i * 16 + 8)) + 8;
                    long size = Integer.toUnsignedLong(entries.getInt(i * 16 + 12));
                    if (size == 0 || size > MAX_FRAME_BYTES || offset < moviAt + 4 || offset + size > indexAt) {
                        throw new IOException("clip frame out of range");
                    }
                    if (kind == VIDEO_CHUNK) {
                        offsets[frames] = offset;
                        sizes[frames++] = (int) size;
                    } else if (kind == SOUND_CHUNK) {
                        soundOffsets[sounds] = offset;
                        soundSizes[sounds++] = (int) size;
                    }
                }
                if (frames > MAX_FRAMES) throw new IOException("clip too long");
                return new Reader(file, java.util.Arrays.copyOf(offsets, frames), java.util.Arrays.copyOf(sizes, frames),
                        java.util.Arrays.copyOf(soundOffsets, sounds), java.util.Arrays.copyOf(soundSizes, sounds),
                        micros);
            } catch (IOException | RuntimeException e) {
                file.close();
                throw e;
            }
        }

        public int frames() {
            return offsets.length;
        }

        public int microsPerFrame() {
            return microsPerFrame;
        }

        public int frameBytes(int i) throws IOException {
            if (i < 0 || i >= sizes.length) throw new IOException("no frame " + i);
            return sizes[i];
        }

        public synchronized byte[] frame(int i) throws IOException {
            if (i < 0 || i >= offsets.length) throw new IOException("no frame " + i);
            byte[] jpeg = new byte[sizes[i]];
            file.seek(offsets[i]);
            file.readFully(jpeg);
            return jpeg;
        }

        public synchronized short[] sound() throws IOException {
            long total = 0;
            for (int size : soundSizes) total += size / 2;
            if (total > 20L * 60 * SOUND_RATE) throw new IOException("clip sound too long");
            short[] pcm = new short[(int) total];
            int at = 0;
            for (int i = 0; i < soundOffsets.length; i++) {
                byte[] raw = new byte[soundSizes[i] & ~1];
                file.seek(soundOffsets[i]);
                file.readFully(raw);
                ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm, at, raw.length / 2);
                at += raw.length / 2;
            }
            return pcm;
        }

        @Override
        public synchronized void close() throws IOException {
            file.close();
        }
    }
}
