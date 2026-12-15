package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.core.os.Notification;
import com.elongatedorange.ophone.protocol.OgEventKind;
import com.elongatedorange.ophone.protocol.S2C;

final class OgAlerts {
    private OgAlerts() {
    }

    static String target(S2C.OgEvent event) {
        if (event.kind() == OgEventKind.FOLLOW || event.postId() == null) {
            return event.actor() == null ? null : OrangeGramApp.USER_TARGET + event.actor();
        }
        return OrangeGramApp.POST_TARGET + event.postId();
    }

    static Notification notification(String title, S2C.OgEvent event) {
        return new Notification(OrangeGramApp.ID, title, OgActivityScreen.sentence(event), event.at(), target(event));
    }
}
