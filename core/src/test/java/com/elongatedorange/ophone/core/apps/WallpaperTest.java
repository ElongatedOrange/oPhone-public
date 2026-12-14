package com.elongatedorange.ophone.core.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.os.PhoneOS;
import com.elongatedorange.ophone.core.testing.FakePhoneContext;
import com.elongatedorange.ophone.core.testing.RecordingCanvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WallpaperTest {
    private static final String ID = "0123456789abcdef";
    private static final ImageRef DEFAULT = new ImageRef.Builtin("dusk");

    @TempDir Path dir;

    @Test
    void photoAndBuiltinWallpapersResolve() {
        assertEquals(new ImageRef.Photo(ID), LockScreen.wallpaperRef("photo:" + ID));
        assertEquals(new ImageRef.Builtin("meadow"), LockScreen.wallpaperRef("builtin:meadow"));
    }

    @Test
    void malformedWallpaperFallsBackToDefault() {
        for (String bad : List.of("", "nonsense", "photo:", "photo:../../secret", "photo:0123456789ABCDEF",
                "photo:0123", "builtin:")) {
            assertEquals(DEFAULT, LockScreen.wallpaperRef(bad), bad);
        }
    }

    @Test
    void lockAndHomeScreensDrawThePhotoWallpaper() {
        FakePhoneContext ctx = new FakePhoneContext(dir);
        ctx.settings = ctx.settings.withWallpaper("photo:" + ID);
        PhoneOS os = new PhoneOS(ctx, List.of());
        String expected = "image(Photo[id=" + ID + "], 0.0, 0.0, 360.0, 780.0, 0.0)";

        RecordingCanvas lock = new RecordingCanvas();
        os.draw(lock, 0f);
        assertTrue(os.locked());
        assertEquals(expected, lock.calls().get(0));

        os.tap(180, 400);
        RecordingCanvas home = new RecordingCanvas();
        os.draw(home, 0f);
        assertEquals(expected, home.calls().get(0));
    }
}
