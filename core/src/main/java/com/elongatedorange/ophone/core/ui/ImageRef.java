package com.elongatedorange.ophone.core.ui;

import java.util.UUID;

public sealed interface ImageRef {
    record Builtin(String name) implements ImageRef {}

    record Photo(String id) implements ImageRef {}

    record Live(Feed feed) implements ImageRef {}

    record Received(UUID peer, String file) implements ImageRef {}

    record CallVideo(UUID peer) implements ImageRef {}

    record SurfaceMap(int blocksAcross) implements ImageRef {
        public SurfaceMap {
            blocksAcross = blocksAcross == 128 ? 128 : 64;
        }
    }

    enum Feed { REAR, SELFIE }
}
