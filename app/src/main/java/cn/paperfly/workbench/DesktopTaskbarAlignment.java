package cn.paperfly.workbench;

/** Persisted taskbar icon alignment for the PC desktop mode. */
final class DesktopTaskbarAlignment {
    static final String PREF_KEY = "desktop_taskbar_alignment";
    static final String CENTER_NAME = "CENTER";
    static final String LEFT_NAME = "LEFT";

    private DesktopTaskbarAlignment() {}

    static boolean isLeft(String stored) { return LEFT_NAME.equals(stored); }

    static String label(String stored) { return isLeft(stored) ? "靠左" : "居中"; }
}
