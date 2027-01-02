package cn.paperfly.workbench;

import org.junit.Test;
import static org.junit.Assert.*;

public class DesktopSnapTriggerTest {
    @Test public void onlyTopCentreWindowOpensThePicker() {
        float w = 1920f, band = 200f;
        assertTrue(DesktopSnapTrigger.inTopCenterZone(w * .5f, 40f, w, band));
        assertTrue(DesktopSnapTrigger.inTopCenterZone(w * .42f, band, w, band));
        assertFalse(DesktopSnapTrigger.inTopCenterZone(w * .3f, 40f, w, band));
        assertFalse(DesktopSnapTrigger.inTopCenterZone(w * .1f, 40f, w, band));
        assertFalse(DesktopSnapTrigger.inTopCenterZone(w * .9f, 40f, w, band));
        assertFalse(DesktopSnapTrigger.inTopCenterZone(w * .5f, band + 1f, w, band));
        assertFalse(DesktopSnapTrigger.inTopCenterZone(w * .5f, band * 3f, w, band));
        assertFalse(DesktopSnapTrigger.inTopCenterZone(0f, 0f, 0f, 0f));
    }

    @Test public void triggerAndBarScaleWithScreenSize() {
        assertTrue(DesktopSnapTrigger.inTopCenterZone(600f, 80f, 1200f, 160f));
        assertTrue(DesktopSnapTrigger.inTopCenterZone(300f, 40f, 600f, 80f));
        assertFalse(DesktopSnapTrigger.inTopCenterZone(600f, 400f, 1200f, 160f));

        int[] origin = DesktopSnapTrigger.topBarOrigin(2136, 900, 151, 34, 50);
        assertEquals((2136 - 900) / 2, origin[0]);
        assertEquals(151 + 34, origin[1]);
        assertTrue("bar must sit in the top band, never the screen centre", origin[1] < 3200 / 4);
    }

    @Test public void widenedBandIsSymmetricAndClearOfEdgeThirds() {
        float w = 2136f, band = 24f;
        assertTrue("half-width must stay inside the 1/6 edge thirds",
                DesktopSnapTrigger.CENTER_HALF_FRACTION < 1f / 6f);
        assertTrue(DesktopSnapTrigger.inTopCenterZone(w * .35f, band, w, band));
        assertTrue(DesktopSnapTrigger.inTopCenterZone(w * .65f, band, w, band));
        assertFalse(DesktopSnapTrigger.inTopCenterZone(w * .33f, band, w, band));
        assertFalse(DesktopSnapTrigger.inTopCenterZone(w * .67f, band, w, band));
        assertFalse("vertical top band must not expand toward the screen centre",
                DesktopSnapTrigger.inTopCenterZone(w * .5f, band + 1f, w, band));
        assertTrue(DesktopSnapTrigger.reservesTopCenter(w * .35f - 1f, 2f, band, w, band));
        assertTrue(DesktopSnapTrigger.reservesTopCenter(w * .65f - 1f, 2f, band, w, band));
    }

    @Test public void reservationIsMirroredAndScalesWithScreenWidth() {
        float width = 800f, band = 24f;
        for (float scene : new float[]{1280f, 2136f, 3200f}) {
            float offset = scene * 0.08f;
            assertTrue(DesktopSnapTrigger.reservesTopCenter(
                    scene / 2f - offset - width / 2f, width, band, scene, band));
            assertTrue(DesktopSnapTrigger.reservesTopCenter(
                    scene / 2f + offset - width / 2f, width, band, scene, band));
            assertFalse(DesktopSnapTrigger.reservesTopCenter(
                    scene / 2f - scene * 0.2f - width / 2f, width, band, scene, band));
            assertFalse(DesktopSnapTrigger.reservesTopCenter(
                    scene / 2f + scene * 0.2f - width / 2f, width, band, scene, band));
        }
    }
}
