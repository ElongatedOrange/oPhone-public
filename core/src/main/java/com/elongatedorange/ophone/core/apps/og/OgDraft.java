package com.elongatedorange.ophone.core.apps.og;

import com.elongatedorange.ophone.protocol.OgKind;
import java.util.List;

public record OgDraft(OgKind kind, String sourceId, OgFilter filter, List<OgOverlay.Item> overlay, int trimStartMillis,
        int trimEndMillis, String musicTrack, int musicStartMillis, int musicVolume, int soundVolume, String caption) {}
