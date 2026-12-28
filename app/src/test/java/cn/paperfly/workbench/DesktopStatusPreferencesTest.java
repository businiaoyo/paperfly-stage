package cn.paperfly.workbench;

import org.junit.Test;

import static org.junit.Assert.*;

public final class DesktopStatusPreferencesTest {
    @Test public void defaultsAndRoundTrip() {
        DesktopStatusPreferences.Options defaults = DesktopStatusPreferences.fromStored(null);
        assertTrue(defaults.showReady);
        assertTrue(defaults.showPower);
        assertFalse(defaults.showNetwork);
        assertEquals("桌面就绪 · 功耗温度", defaults.summary());

        DesktopStatusPreferences.Options custom = defaults.with(0, false).with(2, true);
        assertEquals("0,1,1", DesktopStatusPreferences.encode(custom));
        DesktopStatusPreferences.Options restored = DesktopStatusPreferences.fromStored("0,1,1");
        assertFalse(restored.showReady);
        assertTrue(restored.showPower);
        assertTrue(restored.showNetwork);
        assertEquals("功耗温度 · 实时网速", restored.summary());
    }

    @Test public void malformedStoredValueFallsBackToDefaults() {
        assertEquals(DesktopStatusPreferences.Options.DEFAULT.summary(),
                DesktopStatusPreferences.fromStored("garbage").summary());
        assertEquals("仅显示开始图标",
                DesktopStatusPreferences.fromStored("0,0,0").summary());
    }

    @Test public void composeRespectsEveryToggle() {
        assertEquals("3 窗可见 · -0.3W · 17.0°C · ↓12 KB/s ↑4 KB/s",
                DesktopStatusPreferences.compose(
                        new DesktopStatusPreferences.Options(true, true, true),
                        "3 窗可见", "-0.3W · 17.0°C", "↓12 KB/s ↑4 KB/s"));
        assertEquals("↓12 KB/s ↑4 KB/s",
                DesktopStatusPreferences.compose(
                        new DesktopStatusPreferences.Options(false, false, true),
                        "桌面就绪", "-0.3W · 17.0°C", "↓12 KB/s ↑4 KB/s"));
        assertEquals("", DesktopStatusPreferences.compose(
                new DesktopStatusPreferences.Options(false, false, false),
                "桌面就绪", "-0.3W · 17.0°C", "↓12 KB/s ↑4 KB/s"));
        assertEquals("3 窗可见", DesktopStatusPreferences.compose(
                new DesktopStatusPreferences.Options(true, true, true),
                "3 窗可见", "", ""));
    }

    @Test public void speedFormattingUsesBinaryUnitsAndRejectsUnavailable() {
        assertEquals("↓12 KB/s ↑4 KB/s", DesktopStatusPreferences.formatSpeed(12.4f, 3.6f));
        assertEquals("↓1.5 MB/s ↑0 KB/s", DesktopStatusPreferences.formatSpeed(1536f, 0f));
        assertEquals("", DesktopStatusPreferences.formatSpeed(-1, -1));
    }
}
