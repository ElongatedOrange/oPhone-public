package com.elongatedorange.ophone.core.os;

import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.protocol.AppCategory;
import java.util.Set;

public interface App {
    String id();

    String title();

    ImageRef icon();

    default void onOpen(PhoneContext ctx) {}

    default void onClose() {}

    default void onPause() {}

    default void onResume() {}

    default void tick() {}

    void draw(Canvas c, float partialTick);

    default boolean onTap(float x, float y) { return false; }

    default boolean onAltTap(float x, float y) { return false; }

    default boolean onScroll(float x, float y, float amount) { return false; }

    default void onPointer(float x, float y, boolean held) {}

    default boolean onKey(PhoneKey key, boolean down) { return false; }

    default boolean onGameInput(GameInput input, boolean down) { return false; }

    default Set<GameInput> gameInputs() { return GameInput.ALL; }

    default boolean onChar(char c) { return false; }

    default KeyCapture keyCapture() { return KeyCapture.NONE; }

    default boolean onBack() { return false; }

    default void openTarget(String target) {}

    default String folder() { return null; }

    default AppCategory category() { return AppCategory.OTHER; }

    default int screenDepth() { return 0; }
    default int badge() { return 0; }
}
