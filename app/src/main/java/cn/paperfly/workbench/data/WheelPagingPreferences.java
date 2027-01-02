package cn.paperfly.workbench.data;

import android.content.Context;
import android.content.SharedPreferences;
import cn.paperfly.workbench.model.WheelPagingPolicy;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Per-package physical mouse wheel-paging overrides, independent of saved workspace combinations
 * and external display touchpad scroll preferences.
 *
 * <p>Uses a versioned JSON document with strict damaged/future-version protection so unknown
 * on-disk data is preserved while changes still apply for the current session. Hot-path lookups
 * read only in-memory maps without disk I/O or object allocation, and conservatively return
 * {@code false} until background preload finishes so user-disabled defaults are never hijacked.
 */
public final class WheelPagingPreferences {
    public static final String PREFS_NAME = "wheel_paging_prefs";
    public static final String PREF_KEY = "app_wheel_paging";
    private static final int VERSION = 1;

    private static WheelPagingPreferences instance;

    private final Supplier<String> read;
    private final Consumer<String> write;
    private final Executor ioExecutor;
    private final Object lock = new Object();
    private final Map<String, Boolean> persisted = new HashMap<>();
    private final Map<String, Boolean> sessionOverrides = new HashMap<>();
    private final Map<String, Boolean> pendingWrites = new LinkedHashMap<>();
    private boolean pendingResetAll;
    private boolean loaded;
    private boolean preloadScheduled;
    private boolean flushScheduled;
    private boolean protectedData;

    public static synchronized WheelPagingPreferences get(Context context) {
        if (instance == null) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            Executor serialIo = Executors.newSingleThreadExecutor(task -> {
                Thread thread = new Thread(task, "wheel-paging-prefs");
                thread.setDaemon(true);
                return thread;
            });
            instance = new WheelPagingPreferences(
                    () -> prefs.getString(PREF_KEY, null),
                    value -> prefs.edit().putString(PREF_KEY, value).apply(),
                    false,
                    serialIo);
        }
        return instance;
    }

    public static WheelPagingPreferences load(SharedPreferences prefs) {
        return new WheelPagingPreferences(
                () -> prefs.getString(PREF_KEY, null),
                value -> prefs.edit().putString(PREF_KEY, value).apply(),
                true,
                null);
    }

    WheelPagingPreferences(Supplier<String> read, Consumer<String> write) {
        this(read, write, true, null);
    }

    WheelPagingPreferences(Supplier<String> read, Consumer<String> write,
                           boolean eagerLoad, Executor ioExecutor) {
        this.read = read;
        this.write = write;
        this.ioExecutor = ioExecutor;
        if (eagerLoad) ensureLoaded();
    }

    /** Loads persisted overrides on a background serial executor so the UI/input path never touches disk. */
    public void preload(Executor executor) {
        Executor target;
        synchronized (lock) {
            if (loaded || preloadScheduled) return;
            preloadScheduled = true;
            target = ioExecutor != null ? ioExecutor : executor;
        }
        if (target != null) {
            target.execute(this::ensureLoaded);
        } else {
            ensureLoaded();
        }
    }

    public boolean isLoaded() {
        synchronized (lock) {
            return loaded;
        }
    }

    /**
     * Zero-allocation, non-blocking lookup safe for the mouse scroll hot path.
     * Conservatively returns {@code false} until background preload completes (unless explicitly
     * toggled in the current session), then falls back to {@link WheelPagingPolicy#isDefaultEnabled(String)}.
     */
    public boolean enabled(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        synchronized (lock) {
            if (!sessionOverrides.isEmpty()) {
                Boolean session = sessionOverrides.get(pkg);
                if (session != null) return session;
            }
            if (!loaded) return false;
            if (!persisted.isEmpty()) {
                Boolean saved = persisted.get(pkg);
                if (saved != null) return saved;
            }
        }
        return WheelPagingPolicy.isDefaultEnabled(pkg);
    }

    public boolean isOverridden(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        synchronized (lock) {
            if (!loaded && !sessionOverrides.containsKey(pkg)) return false;
        }
        return enabled(pkg) != WheelPagingPolicy.isDefaultEnabled(pkg);
    }

    public boolean isProtectedData() {
        synchronized (lock) {
            return protectedData;
        }
    }

    /**
     * Updates the per-package override for the current session immediately in memory and persists
     * it asynchronously on the serial background executor (or synchronously when constructed
     * without an async executor). Never blocks the caller thread on disk reads when async.
     *
     * @return {@code true} if persisted cleanly or queued for background persistence, {@code false}
     *         when the input was invalid, disk data is known damaged/newer, or a synchronous write failed.
     */
    public boolean set(String pkg, boolean enabled) {
        if (pkg == null || pkg.isEmpty()) return false;
        boolean syncFlush;
        boolean scheduleIo = false;
        synchronized (lock) {
            sessionOverrides.put(pkg, enabled);
            if (loaded && protectedData) return false;
            pendingWrites.put(pkg, enabled);
            if (ioExecutor == null) {
                syncFlush = true;
            } else {
                syncFlush = false;
                if (!flushScheduled) {
                    flushScheduled = true;
                    scheduleIo = true;
                }
            }
        }
        if (syncFlush) {
            return flushPendingSync();
        }
        if (scheduleIo) {
            ioExecutor.execute(this::flushPendingOnIo);
        }
        return true;
    }

    /** Restores a single package to its default wheel-paging state. */
    public boolean reset(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return set(pkg, WheelPagingPolicy.isDefaultEnabled(pkg));
    }

    /** Restores all packages to their default wheel-paging state. */
    public boolean resetAll() {
        boolean syncFlush;
        boolean scheduleIo = false;
        synchronized (lock) {
            sessionOverrides.clear();
            for (String key : persisted.keySet()) {
                sessionOverrides.put(key, WheelPagingPolicy.isDefaultEnabled(key));
            }
            if (loaded && protectedData) {
                sessionOverrides.clear();
                persisted.clear();
                return false;
            }
            pendingWrites.clear();
            pendingResetAll = true;
            if (ioExecutor == null) {
                syncFlush = true;
            } else {
                syncFlush = false;
                if (!flushScheduled) {
                    flushScheduled = true;
                    scheduleIo = true;
                }
            }
        }
        if (syncFlush) {
            return flushPendingSync();
        }
        if (scheduleIo) {
            ioExecutor.execute(this::flushPendingOnIo);
        }
        return true;
    }

    private void flushPendingOnIo() {
        while (true) {
            flushPendingSync();
            synchronized (lock) {
                if (!pendingResetAll && pendingWrites.isEmpty()) {
                    flushScheduled = false;
                    return;
                }
            }
        }
    }

    private boolean flushPendingSync() {
        ensureLoaded();
        boolean resetAllRequested;
        Map<String, Boolean> batchWrites;
        Map<String, Boolean> candidate;
        synchronized (lock) {
            resetAllRequested = pendingResetAll;
            pendingResetAll = false;
            batchWrites = pendingWrites.isEmpty() ? Map.of() : new LinkedHashMap<>(pendingWrites);
            pendingWrites.clear();
            if (!resetAllRequested && batchWrites.isEmpty()) {
                return !protectedData;
            }
            if (protectedData) {
                if (resetAllRequested) {
                    sessionOverrides.clear();
                    persisted.clear();
                }
                return false;
            }
            candidate = resetAllRequested ? new LinkedHashMap<>() : new LinkedHashMap<>(persisted);
            for (Map.Entry<String, Boolean> entry : batchWrites.entrySet()) {
                String key = entry.getKey();
                boolean value = entry.getValue();
                if (value == WheelPagingPolicy.isDefaultEnabled(key)) {
                    candidate.remove(key);
                } else {
                    candidate.put(key, value);
                }
            }
        }
        try {
            String encoded = encode(candidate);
            write.accept(encoded);
            synchronized (lock) {
                if (resetAllRequested) {
                    persisted.clear();
                    for (Iterator<Map.Entry<String, Boolean>> it = sessionOverrides.entrySet().iterator(); it.hasNext();) {
                        Map.Entry<String, Boolean> entry = it.next();
                        if (!pendingWrites.containsKey(entry.getKey())
                                && !batchWrites.containsKey(entry.getKey())
                                && entry.getValue() == WheelPagingPolicy.isDefaultEnabled(entry.getKey())) {
                            it.remove();
                        }
                    }
                }
                for (Map.Entry<String, Boolean> entry : batchWrites.entrySet()) {
                    String key = entry.getKey();
                    boolean value = entry.getValue();
                    if (value == WheelPagingPolicy.isDefaultEnabled(key)) {
                        persisted.remove(key);
                    } else {
                        persisted.put(key, value);
                    }
                    Boolean latest = sessionOverrides.get(key);
                    if (!pendingWrites.containsKey(key) && latest != null && latest == value) {
                        sessionOverrides.remove(key);
                    }
                }
            }
            return true;
        } catch (JSONException | RuntimeException failed) {
            return false;
        }
    }

    private void ensureLoaded() {
        synchronized (lock) {
            if (loaded) return;
        }
        Map<String, Boolean> decoded = new HashMap<>();
        boolean damaged = false;
        try {
            String raw = read.get();
            if (raw != null) {
                decode(raw, decoded);
            }
        } catch (JSONException | RuntimeException error) {
            decoded.clear();
            damaged = true;
        }
        synchronized (lock) {
            if (!loaded) {
                loaded = true;
                protectedData = damaged;
                if (!damaged) persisted.putAll(decoded);
            }
        }
    }

    private static String encode(Map<String, Boolean> overrides) throws JSONException {
        JSONObject apps = new JSONObject();
        for (Map.Entry<String, Boolean> entry : overrides.entrySet()) {
            apps.put(entry.getKey(), entry.getValue());
        }
        return new JSONObject().put("version", VERSION).put("apps", apps).toString();
    }

    private static void decode(String raw, Map<String, Boolean> out) throws JSONException {
        JSONTokener input = new JSONTokener(raw);
        Object parsed = input.nextValue();
        if (!(parsed instanceof JSONObject root) || input.nextClean() != 0
                || !Integer.valueOf(VERSION).equals(root.get("version"))) {
            throw new JSONException("Unsupported wheel paging preferences schema");
        }
        Object rawApps = root.get("apps");
        if (!(rawApps instanceof JSONObject apps)) {
            throw new JSONException("Invalid wheel paging apps map");
        }
        for (Iterator<String> keys = apps.keys(); keys.hasNext();) {
            String key = keys.next();
            if (key == null || key.isEmpty()) {
                throw new JSONException("Empty package key");
            }
            Object value = apps.get(key);
            if (!(value instanceof Boolean boolVal)) {
                throw new JSONException("Non-boolean wheel paging entry");
            }
            out.put(key, boolVal);
        }
    }
}
