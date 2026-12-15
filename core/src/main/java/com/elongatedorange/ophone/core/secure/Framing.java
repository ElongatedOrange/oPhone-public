package com.elongatedorange.ophone.core.secure;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

final class Framing {
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();

    private Framing() {
    }

    static Framing of(String domain) {
        return new Framing().text(domain);
    }

    static byte[] idBytes(UUID id) {
        return ByteBuffer.allocate(16)
                .putLong(id.getMostSignificantBits())
                .putLong(id.getLeastSignificantBits())
                .array();
    }

    Framing bytes(byte[] value) {
        number(value.length);
        out.writeBytes(value);
        return this;
    }

    Framing text(String value) {
        return bytes(value.getBytes(StandardCharsets.UTF_8));
    }

    Framing id(UUID value) {
        return bytes(idBytes(value));
    }

    Framing number(int value) {
        out.writeBytes(ByteBuffer.allocate(4).putInt(value).array());
        return this;
    }

    Framing number(long value) {
        out.writeBytes(ByteBuffer.allocate(8).putLong(value).array());
        return this;
    }

    byte[] toBytes() {
        return out.toByteArray();
    }
}
