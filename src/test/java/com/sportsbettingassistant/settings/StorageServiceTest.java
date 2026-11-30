package com.sportsbettingassistant.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sportsbettingassistant.store.StorageLocation;
import com.sportsbettingassistant.store.Store;
import com.sportsbettingassistant.support.TempStore;

class StorageServiceTest {

    @TempDir
    Path tmp;
    Store store;
    StorageService storage;
    java.util.prefs.Preferences prefs;
    StorageLocation location;

    @BeforeEach
    void setUp() {
        store = TempStore.in(tmp);
        prefs = java.util.prefs.Preferences.userRoot().node("com/sportsbettingassistant/test-" + java.util.UUID.randomUUID());
        location = new StorageLocation(prefs);
        storage = new StorageService(store, location);
    }

    @AfterEach
    void stop() throws Exception {
        store.close();
        prefs.removeNode();
    }

    @Test
    void theLocationIsKeptUnderFreid001AndAnOldOneIsMovedAcrossOnce() throws Exception {
        assertThat(StorageLocation.NODE).isEqualTo("freid001/sportsbettingassistant");
        java.util.prefs.Preferences root = prefs;   // (a throwaway place, not this computer's real one)
        root.node("com/sportsbettingassistant").put("store.file", "C:/old/place.db");
        java.util.prefs.Preferences now = root.node("freid001/sportsbettingassistant");
        com.sportsbettingassistant.store.StorageLocationAccess.moveFrom(root, "com/sportsbettingassistant", now);
        assertThat(new StorageLocation(now).saved()).isEqualTo("C:/old/place.db");
        assertThat(root.nodeExists("com/sportsbettingassistant")).as("the old place is removed").isFalse();
        // once moved, a later move changes nothing
        com.sportsbettingassistant.store.StorageLocationAccess.moveFrom(root, "com/sportsbettingassistant", now);
        assertThat(new StorageLocation(now).saved()).isEqualTo("C:/old/place.db");
    }

    @Test
    void theOneDriveChoiceGoesInOneDrivesDocumentsWhenItHasOne() throws Exception {
        java.nio.file.Path od = tmp.resolve("OneDrive");
        java.nio.file.Files.createDirectories(od);
        assertThat(StorageService.oneDriveBase(od)).isEqualTo(od);                    // no Documents: OneDrive itself
        java.nio.file.Files.createDirectories(od.resolve("Documents"));
        assertThat(StorageService.oneDriveBase(od)).isEqualTo(od.resolve("Documents"));
    }

    @Test
    void thePlacesStartWithDocumentsAndTheFolderBrowserListsFoldersAndDbFiles() throws Exception {
        var places = storage.places();
        assertThat(places.get(0)).containsEntry("name", "Documents");
        assertThat((String) places.get(0).get("file")).endsWith("Sports Betting Assistant" + java.io.File.separator + "sports-betting-assistant.db");

        java.nio.file.Path dir = tmp.resolve("browse");
        java.nio.file.Files.createDirectories(dir.resolve("Bets"));
        java.nio.file.Files.createDirectories(dir.resolve(".hidden"));
        java.nio.file.Files.writeString(dir.resolve("old.db"), "");
        java.nio.file.Files.writeString(dir.resolve("notes.txt"), "");
        Map<String, Object> f = storage.folders(dir.toString());
        assertThat(f.get("folders")).isEqualTo(java.util.List.of("Bets"));   // not hidden ones
        assertThat(f.get("files")).isEqualTo(java.util.List.of("old.db"));   // only .db files
        assertThat(f.get("parent")).isEqualTo(dir.toAbsolutePath().normalize().getParent().toString());

        assertThat(storage.newFolder(dir.toString(), "Mine")).endsWith("Mine");
        assertThat(java.nio.file.Files.isDirectory(dir.resolve("Mine"))).isTrue();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> storage.newFolder(dir.toString(), "a/b"))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> storage.folders(dir.resolve("nope").toString()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anExistingDatabasePickedOnANewInstallIsOpenedStraightAway() throws Exception {
        java.nio.file.Path old = tmp.resolve("old/existing.db");
        try (Store before = new Store(old)) {
            new SettingsService(before, tmp.resolve("no.env")).setApiKey("odds-api", "abcdefgh1234");
        }
        try (Store memory = new Store((java.nio.file.Path) null)) {   // a new install: nothing saved to a file yet
            StorageService s = new StorageService(memory, location);
            Map<String, Object> r = s.choose(old.toString());
            assertThat(r).containsEntry("opened", true).containsEntry("restart", false);
            assertThat(memory.file()).isEqualTo(old.toAbsolutePath().normalize());
            assertThat(new SettingsService(memory, tmp.resolve("no.env")).apiKey("odds-api")).isEqualTo("abcdefgh1234");
        }
    }

    @Test
    void theStorageEndpointsAnswerThePlacesTheFoldersAndANewFolder() throws Exception {
        SettingsController c = new SettingsController(new SettingsService(store, tmp.resolve("no.env")), null, null);
        c.setStorage(storage);
        assertThat(c.storagePlaces().getBody()).contains("\"name\":\"Documents\"");
        java.nio.file.Path dir = tmp.resolve("ep");
        java.nio.file.Files.createDirectories(dir.resolve("Sub"));
        assertThat(c.storageFolders(dir.toString()).getBody()).contains("\"folders\":[\"Sub\"]");
        assertThat(c.newStorageFolder(dir.toString(), "New").getBody()).contains("New");
        assertThat(java.nio.file.Files.isDirectory(dir.resolve("New"))).isTrue();
        // a new install: an existing database picked is opened now (no restart)
        java.nio.file.Path old = tmp.resolve("ep/existing.db");
        try (Store before = new Store(old)) {
            new SettingsService(before, tmp.resolve("no.env")).setTheme("purple");
        }
        try (Store memory = new Store((java.nio.file.Path) null)) {
            SettingsService ss = new SettingsService(memory, tmp.resolve("no.env"));
            SettingsController c2 = new SettingsController(ss, null, null);
            c2.setStorage(new StorageService(memory, location));
            assertThat(c2.moveStorage("{\"path\":\"" + old.toString().replace("\\", "\\\\") + "\"}").getBody())
                    .contains("\"opened\":true");
            assertThat(ss.theme().key()).as("read from the database opened").isEqualTo("purple");
        }
    }

    @Test
    void nothingIsChosenAtFirstSoTheAppIsNotSetUp() {
        Map<String, Object> st = storage.status();
        assertThat(st.get("file")).isEqualTo(tmp.resolve("test.db").toAbsolutePath().normalize().toString());
        assertThat(st.get("registry")).isEqualTo("System Registry");   // on every system (its key / file under it)
        assertThat((String) st.get("registryKey")).isNotBlank();
        assertThat((long) st.get("size")).isPositive();
        assertThat(st).containsEntry("chosen", false);
        SettingsService settings = new SettingsService(store, tmp.resolve("no.env"));
        settings.setStorage(storage);
        settings.setApiKey("odds-api", "abcdefgh1234");
        settings.setApiKey("goal-api", "ijklmnop5678");
        assertThat(settings.keysSet()).isTrue();
        assertThat(settings.ready()).isFalse();   // storage first
        storage.choose(st.get("file").toString());   // Keep it here
        assertThat(storage.chosen()).isTrue();
        assertThat(settings.ready()).isTrue();
        assertThat(storage.status()).containsEntry("next", null);
    }

    @Test
    void aNewFileGetsACopyOfTheDataAndIsUsedStraightAway() throws Exception {
        SettingsService settings = new SettingsService(store, tmp.resolve("no.env"));
        settings.setTheme("purple");
        Path target = tmp.resolve("elsewhere").resolve("mine.db");

        Map<String, Object> r = storage.choose(target.toString());

        assertThat(r).containsEntry("copied", true).containsEntry("restart", false);
        assertThat(store.file()).isEqualTo(target);                  // carrying on in the new file
        settings.setTheme("yellow");                                  // ...so this goes there
        try (Store copy = new Store(target.toString())) {
            assertThat(new SettingsService(copy, tmp.resolve("no.env")).theme().key()).isEqualTo("yellow");
        }
        try (Store old = new Store(tmp.resolve("test.db").toString())) {   // the old file is kept as it was
            assertThat(new SettingsService(old, tmp.resolve("no.env")).theme().key()).isEqualTo("purple");
        }
        assertThat(location.saved()).isEqualTo(target.toString());   // remembered for every start
    }

    @Test
    void anExistingDatabaseIsUsedAsItIsFromTheNextStart() throws Exception {
        Path backup = tmp.resolve("backup.db");
        try (Store other = new Store(backup.toString())) {
            new SettingsService(other, tmp.resolve("no.env")).setTheme("yellow");
        }
        assertThat(storage.choose(backup.toString())).containsEntry("copied", false).containsEntry("existing", true)
                .containsEntry("restart", true);
        assertThat(storage.status().get("next")).isEqualTo(backup.toAbsolutePath().normalize().toString());
        try (Store other = new Store(backup.toString())) {   // not overwritten
            assertThat(new SettingsService(other, tmp.resolve("no.env")).theme().key()).isEqualTo("yellow");
        }
    }

    @Test
    void deletingIsABlankRestartTheFileGoneAndTheLocationForgotten() {
        SettingsService settings = new SettingsService(store, tmp.resolve("no.env"));
        settings.setApiKey("odds-api", "abcdefgh1234");
        settings.setTheme("purple");
        storage.choose(store.file().toString());

        java.nio.file.Path file = store.file();

        storage.delete();

        assertThat(settings.apiKey("odds-api")).isEmpty();
        assertThat(settings.theme().key()).isNotEqualTo("purple");
        assertThat(storage.chosen()).as("setup asks where to keep the data again").isFalse();
        assertThat(java.nio.file.Files.exists(file)).as("the file's gone").isFalse();
        assertThat(store.file()).as("in memory, like a new install").isNull();
        settings.setTheme("yellow");   // the empty database works
        assertThat(settings.theme().key()).isEqualTo("yellow");
    }

    @Test
    void onlyADatabaseFilePathIsTaken() {
        assertThatThrownBy(() -> storage.choose(tmp.resolve("notes.txt").toString())).hasMessageContaining(".db");
        assertThatThrownBy(() -> storage.choose(tmp.toString())).hasMessageContaining("folder");
        assertThatThrownBy(() -> storage.choose(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThat(location.saved()).isNull();
    }

    @Test
    void aNewInstallKeepsEverythingInMemoryUntilALocationIsSaved() throws Exception {
        try (Store memory = new Store((Path) null)) {
            StorageService first = new StorageService(memory, location);
            new SettingsService(memory, tmp.resolve("no.env")).setTheme("purple");   // e.g. set up before Storage
            assertThat(first.status()).containsEntry("file", null).containsEntry("chosen", false);
            Path target = tmp.resolve("docs").resolve("mine.db");

            assertThat(first.choose(target.toString())).containsEntry("copied", true).containsEntry("restart", false);

            assertThat(memory.file()).isEqualTo(target);   // carrying on in the file now
            assertThat(location.saved()).isEqualTo(target.toString());
            try (Store saved = new Store(target)) {
                assertThat(new SettingsService(saved, tmp.resolve("no.env")).theme().key()).isEqualTo("purple");
            }
        }
    }

    @Test
    void theLocationIsKeptInThePreferencesForEveryStart() {
        assertThat(location.current()).isEqualTo(StorageLocation.DEFAULT);   // nothing chosen yet
        location.save("C:\\Users\\me\\Documents\\x.db");
        assertThat(new StorageLocation(prefs).current()).isEqualTo("C:\\Users\\me\\Documents\\x.db");
    }
}
