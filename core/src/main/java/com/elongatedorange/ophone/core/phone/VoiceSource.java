package com.elongatedorange.ophone.core.phone;

public interface VoiceSource {
    VoiceSource NONE = new VoiceSource() {
        @Override
        public boolean start(String preferredDevice, VoiceMixer to) {
            return false;
        }

        @Override
        public void stop() {
        }
    };

    boolean start(String preferredDevice, VoiceMixer to);

    void stop();
}
