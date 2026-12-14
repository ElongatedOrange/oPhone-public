package com.elongatedorange.ophone.protocol;

import java.util.Map;

public final class Cards {
    private static final Map<String, Class<? extends Card>> TYPES = Codec.types(Card.class);

    private Cards() {}

    public static String encode(Card c) {
        return Codec.encodeFrame((Record) c);
    }

    public static Card decode(String json) throws ProtocolException {
        if (json == null) {
            throw new ProtocolException("null card");
        }
        if (json.length() > Limits.CARD_MAX) {
            throw new ProtocolException("card too large");
        }
        return Codec.decodeFrame(json, TYPES);
    }
}
