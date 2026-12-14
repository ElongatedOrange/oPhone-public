package com.elongatedorange.ophone.media;

import dev.onvoid.webrtc.media.FourCC;
import dev.onvoid.webrtc.media.video.NativeI420Buffer;
import dev.onvoid.webrtc.media.video.VideoBufferConverter;
import dev.onvoid.webrtc.media.video.VideoFrameBuffer;
import java.nio.ByteBuffer;

final class FrameConverter {
    private static final FourCC RGBA_BYTES = FourCC.ABGR;

    private FrameConverter() {}

    static NativeI420Buffer toI420(ByteBuffer rgba, int width, int height, int outWidth, int outHeight)
            throws Exception {
        if (width <= 0 || height <= 0 || outWidth <= 0 || outHeight <= 0) {
            throw new IllegalArgumentException("bad size " + width + "x" + height + " -> " + outWidth + "x" + outHeight);
        }
        long bytes = (long) width * height * 4;
        if (bytes > rgba.remaining()) {
            throw new IllegalArgumentException(rgba.remaining() + " bytes for a " + width + "x" + height + " frame");
        }
        ByteBuffer src = rgba.slice(rgba.position(), (int) bytes);
        NativeI420Buffer full = NativeI420Buffer.allocate(width, height);
        try {
            VideoBufferConverter.convertToI420(src, full, RGBA_BYTES);
            if (width == outWidth && height == outHeight) {
                NativeI420Buffer out = full;
                full = null;
                return out;
            }
            int cropW = width;
            int cropH = height;
            if ((long) width * outHeight > (long) height * outWidth) {
                cropW = (int) Math.max(1, (long) height * outWidth / outHeight);
            } else {
                cropH = (int) Math.max(1, (long) width * outHeight / outWidth);
            }
            int x = ((width - cropW) / 2) & ~1;
            int y = ((height - cropH) / 2) & ~1;
            return (NativeI420Buffer) full.cropAndScale(x, y, cropW, cropH, outWidth, outHeight);
        } finally {
            if (full != null) {
                full.release();
            }
        }
    }

    static void toRgba(VideoFrameBuffer src, ByteBuffer dst) throws Exception {
        long bytes = (long) src.getWidth() * src.getHeight() * 4;
        if (bytes > dst.remaining()) {
            throw new IllegalArgumentException(dst.remaining() + " bytes for a " + src.getWidth() + "x"
                    + src.getHeight() + " frame");
        }
        VideoBufferConverter.convertFromI420(src, dst, RGBA_BYTES);
    }
}
