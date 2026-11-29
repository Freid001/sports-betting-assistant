package com.sportsbettingassistant.store;

import java.util.List;

import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * Where the database file is, as chosen on the Settings page (Storage). It can't be kept in the database it points
 * to, so it's kept in Java's per-user preferences: on Windows the registry
 * (HKEY_CURRENT_USER\Software\JavaSoft\Prefs\com\sportsbettingassistant, value store.file), on a Mac the
 * user's Java preferences (~/Library/Preferences), on Linux ~/.java/.userPrefs. Read at every start.
 */
public final class StorageLocation {

    /** Where the database goes until a location is chosen (relative to the folder the app runs in). */
    public static final String DEFAULT = "data/sports-betting-assistant.db";
    private static final String KEY = "store.file";

    private final Preferences prefs;

    /** {@code prefs}: where it's kept (tests use a throwaway node). */
    public StorageLocation(Preferences prefs) {
        this.prefs = prefs;
    }

    /** This computer user's location setting. */
    public static StorageLocation forUser() {
        return new StorageLocation(Preferences.userRoot().node("com/sportsbettingassistant"));
    }

    /** The database file to open: the one chosen, else the default. */
    public String current() {
        String s = saved();
        return s == null ? DEFAULT : s;
    }

    /** The location chosen on the Settings page, or null if none has been. */
    public String saved() {
        String v = prefs.get(KEY, null);
        return v == null || v.isBlank() ? null : v.trim();
    }

    /**
     * Where the location is remembered, for the Settings page: [what it's called, where], e.g. ["Windows Registry",
     * "HKEY_CURRENT_USER\\Software\\JavaSoft\\Prefs\\com\\sportsbettingassistant"] (a Mac's or Linux's preferences file).
     */
    public static List<String> rememberedIn() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        return os.contains("win") ? List.of("Windows Registry", "HKEY_CURRENT_USER\\Software\\JavaSoft\\Prefs\\com\\sportsbettingassistant")
                : os.contains("mac") ? List.of("Preferences", "~/Library/Preferences/com.apple.java.util.prefs.plist")
                : List.of("Preferences", "~/.java/.userPrefs/com/sportsbettingassistant/prefs.xml");
    }

    /** Forgets the location (Delete Local Storage): the next start is like a new install's. */
    public void forget() {
        prefs.remove(KEY);
        try {
            prefs.flush();
        } catch (BackingStoreException e) {
            throw new IllegalStateException("Couldn't forget the database location: " + e.getMessage(), e);
        }
    }

    /** Remembers the database file's location (used from now on, and at every start). */
    public void save(String file) {
        prefs.put(KEY, file);
        try {
            prefs.flush();
        } catch (BackingStoreException e) {
            throw new IllegalStateException("Couldn't remember the database location: " + e.getMessage(), e);
        }
    }
}
