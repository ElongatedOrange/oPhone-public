package com.elongatedorange.ophone.core.ui;

public final class CoverCrop {
    private CoverCrop() {}

    public record UvRect(float u0, float v0, float u1, float v1) {
        public static final UvRect FULL = new UvRect(0, 0, 1, 1);
    }

    public static UvRect cover(float boxW, float boxH, float imageW, float imageH) {
        if (!(boxW > 0 && boxH > 0 && imageW > 0 && imageH > 0)
                || Float.isInfinite(boxW) || Float.isInfinite(boxH)
                || Float.isInfinite(imageW) || Float.isInfinite(imageH)) {
            return UvRect.FULL;
        }
        float boxAspect = boxW / boxH;
        float imageAspect = imageW / imageH;
        if (imageAspect > boxAspect) {
            float keep = boxAspect / imageAspect;
            float cut = (1 - keep) / 2;
            return new UvRect(cut, 0, 1 - cut, 1);
        }
        if (imageAspect < boxAspect) {
            float keep = imageAspect / boxAspect;
            float cut = (1 - keep) / 2;
            return new UvRect(0, cut, 1, 1 - cut);
        }
        return UvRect.FULL;
    }
}
