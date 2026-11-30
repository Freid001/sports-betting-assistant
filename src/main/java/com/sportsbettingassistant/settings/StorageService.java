package com.sportsbettingassistant.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.sportsbettingassistant.store.StorageLocation;
import com.sportsbettingassistant.store.Store;

/**
 * Settings page's Storage card (step 1 of setting up the app): which database file everything is kept in, the
 * settings themselves included.
 * <p>
 * The path of the .db file is remembered outside that file, in Java's per-user preferences (the Windows registry;
 * see StorageLocation), and read at startup. Until a location is chosen the app counts as not set up: the other
 * pages stay hidden and Settings asks for it first.
 * <p>
 * Choosing a new file copies the data there (a consistent copy of the live database; the old file is left as it
 * is) and carries on in it straight away. Choosing a database that's already there is used as it is, from the next
 * start (the app's in-memory state has to be read from it).
 */
@Service
public class StorageService {

    private final Store store;
    private final StorageLocation location;

    @org.springframework.beans.factory.annotation.Autowired
    public StorageService(Store store) {
        this(store, StorageLocation.forUser());
    }

    /** {@code location}: where the choice is remembered (tests use a throwaway one). */
    StorageService(Store store, StorageLocation location) {
        this.store = store;
        this.location = location;
    }

    /** A location has been chosen on the Settings page (a new install asks for one first). */
    public boolean chosen() {
        return saved() != null;
    }

    /**
     * {file (in use now), size, modified, chosen, next (an existing database picked, used from the next start),
     * suggested (a path to offer when nothing's chosen yet)}.
     */
    public Map<String, Object> status() {
        Path now = store.file() == null ? null : store.file().toAbsolutePath().normalize();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("file", now == null ? null : now.toString());   // null: in memory, nothing saved to a file yet
        out.put("size", now == null ? -1 : size(now));
        out.put("modified", now == null ? null : modified(now));
        String saved = saved();
        out.put("chosen", saved != null);
        out.put("registry", StorageLocation.rememberedIn().get(0));      // where the location's kept: "System Registry"
        out.put("registryKey", StorageLocation.rememberedIn().get(1));   // and its key (or file)
        Path next = saved == null ? now : Path.of(saved).toAbsolutePath().normalize();
        out.put("next", next == null || next.equals(now) ? null : next.toString());
        out.put("suggested", Path.of(System.getProperty("user.home"), "Documents", "Sports Betting Assistant",
                "sports-betting-assistant.db").toString());
        return out;
    }

    private org.springframework.context.ApplicationEventPublisher events;   // Clear Data: tells the live data to forget

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEvents(org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
    }

    /**
     * Clear Data: empties everything but the keys, settings, call counts and favourites, now (a backup copy first;
     * see Store.clearData; no backup copy). Returns the status.
     */
    public Map<String, Object> clear() {
        store.clearData();
        if (events != null) {
            events.publishEvent(new Store.DataCleared(null));
        }
        return new LinkedHashMap<>(status());
    }

    /**
     * Keeps everything in this .db file from now on. The file in use: just remembered. A new file: the data is copied
     * there and the app carries on in it now. An existing database: used as it is from the next start.
     * Returns {file, copied, existing, restart}.
     */
    public Map<String, Object> choose(String to) {
        if (to == null || to.isBlank()) {
            throw new IllegalArgumentException("Type the full path of the database file, ending in .db.");
        }
        Path target;
        try {
            target = Path.of(to.trim().replace("\"", "")).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("That isn't a valid file path: " + e.getMessage());
        }
        if (Files.isDirectory(target)) {
            throw new IllegalArgumentException("That's a folder: add a file name ending in .db, e.g. "
                    + target.resolve("sports-betting-assistant.db"));
        }
        String name = target.getFileName() == null ? "" : target.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (!(name.endsWith(".db") || name.endsWith(".sqlite") || name.endsWith(".sqlite3"))) {
            throw new IllegalArgumentException("Give the full path of the database file, ending in .db.");
        }
        Path now = store.file() == null ? null : store.file().toAbsolutePath().normalize();
        boolean same = target.equals(now);
        boolean existing = !same && Files.exists(target);
        boolean copied = false;
        if (!same && !existing) {
            try {
                Files.createDirectories(target.getParent());
            } catch (IOException e) {
                throw new IllegalArgumentException("Couldn't make the folder " + target.getParent() + ": " + e.getMessage());
            }
            store.update("VACUUM INTO ?", target.toString());   // a consistent copy of the live database
            copied = true;
        }
        location.save(target.toString());
        // nothing saved to a file yet (a new install, or after Delete Local Storage) and an existing database picked:
        // it's opened now, so its data (keys, settings, matches...) is there straight away, no restart
        boolean openNow = existing && now == null;
        if (copied || openNow) {
            store.switchTo(target);   // (copied: the same data, so the app carries on in it with no restart)
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("file", target.toString());
        out.put("copied", copied);
        out.put("existing", existing);
        out.put("restart", existing && !openNow);
        out.put("opened", openNow);
        out.put("old", copied && now != null ? now.toString() : null);
        return out;
    }

    /**
     * Delete Local Storage: a blank restart, as if the app had just been downloaded. The database file is removed and
     * its location forgotten (the registry entry), so setup asks for both again: keys, settings, bets, favourites,
     * odds and stats all go. Can't be undone.
     */
    public Map<String, Object> delete() {
        store.wipe();
        location.forget();
        return status();
    }

    /** The app's folder and file name in a place, e.g. Documents\Sports Betting Assistant\sports-betting-assistant.db. */
    static final String FOLDER = "Sports Betting Assistant", FILE = "sports-betting-assistant.db";

    /**
     * The quick places to keep the data, for Storage's choices: Documents (recommended), and OneDrive if this computer
     * has it (synced, so it's backed up). Each: {name, file (the .db's full path), exists (already a database there)}.
     */
    public java.util.List<Map<String, Object>> places() {
        Path home = Path.of(System.getProperty("user.home"));
        java.util.List<Map<String, Object>> out = new java.util.ArrayList<>();
        place(out, "Documents", home.resolve("Documents"), true);
        String od = System.getenv("OneDrive");
        Path oneDrive = od != null && !od.isBlank() ? Path.of(od) : home.resolve("OneDrive");
        place(out, "OneDrive", oneDrive, false);
        return out;
    }

    /** OneDrive's place: its Documents folder (where you'd look for it), or OneDrive itself if it has none. */
    static Path oneDriveBase(Path oneDrive) {
        Path docs = oneDrive.resolve("Documents");
        return Files.isDirectory(docs) ? docs : oneDrive;
    }

    private static void place(java.util.List<Map<String, Object>> out, String name, Path base, boolean always) {
        if (!always && !Files.isDirectory(base)) {
            return;   // (no OneDrive on this computer)
        }
        if ("OneDrive".equals(name)) {
            base = oneDriveBase(base);   // OneDrive\Documents\Sports Betting Assistant
        }
        Path file = base.resolve(FOLDER).resolve(FILE);
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("name", name);
        p.put("file", file.toString());
        p.put("exists", Files.isRegularFile(file));
        out.add(p);
    }

    /**
     * The in-app folder browser ("Somewhere else…"): a folder's subfolders and .db files (hidden ones left out), its
     * parent, and this computer's drives. {@code dir} blank: the home folder. The app only listens on this computer
     * (127.0.0.1), so only you can see these.
     */
    public Map<String, Object> folders(String dir) {
        Path d = dir == null || dir.isBlank() ? Path.of(System.getProperty("user.home")) : Path.of(dir.trim()).toAbsolutePath().normalize();
        if (!Files.isDirectory(d)) {
            throw new IllegalArgumentException("That folder doesn't exist: " + d);
        }
        java.util.List<String> folders = new java.util.ArrayList<>(), files = new java.util.ArrayList<>();
        try (var list = Files.list(d)) {
            list.forEach(p -> {
                String n = p.getFileName().toString();
                try {
                    if (n.startsWith(".") || n.startsWith("$") || Files.isHidden(p)) {
                        return;
                    }
                } catch (IOException e) {
                    return;
                }
                if (Files.isDirectory(p)) {
                    folders.add(n);
                } else if (n.toLowerCase(java.util.Locale.ROOT).endsWith(".db")) {
                    files.add(n);
                }
            });
        } catch (IOException | SecurityException e) {
            throw new IllegalArgumentException("Couldn't open " + d + ": " + e.getMessage());
        }
        folders.sort(String.CASE_INSENSITIVE_ORDER);
        files.sort(String.CASE_INSENSITIVE_ORDER);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dir", d.toString());
        out.put("parent", d.getParent() == null ? null : d.getParent().toString());
        out.put("folders", folders);
        out.put("files", files);
        java.util.List<String> roots = new java.util.ArrayList<>();
        for (java.io.File r : java.io.File.listRoots()) {
            roots.add(r.getPath());
        }
        out.put("roots", roots);
        out.put("home", System.getProperty("user.home"));
        return out;
    }

    /** New folder (the folder browser): {@code name} made in {@code dir}; returns its path. */
    public String newFolder(String dir, String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || n.matches(".*[\\\\/:*?\"<>|].*") || n.equals(".") || n.equals("..")) {
            throw new IllegalArgumentException("A folder name can't be empty or have \\ / : * ? \" < > | in it.");
        }
        Path d = Path.of(dir.trim());
        if (!Files.isDirectory(d)) {
            throw new IllegalArgumentException("That folder doesn't exist: " + d);
        }
        try {
            return Files.createDirectories(d.resolve(n)).toString();
        } catch (IOException e) {
            throw new IllegalArgumentException("Couldn't make the folder: " + e.getMessage());
        }
    }

    /** A picked file name without .db (or .sqlite) gets .db added. */
    static String withDb(String path) {
        String low = path.toLowerCase(java.util.Locale.ROOT);
        return low.endsWith(".db") || low.endsWith(".sqlite") || low.endsWith(".sqlite3") ? path : path + ".db";
    }

    /** The location remembered, or null if none has been chosen. */
    String saved() {
        return location.saved();
    }

    private static long size(Path p) {
        try {
            long n = Files.size(p);
            Path wal = Path.of(p + "-wal");
            return n + (Files.exists(wal) ? Files.size(wal) : 0);
        } catch (IOException e) {
            return -1;
        }
    }

    private static String modified(Path p) {
        try {
            Instant a = Files.getLastModifiedTime(p).toInstant();
            Path wal = Path.of(p + "-wal");
            if (Files.exists(wal)) {
                Instant b = Files.getLastModifiedTime(wal).toInstant();
                a = b.isAfter(a) ? b : a;
            }
            return a.toString();
        } catch (IOException e) {
            return null;
        }
    }
}
