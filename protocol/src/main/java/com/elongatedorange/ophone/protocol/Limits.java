package com.elongatedorange.ophone.protocol;

public final class Limits {
    public static final int TEXT_MAX = 1000;
    public static final int PHOTO_MAX_BYTES = 262_144;
    public static final int PHOTO_MAX_SIDE = 1280;
    public static final int FRAME_MAX_BYTES = 524_288;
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

    private Limits() {}
}
