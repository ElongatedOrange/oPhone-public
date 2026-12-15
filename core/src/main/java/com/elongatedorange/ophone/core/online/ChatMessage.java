package com.elongatedorange.ophone.core.online;

public record ChatMessage(String id, boolean mine, long at, String text, String photoFile, Status status,
                          String photoId, boolean photoRejected, String card, String sender, String videoFile,
                          boolean system, String note, boolean plain) {
    public enum Status { SENDING, SENT, FAILED, RECEIVED }

    public ChatMessage {
        text = text == null ? "" : text;
    }

    public ChatMessage(String id, boolean mine, long at, String text, String photoFile, Status status,
                       String photoId, boolean photoRejected, String card, String sender, String videoFile,
                       boolean system, String note) {
        this(id, mine, at, text, photoFile, status, photoId, photoRejected, card, sender, videoFile, system, note,
                false);
    }

    ChatMessage withPlain(boolean clear) {
        return new ChatMessage(id, mine, at, text, photoFile, status, photoId, photoRejected, card, sender,
                videoFile, system, note, clear);
    }

    public ChatMessage(String id, boolean mine, long at, String text, String photoFile, Status status,
                       String photoId, boolean photoRejected, String card, String sender, String videoFile) {
        this(id, mine, at, text, photoFile, status, photoId, photoRejected, card, sender, videoFile, false, null);
    }

    ChatMessage withNote(String text) {
        return new ChatMessage(id, mine, at, this.text, photoFile, status, photoId, photoRejected, card, sender,
                videoFile, system, text, plain);
    }

    public static ChatMessage system(String id, long at, String text) {
        return new ChatMessage(id, false, at, text, null, Status.RECEIVED, null, false, null, null, null, true, null);
    }

    public ChatMessage(String id, boolean mine, long at, String text, String photoFile, Status status) {
        this(id, mine, at, text, photoFile, status, null, false, null, null, null);
    }

    public ChatMessage(String id, boolean mine, long at, String text, String photoFile, Status status,
                       String photoId, boolean photoRejected) {
        this(id, mine, at, text, photoFile, status, photoId, photoRejected, null, null, null);
    }

    public ChatMessage(String id, boolean mine, long at, String text, String photoFile, Status status,
                       String photoId, boolean photoRejected, String card) {
        this(id, mine, at, text, photoFile, status, photoId, photoRejected, card, null, null);
    }

    static ChatMessage ofCard(String id, boolean mine, long at, Status status, String card) {
        return new ChatMessage(id, mine, at, "", null, status, null, false, card, null, null);
    }

    public boolean video() {
        return videoFile != null;
    }

    ChatMessage withStatus(Status s, String newId) {
        return new ChatMessage(newId == null ? id : newId, mine, at, text, photoFile, s, photoId, photoRejected, card,
                sender, videoFile, system, note, plain);
    }

    ChatMessage withPhotoFile(String file) {
        return new ChatMessage(id, mine, at, text, file, status, photoId, photoRejected, card, sender, videoFile,
                system, note, plain);
    }

    ChatMessage withVideoFile(String file) {
        return new ChatMessage(id, mine, at, text, photoFile, status, photoId, photoRejected, card, sender, file,
                system, note, plain);
    }

    ChatMessage from(String who) {
        return new ChatMessage(id, mine, at, text, photoFile, status, photoId, photoRejected, card, who, videoFile,
                system, note, plain);
    }
}
