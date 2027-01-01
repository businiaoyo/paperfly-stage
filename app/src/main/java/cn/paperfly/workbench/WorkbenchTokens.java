package cn.paperfly.workbench;

/** Shared two-tone menu palette (cool dark gray + mist white, optional muted red text for destructive close). */
final class WorkbenchTokens {
    static final int SCRIM = 0x6b06080c;
    static final int SURFACE = 0xff171a21;
    static final int MENU_TOP = SURFACE, MENU_BOTTOM = SURFACE;
    static final int PANEL_TOP = SURFACE, PANEL_BOTTOM = SURFACE;
    static final int POPOVER_TOP = SURFACE, POPOVER_BOTTOM = SURFACE;
    static final int RIM = 0x1affffff, HIGHLIGHT = 0x22ffffff;

    // Flat borderless tonal hierarchy (cool dark gray + mist white opacities)
    static final int GROUP = 0x0cffffff;
    static final int ELEVATED = 0x14ffffff;
    static final int ACTIVE_TILE = 0x1effffff;
    static final int SEG_TRACK = 0x0bffffff;
    static final int PILL_ACTIVE = 0x26ffffff;
    static final int SLIDER_WELL = 0x33000000;
    static final int TRACK = 0x42000000;
    static final int HAIRLINE = 0x12ffffff;

    // Mist white foreground & capsule active surface
    static final int INK = 0xfff4f6fa;
    static final int SECONDARY = 0xa8eef2fa;
    static final int TERTIARY = 0xff9aa5b5;
    static final int ACCENT = 0xffeef2f7, ACCENT_BOTTOM = 0xffeef2f7, ON_ACCENT = 0xff12151c;

    // Tonal switches: luminance flip + thumb position (no blue/green accent)
    static final int SWITCH_ON_TRACK = 0xffe6ecf5, SWITCH_ON_THUMB = 0xff14171f;
    static final int SWITCH_OFF_TRACK = 0x28ffffff, SWITCH_OFF_THUMB = 0xffb6bfcc;

    // Non-menu hardware/overlay status tokens kept separate from menu chrome
    static final int SUCCESS = 0xff5ce0a0, SUCCESS_BG = 0x245ce0a0;
    static final int INFO = SECONDARY, INFO_BG = ELEVATED;

    // Restrained low-saturation muted red text ONLY for genuinely destructive actions (neutral surface, no red fill)
    static final int DANGER = 0xffe58e88, DANGER_BG = ELEVATED;

    static final int CAPSULE = 999, PANEL_RADIUS = 26, GROUP_RADIUS = 18, CARD_RADIUS = 16, CONTROL_RADIUS = 12;
    static final int MIN_SP = 12, TITLE_SP = 17;
    static final int SLIDE_MS = 220;

    private WorkbenchTokens() {}
}
