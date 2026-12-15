package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.apps.OnboardingPanel;
import com.elongatedorange.ophone.core.apps.og.OgTabBar.Tab;
import com.elongatedorange.ophone.core.input.KeyCapture;
import com.elongatedorange.ophone.core.input.PhoneKey;
import com.elongatedorange.ophone.core.online.Og;
import com.elongatedorange.ophone.core.online.OnlineStatus;
import com.elongatedorange.ophone.core.os.App;
import com.elongatedorange.ophone.core.online.Online;
import com.elongatedorange.ophone.core.os.NotificationCenter;
import com.elongatedorange.ophone.core.os.PhoneContext;
import com.elongatedorange.ophone.core.ui.Canvas;
import com.elongatedorange.ophone.core.ui.ImageRef;
import com.elongatedorange.ophone.core.ui.Theme;
import com.elongatedorange.ophone.core.ui.widgets.TextField;
import com.elongatedorange.ophone.protocol.OgKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class OrangeGramApp implements App {
    public static final String ID = "orangegram";

    private enum Gate { OFF, DOWN, CONSENT, OPEN }

    static final String OFFLINE = "You're offline. OrangeGram needs a connection.";
    static final String UNAVAILABLE = "OrangeGram isn't available right now.";
    static final String UPDATE = "Update oPhone to use OrangeGram.";
    public static final String POST_TARGET = "post:", USER_TARGET = "user:";
    static final long NOTICE_MILLIS = 4_000;

    private final Clock clock;
    private final Map<Tab, OgScreen> roots = new EnumMap<>(Tab.class);
    private final List<OgScreen> stack = new ArrayList<>();
    private final OgReelPlayback playback = new OgReelPlayback(this);
    private Runnable leave = () -> { };
    private PhoneContext ctx;
    private Online attached;
    private OnboardingPanel onboarding;
    private OgConsentScreen consent;
    private Tab tab = Tab.PHOTOS;
    private OgScreen active;
    private boolean suspended;
    private String notice;
    private long noticeUntil;

    public OrangeGramApp(Clock clock) {
        this.clock = clock;
    }

    public void setLeave(Runnable leave) {
        this.leave = leave;
    }

    @Override public String id() { return ID; }

    @Override public String title() { return "OrangeGram"; }

    @Override public ImageRef icon() { return new ImageRef.Builtin("app/orangegram"); }

    Og og() {
        return ctx.online().og();
    }

    PhoneContext ctx() {
        return ctx;
    }

    long now() {
        return clock.millis();
    }

    Optional<UUID> self() {
        return og().self();
    }

    Tab tab() {
        return tab;
    }

    OgReelPlayback playback() {
        return playback;
    }

    void leave() {
        leave.run();
    }

    @Override
    public void onOpen(PhoneContext ctx) {
        this.ctx = ctx;
        onboarding = new OnboardingPanel(ctx);
        consent = new OgConsentScreen(this);
        roots.clear();
        stack.clear();
        active = null;
        suspended = false;
        tab = Tab.PHOTOS;
        roots.put(Tab.PHOTOS, new OgFeedScreen(this));
        roots.put(Tab.REELS, new OgReelsScreen(this));
        roots.put(Tab.ACTIVITY, new OgActivityScreen(this));
        sync();
    }

    @Override
    public void onClose() {
        if (ctx == null) {
            return;
        }
        suspended = true;
        sync();
        playback.stop();
        stack.clear();
    }

    @Override
    public void onPause() {
        suspended = true;
        sync();
    }

    @Override
    public void onResume() {
        suspended = false;
        sync();
    }

    private Gate gate() {
        if (!ctx.online().gate().allowed()) {
            return Gate.OFF;
        }
        if (!og().available()) {
            return Gate.DOWN;
        }
        return og().consented() ? Gate.OPEN : Gate.CONSENT;
    }

    private OgScreen root() {
        if (tab == Tab.ME && !roots.containsKey(Tab.ME)) {
            self().ifPresent(me -> roots.put(Tab.ME, new OgProfileScreen(this, me, ctx.playerName(), true)));
        }
        return roots.get(tab);
    }

    private OgScreen top() {
        return stack.isEmpty() ? root() : stack.getLast();
    }

    private OgScreen below() {
        return stack.size() > 1 ? stack.get(stack.size() - 2) : root();
    }

    private void sync() {
        OgScreen wanted = ctx != null && !suspended && gate() == Gate.OPEN ? top() : null;
        if (wanted == active) {
            return;
        }
        if (active != null) {
            active.hidden();
        }
        active = wanted;
        if (active != null) {
            active.shown();
        }
    }

    void push(OgScreen screen) {
        TextField.blurAll();
        stack.add(screen);
        sync();
    }

    void pop() {
        if (!stack.isEmpty()) {
            TextField.blurAll();
            stack.removeLast();
            sync();
        }
    }

    void openPost(String postId) {
        if (postId != null && !postId.isEmpty()) {
            push(new OgPostScreen(this, postId));
        }
    }

    void openProfile(UUID who, String name) {
        if (who != null) {
            push(new OgProfileScreen(this, who, name, false));
        }
    }

    void openComments(String postId) {
        if (postId != null && !postId.isEmpty()) {
            push(new OgCommentsSheet(this, postId));
        }
    }

    void openComposer() {
        push(new OgPickerScreen(this));
    }

    void posted(OgKind kind) {
        TextField.blurAll();
        stack.clear();
        tab = kind == OgKind.REEL ? Tab.REELS : Tab.PHOTOS;
        sync();
        if (root() != null) {
            root().reselected();
        }
    }

    void notice(String line) {
        notice = line;
        noticeUntil = now() + NOTICE_MILLIS;
    }

    void openMenu(S2C.OgPost post) {
        if (post != null) {
            push(new OgMenuSheet(this, post));
        }
    }

    void block(UUID who) {
        if (who != null) {
            ctx.online().contacts().block(who);
            og().hideAuthor(who);
        }
    }

    void openShare(S2C.OgPost post) {
        if (post != null) {
            push(new OgSharePicker(this, post));
        }
    }

    void openReport(String postId, String commentId) {
        push(new OgReportSheet(this, postId, commentId));
    }

    @Override
    public int screenDepth() {
        int depth = 0;
        for (OgScreen screen : stack) {
            if (!screen.sheet()) {
                depth++;
            }
        }
        return depth;
    }

    @Override
    public void tick() {
        if (ctx == null) {
            return;
        }
        sync();
        if (active != null) {
            active.tick();
        }
    }

    @Override
    public void draw(Canvas c, float partialTick) {
        c.fillRect(0, 0, Theme.SCREEN_W, Theme.SCREEN_H, Theme.BG);
        if (ctx == null) {
            return;
        }
        sync();
        switch (gate()) {
            case OFF -> onboarding.draw(c);
            case DOWN -> drawDown(c);
            case CONSENT -> consent.draw(c);
            case OPEN -> drawOpen(c, partialTick);
        }
    }

    private void drawOpen(Canvas c, float partialTick) {
        OgScreen top = top();
        OgScreen under = top != null && top.sheet() ? below() : null;
        OgScreen page = under != null ? under : top;
        if (page != null) {
            page.draw(c, partialTick);
        }
        if (page == null || !page.immersive()) {
            OgTabBar.draw(c, tab, og().unread());
        }
        if (under != null) {
            top.draw(c, partialTick);
        }
        if (notice != null && now() >= noticeUntil) {
            notice = null;
        }
        if (notice != null) {
            OgUi.notice(c, notice);
        }
    }

    private void drawDown(Canvas c) {
        OnlineStatus status = ctx.online().status();
        OgUi.title(c, title(), OgUi.ACCENT);
        OgUi.state(c, status == OnlineStatus.UPDATE_REQUIRED ? UPDATE
                : status == OnlineStatus.ONLINE ? UNAVAILABLE : OFFLINE);
    }

    private boolean tapTab(float x) {
        Tab picked = OgTabBar.at(x);
        if (picked == Tab.PLUS) {
            openComposer();
            return true;
        }
        if (picked != tab) {
            TextField.blurAll();
            stack.clear();
            tab = picked;
            sync();
            if (root() != null) {
                root().entered();
            }
            return true;
        }
        if (!stack.isEmpty()) {
            TextField.blurAll();
            stack.clear();
            sync();
        } else if (root() != null) {
            root().reselected();
        }
        return true;
    }

    @Override
    public boolean onTap(float x, float y) {
        if (ctx == null) {
            return false;
        }
        sync();
        return switch (gate()) {
            case OFF -> onboarding.onTap(x, y);
            case DOWN -> false;
            case CONSENT -> consent.onTap(x, y);
            case OPEN -> {
                OgScreen top = top();
                if ((top == null || !top.sheet() && !top.immersive()) && y >= OgUi.TAB_Y) {
                    yield tapTab(x);
                }
                yield top != null && top.onTap(x, y);
            }
        };
    }

    @Override
    public boolean onScroll(float x, float y, float amount) {
        if (ctx == null || gate() != Gate.OPEN) {
            return false;
        }
        OgScreen top = top();
        return top != null && top.onScroll(x, y, amount);
    }

    @Override
    public void onPointer(float x, float y, boolean held) {
        if (ctx != null && gate() == Gate.OPEN && top() != null) {
            top().pointer(x, y, held);
        }
    }

    private TextField typing() {
        if (ctx == null || gate() != Gate.OPEN || top() == null) {
            return null;
        }
        TextField field = top().typing();
        return field != null && field.focused() ? field : null;
    }

    @Override
    public KeyCapture keyCapture() {
        return typing() != null ? KeyCapture.TEXT : KeyCapture.NONE;
    }

    @Override
    public boolean onChar(char ch) {
        TextField field = typing();
        if (field == null) {
            return false;
        }
        field.type(ch);
        return true;
    }

    @Override
    public boolean onKey(PhoneKey key, boolean down) {
        TextField field = typing();
        if (field == null) {
            return false;
        }
        if (down && key == PhoneKey.BACKSPACE) {
            field.backspace();
        }
        if (down && key == PhoneKey.ENTER) {
            top().submit();
        }
        return true;
    }

    public void attach(Online online, NotificationCenter notifications) {
        attached = online;
        online.og().onEvent(event -> {
            if (ctx == null || suspended) {
                notifications.post(OgAlerts.notification(title(), event));
            }
        });
    }

    @Override
    public int badge() {
        return attached == null ? 0 : attached.og().unread();
    }

    @Override
    public void openTarget(String target) {
        if (ctx == null || target == null) {
            return;
        }
        if (target.startsWith(POST_TARGET)) {
            openPost(target.substring(POST_TARGET.length()));
        } else if (target.startsWith(USER_TARGET)) {
            try {
                openProfile(UUID.fromString(target.substring(USER_TARGET.length())), null);
            } catch (IllegalArgumentException e) {
                return;
            }
        }
    }

    @Override
    public boolean onBack() {
        if (ctx == null || gate() != Gate.OPEN) {
            return false;
        }
        OgScreen top = top();
        if (top != null && top.onBack()) {
            return true;
        }
        if (!stack.isEmpty()) {
            pop();
            return true;
        }
        return false;
    }
}
