package com.sportsbettingassistant.store;

import java.util.prefs.Preferences;

/** For tests in other packages: StorageLocation's one-time move (package-private). */
public final class StorageLocationAccess {
    private StorageLocationAccess() {
    }

    public static void moveFrom(Preferences root, String oldPath, Preferences now) {
        StorageLocation.moveFrom(root, oldPath, now);
    }
}
