package com.elongatedorange.ophone.core.phone;

public final class HudPills {
    private HudPills() {}

    public static boolean screenOutOfSight(PhoneState phone, boolean firstPerson, boolean phoneNotDrawn) {
        return phone == PhoneState.AWAY || !firstPerson || phoneNotDrawn;
    }

    public static boolean shows(boolean inWorld, boolean hudHidden, PhoneState phone, boolean firstPerson,
                                boolean phoneNotDrawn, boolean running) {
        return inWorld && !hudHidden && running && screenOutOfSight(phone, firstPerson, phoneNotDrawn);
    }
}
