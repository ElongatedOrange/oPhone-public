package com.elongatedorange.ophone.core.os;

import com.elongatedorange.ophone.core.input.GameInput;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.protocol.AppCategory;
import java.util.ArrayList;
import java.util.List;

class StubApp implements App {
    final String id;
    final List<String> events = new ArrayList<>();
    boolean consumeBack;
    boolean consumeKeys;
    KeyCapture capture = KeyCapture.NONE;
    AppCategory category = AppCategory.OTHER;
    String folder;
    int badge;

    StubApp(String id) { this.id = id; }

    @Override public String id() { return id; }
    @Override public String title() { return "App " + id; }
    @Override public ImageRef icon() { return new ImageRef.Builtin("icon-" + id); }
    @Override public void onOpen(PhoneContext ctx) { events.add("open"); }
    @Override public void onClose() { events.add("close"); }
    @Override public void onPause() { events.add("pause"); }
    @Override public void onResume() { events.add("resume"); }
    @Override public boolean onScroll(float x, float y, float amount) { events.add("scroll"); return true; }
    @Override public void tick() { events.add("tick"); }
    @Override public void draw(Canvas c, float partialTick) { c.fillRect(0, 0, 1, 1, 0); }
    @Override public boolean onTap(float x, float y) { events.add("tap"); return true; }
    @Override public boolean onKey(PhoneKey key, boolean down) { events.add("key" + key + (down ? "+" : "-")); return consumeKeys; }
    @Override public boolean onGameInput(GameInput input, boolean down) { events.add("game" + input + (down ? "+" : "-")); return consumeKeys; }
    @Override public boolean onChar(char ch) { events.add("char" + ch); return consumeKeys; }
    @Override public KeyCapture keyCapture() { return capture; }
    @Override public AppCategory category() { return category; }
    @Override public void onPointer(float x, float y, boolean held) { events.add("pointer " + x + " " + y + " " + held); }
    @Override public String folder() { return folder; }
    @Override public int badge() { return badge; }
    @Override public boolean onBack() { events.add("back"); return consumeBack; }
    @Override public void openTarget(String target) { events.add("target " + target); }
}
