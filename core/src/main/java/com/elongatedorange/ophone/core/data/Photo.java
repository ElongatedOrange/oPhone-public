package com.elongatedorange.ophone.core.data;

public record Photo(String id, String file, long takenAtMillis, boolean selfie, String signature) {
}
