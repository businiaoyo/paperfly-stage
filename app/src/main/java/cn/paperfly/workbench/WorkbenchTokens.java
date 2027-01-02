package cn.paperfly.workbench;

/** Shared Monochrome Silver frosted palette (v2.3.0 heritage: luminous glass, fog-white active capsules, restrained accents). */
final class WorkbenchTokens {
    // Gentle scrim so the live workbench stays bright and visible behind the floating menu.
    static final int SCRIM = 0x4206080c;
    static final int PAGE_SCRIM = 0xff0d0f15;
    static final int PAGE_BG_TOP = 0xff14171f, PAGE_BG_BOTTOM = 0xff0d0f15, PAGE_SIDEBAR = 0xff0b0d13;
    static final int SURFACE = 0xff161920;
    static final int MENU_TOP = 0xe21d2028, MENU_BOTTOM = 0xee11141a;
    static final int PANEL_TOP = 0xf4161920, PANEL_BOTTOM = 0xfa0f1117;
    static final int POPOVER_TOP = 0xe81b1e26, POPOVER_BOTTOM = 0xf211141a;
    static final int RIM = 0x36ffffff, HIGHLIGHT = 0x26ffffff;

    // Frosted tonal hierarchy (cool dark graphite + mist white translucency)
    static final int GROUP = 0x10ffffff;
    static final int ELEVATED = 0x17ffffff;
    static final int ACTIVE_TILE = 0x24ffffff;
    static final int SEG_TRACK = 0x45000000;
    static final int PILL_ACTIVE = 0xfff2f4f7;
    static final int SLIDER_WELL = 0x38000000;
    static final int TRACK = 0x45000000;
    static final int HAIRLINE = 0x16ffffff;

    // Mist white foreground & luminous silver-white active surface
    static final int INK = 0xfff5f6f8;
    static final int SECONDARY = 0xbceef2fa;
    static final int TERTIARY = 0x99d8e0ec;
    static final int ACCENT = 0xfff2f4f7, ACCENT_BOTTOM = 0xffe9edf4, ON_ACCENT = 0xff12151c;
    static final int ON_ACCENT_SUB = 0xb412151c;

    // High-contrast switches: emerald green on dark surfaces, inverted dark track on white active hero cards
    static final int SWITCH_ON_TRACK = 0xff5ce0a0, SWITCH_ON_THUMB = 0xff101418;
    static final int SWITCH_OFF_TRACK = 0x2cffffff, SWITCH_OFF_THUMB = 0xffb6bfcc;
    static final int SWITCH_INV_ON_TRACK = 0xff181c23, SWITCH_INV_ON_THUMB = 0xfff2f4f7;

    // Status & subtle semantic accents (scope blue, live emerald, linked-disable amber, destructive muted red)
    static final int SUCCESS = 0xff5ce0a0, SUCCESS_BG = 0x245ce0a0;
    static final int INFO = 0xffbfe6fb, INFO_BG = 0x247bc9f0;
    static final int WARN = 0xfff6c76d, WARN_BG = 0x22f6c76d, WARN_RIM = 0x5cf6c76d;
    static final int DANGER = 0xffff8a80, DANGER_BG = 0x22ff6e64;

    static final int CAPSULE = 999, PANEL_RADIUS = 26, GROUP_RADIUS = 18, CARD_RADIUS = 15, CONTROL_RADIUS = 12;
    static final int MIN_SP = 12, TITLE_SP = 17;
    static final int SLIDE_MS = 220;

    private WorkbenchTokens() {}
}
