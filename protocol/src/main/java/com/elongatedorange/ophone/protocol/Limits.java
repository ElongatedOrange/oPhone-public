package com.elongatedorange.ophone.protocol;

public final class Limits {
    public static final int TEXT_MAX = 1000;
    public static final int PHOTO_MAX_BYTES = 262_144;
    public static final int PHOTO_MAX_SIDE = 1280;
    public static final int FRAME_MAX_BYTES = 786_432;
    public static final int CONTACTS_MAX = 200;
    public static final int PENDING_REQUESTS_MAX = 50;
    public static final int QUEUE_MAX = 200;
    public static final int QUEUE_TTL_DAYS = 7;
    public static final int REPORT_MAX_MESSAGES = 20;
    public static final int REPORT_REASON_MAX = 500;
    public static final int NAME_MAX = 16;
    public static final int MOD_VERSION_MAX = 32;
    public static final int TOKEN_MAX = 128;
    public static final int CLIENT_MSG_ID_MAX = 128;
    public static final int SERVER_MSG_ID_MAX = 128;
    public static final int SERVER_ID_MAX = 128;
    public static final int SERVER_HASH_MAX = 64;

    public static final int CALL_ID_MAX = 64;
    public static final int SDP_MAX = 16384;
    public static final int CANDIDATE_MAX = 1024;
    public static final int CALL_MAX_MEMBERS = 16;

    public static final int CARD_MAX = 1024;
    public static final int DIMENSION_MAX = 64;
    public static final int LABEL_MAX = 48;
    public static final int DUEL_ID_MAX = 32;
    public static final int DUEL_DATA_MAX = 256;
    public static final int DUEL_SEQ_MAX = 2000;
    public static final int COORD_MAX = 30_000_000;
    public static final int Y_MIN = -2048;
    public static final int Y_MAX = 2048;
    public static final int LIVE_SHARES_MAX = 5;
    public static final int BOARD_ROWS_MAX = 50;
    public static final int SCORE_SECONDS_MAX = 21_600;

    public static final int VIDEO_MAX_BYTES = 3_145_728;
    public static final int BLOB_CHUNK_BYTES = 180_000;
    public static final int BLOB_CHUNK_CHARS_MAX = 240_000;
    public static final int BLOB_PARTS_MAX = 32;
    public static final int BLOB_ID_MAX = 64;
    public static final int GROUP_MEMBERS_MAX = 16;
    public static final int GROUPS_MAX = 30;
    public static final int GROUP_TITLE_MAX = 32;
    public static final int QUEUED_VIDEOS_MAX = 8;
    public static final String GROUPS_SINCE = "0.8.0";

    public static final int OG_CAPTION_MAX = 300;
    public static final int OG_COMMENT_MAX = 200;
    public static final int OG_BIO_MAX = 150;
    public static final int OG_OVERLAY_MAX = 2000;
    public static final int OG_OVERLAY_ITEMS_MAX = 6;
    public static final int OG_OVERLAY_TEXT_MAX = 60;
    public static final int OG_MUSIC_MAX = 128;
    public static final int OG_MUSIC_START_MAX = 600_000;
    public static final int OG_ID_MAX = 40;
    public static final int OG_CURSOR_MAX = 64;
    public static final int OG_SNIPPET_MAX = 60;
    public static final int OG_CARD_CAPTION_MAX = 80;
    public static final int OG_PAGE = 12;
    public static final int OG_COMMENTS_PAGE = 30;
    public static final int OG_ACTIVITY_PAGE = 30;
    public static final int OG_SEEN_MAX = 50;
    public static final int OG_PHOTO_MAX_BYTES = 262_144;
    public static final int OG_REEL_MAX_BYTES = 18_874_368;
    public static final int OG_THUMB_MAX_BYTES = 49_152;
    public static final int OG_REEL_MAX_MILLIS = 20_000;
    public static final String OG_SINCE = "0.9.0";

    public static final String E2E_SINCE = "0.10.0";
    public static final int KEY_BYTES = 32;
    public static final int SIGNATURE_BYTES = 64;
    public static final int KEY_BASE64_MAX = 44;
    public static final int SIGNATURE_BASE64_MAX = 88;
    public static final int PROOF_MAX = SIGNATURE_BASE64_MAX;
    public static final int SEAL_OVERHEAD_BYTES = 61;
    public static final int WRAPPED_KEY_BYTES = SEAL_OVERHEAD_BYTES + KEY_BYTES;
    public static final int WRAPPED_KEY_MAX = 124;
    public static final int SEALED_SMALL_MAX_BYTES = 8_192 + SEAL_OVERHEAD_BYTES;
    public static final int SEALED_MAX_BYTES = 524_288 + SEAL_OVERHEAD_BYTES;
    public static final int SEALED_MAX = 699_132;
    public static final int LIVE_SEALED_MAX_BYTES = 1_024 + SEAL_OVERHEAD_BYTES;
    public static final int LIVE_SEALED_MAX = 1_448;
    public static final int SEALED_VIDEO_MAX_BYTES = 3_146_497;
    public static final int KEYS_PER_MESSAGE_MAX = GROUP_MEMBERS_MAX;
    public static final int KEYS_PER_REQUEST_MAX = 100;

    private Limits() {}
}
