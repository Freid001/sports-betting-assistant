package io.github.freid001.sportsbettingassistant.support;

import java.nio.file.Path;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.repository.BettingSchema;

/** A fresh database in a test's temporary folder (close it after the test so the folder can be deleted). */
public final class TempStore {

    private TempStore() {
    }

    public static Store in(Path dir) {
        return new Store(dir.resolve("test.db"), new BettingSchema());
    }
}
