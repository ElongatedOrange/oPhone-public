package com.elongatedorange.ophone.core.data;

public record Settings(
        String wallpaper,
        int caseColor,
        String ringtone,
        boolean doNotDisturb,
        boolean hidePhone,
        VideoQuality videoQuality,
        boolean lowerOnDamage,
        boolean onlineConsent,
        String microphone,
        String speaker,
        float callVolume,
        boolean phoneInMainHand,
        boolean recordVoice,
        boolean voiceNoticeSeen) {
    public Settings {
        callVolume = Float.isNaN(callVolume) ? 1f : Math.max(0f, Math.min(1f, callVolume));
    }

    public static Settings defaults() {
        return new Settings("builtin:dusk", 0xFF1C1C1E, "chime", false, false, VideoQuality.MEDIUM, false, false,
                null, null, 1f, false, true, false);
    }

    public Settings withWallpaper(String wallpaper) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withCaseColor(int caseColor) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withRingtone(String ringtone) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withDoNotDisturb(boolean doNotDisturb) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withHidePhone(boolean hidePhone) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withVideoQuality(VideoQuality videoQuality) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withLowerOnDamage(boolean lowerOnDamage) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withOnlineConsent(boolean onlineConsent) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withMicrophone(String microphone) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withSpeaker(String speaker) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withCallVolume(float callVolume) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withPhoneInMainHand(boolean phoneInMainHand) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withRecordVoice(boolean recordVoice) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }

    public Settings withVoiceNoticeSeen(boolean voiceNoticeSeen) {
        return new Settings(wallpaper, caseColor, ringtone, doNotDisturb, hidePhone, videoQuality, lowerOnDamage,
                onlineConsent, microphone, speaker, callVolume, phoneInMainHand, recordVoice,
                voiceNoticeSeen);
    }
}
