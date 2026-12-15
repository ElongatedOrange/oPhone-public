package com.elongatedorange.ophone.core.online;

import com.elongatedorange.ophone.protocol.S2C;

final class OgEdits {
    private OgEdits() {
    }

    static S2C.OgPost liked(S2C.OgPost p, boolean on) {
        if (p.liked() == on) {
            return p;
        }
        return post(p, Math.max(0, p.likes() + (on ? 1 : -1)), p.comments(), on);
    }

    static S2C.OgPost comments(S2C.OgPost p, int change) {
        return change == 0 ? p : post(p, p.likes(), Math.max(0, p.comments() + change), p.liked());
    }

    static S2C.OgComment liked(S2C.OgComment c, boolean on) {
        if (c.liked() == on) {
            return c;
        }
        return new S2C.OgComment(c.id(), c.postId(), c.author(), c.authorName(), c.parent(), c.replyTo(),
                c.replyToName(), c.at(), c.body(), Math.max(0, c.likes() + (on ? 1 : -1)), on);
    }

    static S2C.OgUser followed(S2C.OgUser u, boolean on) {
        if (u.followed() == on) {
            return u;
        }
        return new S2C.OgUser(u.uuid(), u.name(), u.bio(), u.posts(), Math.max(0, u.followers() + (on ? 1 : -1)),
                u.following(), on);
    }

    static S2C.OgUser following(S2C.OgUser u, int change) {
        return new S2C.OgUser(u.uuid(), u.name(), u.bio(), u.posts(), u.followers(),
                Math.max(0, u.following() + change), u.followed());
    }

    static S2C.OgUser posts(S2C.OgUser u, int change) {
        return new S2C.OgUser(u.uuid(), u.name(), u.bio(), Math.max(0, u.posts() + change), u.followers(),
                u.following(), u.followed());
    }

    static S2C.OgUser bio(S2C.OgUser u, String bio) {
        return new S2C.OgUser(u.uuid(), u.name(), bio, u.posts(), u.followers(), u.following(), u.followed());
    }

    private static S2C.OgPost post(S2C.OgPost p, int likes, int comments, boolean liked) {
        return new S2C.OgPost(p.id(), p.author(), p.authorName(), p.kind(), p.at(), p.caption(), p.overlay(),
                p.music(), p.musicStartMillis(), p.musicVolume(), p.soundVolume(), p.durationMillis(), p.bytes(),
                likes, comments, liked, p.hidden());
    }
}
