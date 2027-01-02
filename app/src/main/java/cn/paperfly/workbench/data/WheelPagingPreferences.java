package cn.paperfly.workbench.data;

import android.content.Context;
import android.content.SharedPreferences;
import cn.paperfly.workbench.model.WheelPagingPolicy;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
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
 * read only in-memory maps without disk I/O or object allocation.
 */
public final class WheelPagingPreferences {
    public static final String PREFS_NAME = "wheel_paging_prefs";
    public static final String PREF_KEY = "app_wheel_paging";
    private static final int VERSION = 1;

    private static WheelPagingPreferences instance;

    private final Supplier<String> read;
    private final Consumer<String> write;
    private final Object lock = new Object();
    private final Map<String, Boolean> persisted = new HashMap<>();
    private final Map<String, Boolean> sessionOverrides = new HashMap<>();
    private boolean loaded;
    private boolean preloadScheduled;
    private boolean protectedData;

    public static synchronized WheelPagingPreferences get(Context context) {
        if (instance == null) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            instance = new WheelPagingPreferences(
                    () -> prefs.getString(PREF_KEY, null),
                    value -> prefs.edit().putString(PREF_KEY, value).apply(),
                    false);
        }
        return instance;
    }

    public static WheelPagingPreferences load(SharedPreferences prefs) {
        return new WheelPagingPreferences(
                () -> prefs.getString(PREF_KEY, null),
                value -> prefs.edit().putString(PREF_KEY, value).apply(),
                true);
    }

    WheelPagingPreferences(Supplier<String> read, Consumer<String> write) {
        this(read, write, true);
    }

    private WheelPagingPreferences(Supplier<String> read, Consumer<String> write, boolean eagerLoad) {
        this.read = read;
        this.write = write;
        if (eagerLoad) ensureLoaded();
    }

    /** Loads persisted overrides on a background executor so the UI/input path never touches disk. */
    public void preload(Executor executor) {
        synchronized (lock) {
            if (loaded || preloadScheduled) return;
            preloadScheduled = true;
        }
        if (executor != null) {
            executor.execute(this::ensureLoaded);
        } else {
            ensureLoaded();
        }
    }

    /**
     * Zero-allocation, non-blocking lookup safe for the mouse scroll hot path.
     * Falls back to {@link WheelPagingPolicy#isDefaultEnabled(String)} when no override is set.
     */
    public boolean enabled(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        synchronized (lock) {
            if (!sessionOverrides.isEmpty()) {
                Boolean session = sessionOverrides.get(pkg);
                if (session != null) return session;
            }
            if (!persisted.isEmpty()) {
                Boolean saved = persisted.get(pkg);
                if (saved != null) return saved;
            }
        }
        return WheelPagingPolicy.isDefaultEnabled(pkg);
    }

    public boolean isOverridden(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return enabled(pkg) != WheelPagingPolicy.isDefaultEnabled(pkg);
    }

    public boolean isProtectedData() {
        synchronized (lock) {
            return protectedData;
        }
    }

    /**
     * Updates the per-package override for the current session and persists it when storage is
     * writable and not protected. Matching the default removes the redundant override entry.
     *
     * @return {@code true} if persisted cleanly, {@code false} when the input was invalid, disk
     *         data is damaged/from a newer version (preserved), or write failed.
     */
    public boolean set(String pkg, boolean enabled) {
        if (pkg == null || pkg.isEmpty()) return false;
        ensureLoaded();
        boolean matchesDefault = enabled == WheelPagingPolicy.isDefaultEnabled(pkg);
        Map<String, Boolean> candidate;
        synchronized (lock) {
            sessionOverrides.put(pkg, enabled);
            if (protectedData) return false;
            candidate = new LinkedHashMap<>(persisted);
            if (matchesDefault) candidate.remove(pkg);
            else candidate.put(pkg, enabled);
        }
        try {
            String encoded = encode(candidate);
            write.accept(encoded);
            synchronized (lock) {
                if (matchesDefault) persisted.remove(pkg);
                else persisted.put(pkg, enabled);
                Boolean latest = sessionOverrides.get(pkg);
                if (latest != null && latest == enabled) {
                    sessionOverrides.remove(pkg);
                }
            }
            return true;
        } catch (JSONException | RuntimeException failed) {
            return false;
        }
    }

    /** Restores a single package to its default wheel-paging state. */
    public boolean reset(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return set(pkg, WheelPagingPolicy.isDefaultEnabled(pkg));
    }

    /** Restores all packages to their default wheel-paging state. */
    public boolean resetAll() {
        ensureLoaded();
        synchronized (lock) {
            if (protectedData) {
                sessionOverrides.clear();
                persisted.clear();
                return false;
            }
            sessionOverrides.clear();
            for (String key : persisted.keySet()) {
                sessionOverrides.put(key, WheelPagingPolicy.isDefaultEnabled(key));
            }
        }
        try {
            String encoded = encode(Map.of());
            write.accept(encoded);
            synchronized (lock) {
                persisted.clear();
                sessionOverrides.clear();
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
