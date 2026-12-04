package cn.paperfly.workbench;

import org.junit.Test;
import static org.junit.Assert.*;

public class LiveCanvasPolicyTest {
    @Test public void honorApi37UsesLegacyDisplayForImeCompatibility(){
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("HONOR",37));
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("HONOR","HES-W00",37));
    }

    @Test public void xiaomiHyperOs4Api37DevicesUseLegacyDisplayForImeCompatibility(){
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Xiaomi","violin",37));
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Xiaomi","dali",37));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Xiaomi","uke",37));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Xiaomi","violin",36));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Xiaomi","dali",36));
    }

    @Test public void lenovoTb710fuApi35UsesLegacyDisplayForLocalIme(){
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB710FU",35));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB710FU",34));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB323FU",35));
    }

    @Test public void lenovoY900Api37KeepsVirtualDisplayDimensionsEqualToThePane(){
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("LENOVO","TB711FU",37,"com.goodnotesapp"));
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB711FU",37,"com.android.settings"));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB711FU",36));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB323FU",37));
    }

    @Test public void otherSupportedDevicesKeepStableCanvas(){
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo",36));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("vivo",37));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB323FU",36));
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Lenovo",30));
    }

    @Test public void ordinaryBilibiliOnY700Gen4UsesDisplayDimensionsMatchingItsCanvas(){
        assertFalse(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB322FC",36,"tv.danmaku.bili"));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB322FC",36,"tv.danmaku.bilibilihd"));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB322FC",36,"com.tencent.tmgp.pubgmhd"));
        assertTrue(LiveCanvasPolicy.stableCanvasAllowed("Lenovo","TB323FU",36,"tv.danmaku.bili"));
        assertTrue(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Lenovo","TB322FC",36,"tv.danmaku.bili"));
    }

    @Test public void bothBilibiliVariantsUseTheOptionalPerDisplaySizeOverride(){
        assertTrue(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Honor","HES-W00",37,"tv.danmaku.bilibilihd"));
        assertTrue(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi","violin",36,"tv.danmaku.bili"));
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi","violin",35,"tv.danmaku.bili"));
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi","violin",37,"com.tencent.mm"));
    }

    @Test public void pad7sProOverridesOnlyAppsVerifiedToFillItsPhysicalDisplay(){
        assertTrue(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi","violin",37,"com.quark.browser"));
        assertTrue(LiveCanvasPolicy.ignoreActivitySizeRestrictions("xiaomi","VIOLIN",37,"com.tencent.qqmusic"));
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi","violin",37,"com.aliyun.tongyi"));
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi","violin",37,"com.tencent.qqmusicpad"));
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi","violin",36,"com.quark.browser"));
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Xiaomi","piano",37,"com.tencent.qqmusic"));
        assertFalse(LiveCanvasPolicy.ignoreActivitySizeRestrictions("Honor","violin",37,"com.quark.browser"));
    }
}
