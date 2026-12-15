package com.elongatedorange.ophone.core.apps.og;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.OgEventKind;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OgNotificationsTest {
    @TempDir Path dir;
    OgFixture f;
    long seq;

    @BeforeEach
    void setUp() {
        f = new OgFixture(dir);
        f.app.attach(f.h.online, f.ctx.notifications());
        f.ready(true);
    }

    @AfterEach
    void tearDown() {
        f.app.onClose();
    }

    private S2C.OgEvent notice(OgEventKind kind, String postId, String snippet, int unread) {
        S2C.OgEvent event = new S2C.OgEvent(++seq, kind, OgFixture.BOB, "Bob", postId, null, snippet, 7_000L + seq);
        f.h.receive(new S2C.OgNotice(event, unread));
        return event;
    }

    private List<Notification> posted() {
        return f.ctx.notifications().all();
    }

    @Test
    void anEventWhileTheAppIsClosedRaisesANotificationThatOpensThePost() {
        S2C.OgEvent event = notice(OgEventKind.COMMENT, "p1", "nice one", 1);
        assertEquals(List.of(new Notification(OrangeGramApp.ID, "OrangeGram", "Bob commented: nice one", event.at(),
                "post:p1")), posted());
        assertEquals(OgActivityScreen.sentence(event), posted().getFirst().body());
    }

    @Test
    void aFollowOpensTheFollowersProfile() {
        notice(OgEventKind.FOLLOW, null, null, 1);
        assertEquals("user:" + OgFixture.BOB, posted().getFirst().target());
        assertEquals("Bob started following you", posted().getFirst().body());
    }

    @Test
    void nothingIsRaisedWhileTheAppIsOnScreen() {
        f.app.onOpen(f.ctx);
        notice(OgEventKind.LIKE, "p1", null, 1);
        assertTrue(posted().isEmpty());
        f.app.onPause();
        notice(OgEventKind.LIKE, "p1", null, 2);
        assertEquals(1, posted().size());
        f.app.onResume();
        notice(OgEventKind.LIKE, "p1", null, 3);
        assertEquals(1, posted().size());
        f.app.onClose();
        notice(OgEventKind.LIKE, "p1", null, 4);
        assertEquals(2, posted().size());
    }

    @Test
    void doNotDisturbKeepsTheNotificationButShowsNoBanner() {
        f.ctx.settings = f.ctx.settings.withDoNotDisturb(true);
        notice(OgEventKind.LIKE, "p1", null, 1);
        assertEquals(1, posted().size());
        assertTrue(f.ctx.notifications().banner().isEmpty());
    }

    @Test
    void theBadgeFollowsTheUnreadCount() {
        assertEquals(0, f.app.badge());
        f.h.receive(new S2C.OgState(true, 4));
        assertEquals(4, f.app.badge());
        notice(OgEventKind.LIKE, "p1", null, 5);
        assertEquals(5, f.app.badge());
        f.h.online.og().openActivity();
        f.h.receive(new S2C.OgActivity(f.h.sent(C2S.OgActivityGet.class).getLast().id(), List.of(), null, 0));
        assertEquals(0, f.app.badge());
    }

    @Test
    void anAppThatWasNeverAttachedHasNoBadgeAndRaisesNothing() {
        OgFixture other = new OgFixture(dir.resolve("other"));
        other.ready(true);
        other.h.receive(new S2C.OgNotice(new S2C.OgEvent(1, OgEventKind.LIKE, OgFixture.BOB, "Bob", "p1", null,
                null, 1L), 2));
        assertEquals(0, other.app.badge());
        assertTrue(other.ctx.notifications().all().isEmpty());
    }
}
