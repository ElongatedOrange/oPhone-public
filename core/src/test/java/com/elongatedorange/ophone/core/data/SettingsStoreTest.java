package com.elongatedorange.ophone.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsStoreTest {

    @TempDir
    Path dir;

    @Test
    void missingFileGivesDefaults() {
        var store = new SettingsStore(dir);
        assertEquals(Settings.defaults(), store.load());
        assertEquals(LoadOutcome.MISSING, store.lastLoadOutcome());
    }

    @Test
    void missingFileReportsMissing() {
        var store = new SettingsStore(dir);
        assertEquals(LoadOutcome.MISSING, store.lastLoadOutcome());
        store.load();
        assertEquals(LoadOutcome.MISSING, store.lastLoadOutcome());
    }

    @Test
    void validFileReportsOk() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "{\"doNotDisturb\":true}");
        var store = new SettingsStore(dir);
        assertTrue(store.load().doNotDisturb());
        assertEquals(LoadOutcome.OK, store.lastLoadOutcome());
    }

    @Test
    void roundTrips() {
        var store = new SettingsStore(dir);
        var s = Settings.defaults().withCaseColor(0xFFAA0000).withDoNotDisturb(true);
        assertTrue(store.save(s));
        assertEquals(s, new SettingsStore(dir).load());
    }

    @Test
    void corruptFileGivesDefaultsAndKeepsBackup() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "{not json");
        var store = new SettingsStore(dir);
        assertEquals(Settings.defaults(), store.load());
        assertEquals(LoadOutcome.RESET_CORRUPT, store.lastLoadOutcome());
        assertTrue(Files.exists(dir.resolve("settings.json.corrupt")));
        assertFalse(Files.exists(dir.resolve("settings.json")));
    }

    @Test
    void corruptLoadReportsResetCorrupt() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "[1, 2]");
        var store = new SettingsStore(dir);
        store.load();
        assertEquals(LoadOutcome.RESET_CORRUPT, store.lastLoadOutcome());
    }

    @Test
    void corruptBackupIsReplaced() throws IOException {
        Files.writeString(dir.resolve("settings.json.corrupt"), "old backup");
        Files.writeString(dir.resolve("settings.json"), "[1, 2]");
        assertEquals(Settings.defaults(), new SettingsStore(dir).load());
        assertEquals("[1, 2]", Files.readString(dir.resolve("settings.json.corrupt")));
    }

    @Test
    void wrongTypedFieldMakesWholeFileCorrupt() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "{\"doNotDisturb\":\"yes\",\"hidePhone\":true}");
        assertEquals(Settings.defaults(), new SettingsStore(dir).load());
        assertTrue(Files.exists(dir.resolve("settings.json.corrupt")));
    }

    @Test
    void unknownFieldsAndMissingFieldsFallBackPerField() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "{\"doNotDisturb\":true,\"future\":1}");
        var s = new SettingsStore(dir).load();
        assertTrue(s.doNotDisturb());
        assertEquals("builtin:dusk", s.wallpaper());
    }

    @Test
    void unknownVideoQualityFallsBackForThatFieldOnly() throws IOException {
        Files.writeString(dir.resolve("settings.json"),
                "{\"videoQuality\":\"ULTRA\",\"lowerOnDamage\":true}");
        var store = new SettingsStore(dir);
        var s = store.load();
        assertEquals(VideoQuality.MEDIUM, s.videoQuality());
        assertTrue(s.lowerOnDamage());
        assertEquals(LoadOutcome.OK, store.lastLoadOutcome());
        assertFalse(Files.exists(dir.resolve("settings.json.corrupt")));
    }

    @Test
    void unreadableFileGivesDefaultsAndUnreadableOutcome() throws IOException {
        Files.createDirectory(dir.resolve("settings.json"));
        var store = new SettingsStore(dir);
        assertEquals(Settings.defaults(), store.load());
        assertEquals(LoadOutcome.UNREADABLE, store.lastLoadOutcome());
        assertTrue(Files.isDirectory(dir.resolve("settings.json")));
    }

    @Test
    void saveRefusesToOverwriteAfterUnreadableLoad() throws IOException {
        Files.createDirectory(dir.resolve("settings.json"));
        var store = new SettingsStore(dir);
        store.load();
        assertFalse(store.save(Settings.defaults().withDoNotDisturb(true)));
        assertTrue(Files.isDirectory(dir.resolve("settings.json")));
        assertFalse(Files.exists(dir.resolve("settings.json.tmp")));
    }

    @Test
    void corruptFileWhoseBackupCannotBeReplacedReportsUnreadableAndKeepsData() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "{not json");
        Files.createDirectories(dir.resolve("settings.json.corrupt"));
        Files.writeString(dir.resolve("settings.json.corrupt").resolve("keep.txt"), "x");
        var store = new SettingsStore(dir);
        assertEquals(Settings.defaults(), store.load());
        assertEquals(LoadOutcome.UNREADABLE, store.lastLoadOutcome());
        assertEquals("{not json", Files.readString(dir.resolve("settings.json")));
        assertFalse(store.save(Settings.defaults().withDoNotDisturb(true)));
        assertEquals("{not json", Files.readString(dir.resolve("settings.json")));
    }

    @Test
    void saveReturnsFalseWhenTargetDirIsAFile() throws IOException {
        Path notADir = dir.resolve("afile");
        Files.writeString(notADir, "x");
        var store = new SettingsStore(notADir);
        assertFalse(store.save(Settings.defaults()));
        assertFalse(Files.exists(dir.resolve("afile").resolve("settings.json.tmp")));
    }

    @Test
    void onlineConsentDefaultsToFalse() {
        assertFalse(Settings.defaults().onlineConsent());
    }

    @Test
    void oldFileWithoutOnlineConsentLoadsWithFalse() throws IOException {
        Files.writeString(dir.resolve("settings.json"),
                "{\"wallpaper\":\"builtin:dusk\",\"caseColor\":-14935010,\"ringtone\":\"chime\","
                        + "\"doNotDisturb\":true,\"hidePhone\":false,\"videoQuality\":\"MEDIUM\",\"lowerOnDamage\":false}");
        var store = new SettingsStore(dir);
        var s = store.load();
        assertFalse(s.onlineConsent());
        assertTrue(s.doNotDisturb());
        assertEquals(LoadOutcome.OK, store.lastLoadOutcome());
    }

    @Test
    void onlineConsentRoundTrips() {
        var s = Settings.defaults().withOnlineConsent(true);
        assertTrue(new SettingsStore(dir).save(s));
        assertTrue(new SettingsStore(dir).load().onlineConsent());
    }

    @Test
    void wrongTypedOnlineConsentMakesWholeFileCorrupt() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "{\"onlineConsent\":\"yes\"}");
        assertEquals(Settings.defaults(), new SettingsStore(dir).load());
        assertTrue(Files.exists(dir.resolve("settings.json.corrupt")));
    }

    @Test
    void callAudioDefaultsToSystemDevicesAndFullVolume() {
        Settings d = Settings.defaults();
        assertNull(d.microphone());
        assertNull(d.speaker());
        assertEquals(1.0f, d.callVolume());
    }

    @Test
    void oldFileWithoutCallAudioLoadsWithDefaults() throws IOException {
        Files.writeString(dir.resolve("settings.json"),
                "{\"wallpaper\":\"builtin:dusk\",\"caseColor\":-14935010,\"ringtone\":\"chime\",\"doNotDisturb\":true,"
                        + "\"hidePhone\":false,\"videoQuality\":\"MEDIUM\",\"lowerOnDamage\":false,\"onlineConsent\":true}");
        var store = new SettingsStore(dir);
        var s = store.load();
        assertNull(s.microphone());
        assertNull(s.speaker());
        assertEquals(1.0f, s.callVolume());
        assertTrue(s.onlineConsent());
        assertEquals(LoadOutcome.OK, store.lastLoadOutcome());
    }

    @Test
    void callAudioRoundTrips() {
        var s = Settings.defaults().withMicrophone("mic-2").withSpeaker("spk-1").withCallVolume(0.25f);
        assertTrue(new SettingsStore(dir).save(s));
        assertEquals(s, new SettingsStore(dir).load());
        var back = Settings.defaults().withMicrophone(null).withSpeaker(null);
        assertTrue(new SettingsStore(dir).save(back));
        assertEquals(back, new SettingsStore(dir).load());
    }

    @Test
    void thePhoneHandIsStoredAndAnOlderFileMeansTheOffHand() throws IOException {
        Settings main = Settings.defaults().withPhoneInMainHand(true);
        assertTrue(new SettingsStore(dir).save(main));
        assertEquals(main, new SettingsStore(dir).load());
        Files.writeString(dir.resolve("settings.json"), "{\"caseColor\":5}");
        assertFalse(new SettingsStore(dir).load().phoneInMainHand());
    }

    @Test
    void callVolumeIsKeptBetweenZeroAndOne() throws IOException {
        assertEquals(0f, Settings.defaults().withCallVolume(-2f).callVolume());
        assertEquals(1f, Settings.defaults().withCallVolume(7f).callVolume());
        assertEquals(1f, Settings.defaults().withCallVolume(Float.NaN).callVolume());
        Files.writeString(dir.resolve("settings.json"), "{\"callVolume\":3.5}");
        assertEquals(1f, new SettingsStore(dir).load().callVolume());
    }

    @Test
    void wrongTypedCallAudioMakesWholeFileCorrupt() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "{\"microphone\":5}");
        assertEquals(Settings.defaults(), new SettingsStore(dir).load());
        assertTrue(Files.exists(dir.resolve("settings.json.corrupt")));
        Files.writeString(dir.resolve("settings.json"), "{\"callVolume\":\"loud\"}");
        assertEquals(Settings.defaults(), new SettingsStore(dir).load());
    }

    @Test
    void saveCreatesDirectoryAndLeavesNoTempFile() {
        var nested = dir.resolve("ophone");
        var store = new SettingsStore(nested);
        var s = Settings.defaults().withRingtone("chime2");
        assertTrue(store.save(s));
        assertTrue(Files.exists(nested.resolve("settings.json")));
        assertFalse(Files.exists(nested.resolve("settings.json.tmp")));
        assertEquals(s, new SettingsStore(nested).load());
    }

    @Test
    void voiceSettingsDefaultToRecordingWithTheNoticeUnseen() {
        Settings d = Settings.defaults();
        assertTrue(d.recordVoice());
        assertFalse(d.voiceNoticeSeen());
    }

    @Test
    void voiceSettingsSurviveASaveAndLoad() {
        SettingsStore store = new SettingsStore(dir);
        assertTrue(store.save(Settings.defaults().withRecordVoice(false).withVoiceNoticeSeen(true)));
        Settings loaded = new SettingsStore(dir).load();
        assertFalse(loaded.recordVoice());
        assertTrue(loaded.voiceNoticeSeen());
    }

    @Test
    void aSettingsFileFromBeforeVoiceKeepsTheDefaults() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "{\"wallpaper\":\"builtin:dusk\"}");
        Settings loaded = new SettingsStore(dir).load();
        assertTrue(loaded.recordVoice());
        assertFalse(loaded.voiceNoticeSeen());
    }
}
