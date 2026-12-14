package com.elongatedorange.ophone.core.online;

public record ChatMessage(String id, boolean mine, long at, String text, String photoFile, Status status,
                          String photoId, boolean photoRejected, String card) {
    public enum Status { SENDING, SENT, FAILED, RECEIVED }

    public ChatMessage {
        text = text == null ? "" : text;
    }

    public ChatMessage(String id, boolean mine, long at, String text, String photoFile, Status status) {
        this(id, mine, at, text, photoFile, status, null, false, null);
    }

    public ChatMessage(String id, boolean mine, long at, String text, String photoFile, Status status,
                       String photoId, boolean photoRejected) {
        this(id, mine, at, text, photoFile, status, photoId, photoRejected, null);
    }

    static ChatMessage ofCard(String id, boolean mine, long at, Status status, String card) {
        return new ChatMessage(id, mine, at, "", null, status, null, false, card);
    }

    ChatMessage withStatus(Status s, String newId) {
        return new ChatMessage(newId == null ? id : newId, mine, at, text, photoFile, s, photoId, photoRejected, card);
    }

    ChatMessage withPhotoFile(String file) {
        return new ChatMessage(id, mine, at, text, file, status, photoId, photoRejected, card);
    }
}
