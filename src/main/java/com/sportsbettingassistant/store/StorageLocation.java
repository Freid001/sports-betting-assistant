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
        Preferences now = Preferences.userRoot().node(NODE);
        moveFrom(Preferences.userRoot(), OLD_NODE, now);
        return new StorageLocation(now);
    }

    /**
     * Where it's kept: under the publisher, then the app (freid001\sportsbettingassistant), so other apps of
     * freid001's sit beside it. (The Windows registry key: HKEY_CURRENT_USER\Software\JavaSoft\Prefs\freid001\...)
     */
    public static final String NODE = "freid001/sportsbettingassistant";
    /** Where it was kept before (com\sportsbettingassistant): moved across once. */
    static final String OLD_NODE = "com/sportsbettingassistant";

    /** Moves the location from the old place to {@code now} once (if it has none yet), then removes the old place. */
    static void moveFrom(Preferences root, String oldPath, Preferences now) {
        try {
            if (!root.nodeExists(oldPath)) {
                return;
            }
            Preferences old = root.node(oldPath);
            String v = old.get(KEY, null);
            if (v != null && now.get(KEY, null) == null) {
                now.put(KEY, v);
                now.flush();
            }
            old.remove(KEY);
            if (old.keys().length == 0 && old.childrenNames().length == 0) {
                Preferences parent = old.parent();
                old.removeNode();
                if (parent != null && parent != root && parent.keys().length == 0 && parent.childrenNames().length == 0) {
                    parent.removeNode();   // (com, if nothing else is in it)
                }
            }
            root.flush();
        } catch (BackingStoreException | IllegalStateException e) {
            // not moved: a location chosen again on the Settings page works the same
        }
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
     * Where the location is remembered, for the Settings page: ["System Registry" on every system, where], e.g.
     * ["System Registry",
     * "HKEY_CURRENT_USER\\Software\\JavaSoft\\Prefs\\freid001\\sportsbettingassistant"] (a Mac's or Linux's preferences file).
     */
    public static List<String> rememberedIn() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        return os.contains("win") ? List.of("System Registry", "HKEY_CURRENT_USER\\Software\\JavaSoft\\Prefs\\freid001\\sportsbettingassistant")
                : os.contains("mac") ? List.of("System Registry", "~/Library/Preferences/com.apple.java.util.prefs.plist")
                : List.of("System Registry", "~/.java/.userPrefs/freid001/sportsbettingassistant/prefs.xml");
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
