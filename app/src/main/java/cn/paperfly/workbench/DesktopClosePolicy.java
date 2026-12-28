package cn.paperfly.workbench;

/** User-selectable behaviour of the close button in PC desktop mode. */
enum DesktopClosePolicy {
    FORCE_STOP,
    RETURN_TO_SYSTEM;

    static final String PREF_KEY = "desktop_close_policy";

    /** Unknown or legacy values default to force-stop, matching the PC desktop close semantics. */
    static DesktopClosePolicy fromStored(String value) {
        return RETURN_TO_SYSTEM.name().equals(value) ? RETURN_TO_SYSTEM : FORCE_STOP;
    }

    String label() {
        return this == FORCE_STOP ? "强停并关闭 · 清理后台" : "交还系统原屏 · 继续运行";
    }
}
