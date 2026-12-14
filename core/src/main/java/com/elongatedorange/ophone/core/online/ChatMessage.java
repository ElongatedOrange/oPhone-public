package com.elongatedorange.ophone.core.online;

public record ChatMessage(String id, boolean mine, long at, String text, String photoFile, Status status,
                          String photoId, boolean photoRejected, String card, String sender, String videoFile) {
    public enum Status { SENDING, SENT, FAILED, RECEIVED }

    public ChatMessage {
        text = text == null ? "" : text;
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
                sender, videoFile);
    }

    ChatMessage withPhotoFile(String file) {
        return new ChatMessage(id, mine, at, text, file, status, photoId, photoRejected, card, sender, videoFile);
    }

    ChatMessage withVideoFile(String file) {
        return new ChatMessage(id, mine, at, text, photoFile, status, photoId, photoRejected, card, sender, file);
    }

    ChatMessage from(String who) {
        return new ChatMessage(id, mine, at, text, photoFile, status, photoId, photoRejected, card, who, videoFile);
    }
}
