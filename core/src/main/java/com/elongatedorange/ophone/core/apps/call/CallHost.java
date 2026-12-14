package com.elongatedorange.ophone.core.apps.call;

import com.elongatedorange.ophone.core.call.Calls;
import com.elongatedorange.ophone.core.online.Contacts;
import com.elongatedorange.ophone.core.phone.CameraZoom;
import java.util.List;
import java.util.UUID;

public interface CallHost {
    Calls calls();

    Contacts contacts();

    boolean online();

    void start(List<UUID> who, boolean video);

    void join(String callId);

    void showPick(boolean adding);

    void closePick();

    Calls.Problem problem();

    void dismissProblem();

    boolean videoRequested();

    default CameraZoom cameraZoom() {
        return CameraZoom.FIXED;
    }
}
