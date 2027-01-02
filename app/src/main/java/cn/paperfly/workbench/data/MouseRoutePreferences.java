package cn.paperfly.workbench.data;

import android.content.SharedPreferences;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Local routing preference, independent of mouse speed and saved workspaces. */
public final class MouseRoutePreferences {
    private static final String KEY = "mouse_route";
    private static final String DIRECT = "1:direct", FORWARD = "1:forward";
    private final Consumer<String> write;
    private boolean direct = true;
    private boolean protectedData;

    public MouseRoutePreferences(SharedPreferences prefs) {
        this(() -> prefs.getString(KEY, null), value -> prefs.edit().putString(KEY, value).apply());
    }

    MouseRoutePreferences(Supplier<String> read, Consumer<String> write) {
        this.write = write;
        try {
            String value = read.get();
            direct = !FORWARD.equals(value);
            protectedData = value != null && !DIRECT.equals(value) && !FORWARD.equals(value);
        } catch (RuntimeException unreadable) {
            protectedData = true;
        }
    }

    public boolean direct() { return direct; }

    /** Zero releases only the current session's temporary mouse associations. */
    public int target(int activeOutput) { return direct && activeOutput > 0 ? activeOutput : 0; }

    public boolean select(boolean preferDirect) {
        direct = preferDirect;
        if (protectedData) return false;
        try {
            write.accept(direct ? DIRECT : FORWARD);
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
