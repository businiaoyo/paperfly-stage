package cn.paperfly.workbench;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Persisted visibility options for the PC desktop taskbar's left status line. */
final class DesktopStatusPreferences {
    static final String PREF_KEY = "desktop_status_options";

    static final class Options {
        static final Options DEFAULT = new Options(true, true, false);
        final boolean showReady;
        final boolean showPower;
        final boolean showNetwork;

        Options(boolean showReady, boolean showPower, boolean showNetwork) {
            this.showReady = showReady;
            this.showPower = showPower;
            this.showNetwork = showNetwork;
        }

        Options with(int index, boolean value) {
            if (index == 0) return new Options(value, showPower, showNetwork);
            if (index == 1) return new Options(showReady, value, showNetwork);
            return new Options(showReady, showPower, value);
        }

        String summary() {
            List<String> names = new ArrayList<>();
            if (showReady) names.add("桌面就绪");
            if (showPower) names.add("功耗温度");
            if (showNetwork) names.add("实时网速");
            return names.isEmpty() ? "仅显示开始图标" : String.join(" · ", names);
        }
    }

    private DesktopStatusPreferences() {}

    static Options fromStored(String raw) {
        if (raw == null || raw.isEmpty()) return Options.DEFAULT;
        String[] parts = raw.split(",");
        if (parts.length != 3) return Options.DEFAULT;
        return new Options(!"0".equals(parts[0]), !"0".equals(parts[1]), "1".equals(parts[2]));
    }

    static String encode(Options options) {
        return (options.showReady ? "1" : "0") + ","
                + (options.showPower ? "1" : "0") + ","
                + (options.showNetwork ? "1" : "0");
    }

    /** Compose the single status line; an empty result means icon-only. */
    static String compose(Options options, String countText, String powerSummary, String networkText) {
        List<String> parts = new ArrayList<>();
        if (options.showReady && notEmpty(countText)) parts.add(countText);
        if (options.showPower && notEmpty(powerSummary)) parts.add(powerSummary);
        if (options.showNetwork && notEmpty(networkText)) parts.add(networkText);
        return String.join(" · ", parts);
    }

    static String formatSpeed(float rxKbps, float txKbps) {
        if (rxKbps < 0 || txKbps < 0) return "";
        return "↓" + rate(rxKbps) + " ↑" + rate(txKbps);
    }

    private static String rate(float kbps) {
        if (kbps >= 1024) return String.format(Locale.US, "%.1f MB/s", kbps / 1024f);
        return String.format(Locale.US, "%.0f KB/s", Math.max(0f, kbps));
    }

    private static boolean notEmpty(String value) {
        return value != null && !value.isEmpty();
    }
}
