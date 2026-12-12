package cn.paperfly.workbench;
import cn.paperfly.workbench.model.WorkspaceStyle;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RailGestureTest {
    @Test public void smallMovementRemainsTap(){RailGesture g=new RailGesture(8);g.begin(100,100);g.move(105,104);assertTrue(g.tap());assertFalse(g.dismiss(200,54,0,400));}
    @Test public void eitherDirectionCanDismiss(){for(int direction:new int[]{-1,1}){RailGesture g=new RailGesture(8);g.begin(100,100);g.move(100+direction*90,103);assertTrue(g.dismiss(200,54,0,400));assertFalse(g.tap());}}
    @Test public void verticalScrollCannotBecomeDismissalWhenFingerDrifts(){RailGesture g=new RailGesture(8);g.begin(100,100);g.move(104,125);g.move(250,300);assertEquals(RailGesture.VERTICAL,g.axis);assertFalse(g.dismiss(200,54,0,400));}
    @Test public void shortHorizontalDragIsNotTapOrDismissal(){RailGesture g=new RailGesture(8);g.begin(100,100);g.move(125,101);assertEquals(RailGesture.HORIZONTAL,g.axis);assertFalse(g.tap());assertFalse(g.dismiss(200,54,0,400));}
    @Test public void ambiguousDiagonalDoesNotTriggerTap(){RailGesture g=new RailGesture(8);g.begin(100,100);g.move(130,130);assertFalse(g.tap());assertFalse(g.dismiss(200,54,0,400));}
    @Test public void inwardMovementCanStartMergeWithoutLongPress(){
        RailGesture left=new RailGesture(8);left.begin(100,100);left.move(125,102);assertTrue(left.towardMain(false));assertFalse(left.towardMain(true));
        RailGesture right=new RailGesture(8);right.begin(300,100);right.move(275,102);assertTrue(right.towardMain(true));assertFalse(right.towardMain(false));
    }
    @Test public void outwardAndVerticalMovementStayOutsideMerge(){
        RailGesture outward=new RailGesture(8);outward.begin(100,100);outward.move(75,102);assertFalse(outward.towardMain(false));
        RailGesture vertical=new RailGesture(8);vertical.begin(100,100);vertical.move(102,130);assertFalse(vertical.towardMain(false));
    }
    @Test public void mergeProgressIsDirectionalAndBounded(){
        RailGesture g=new RailGesture(8);g.begin(100,100);g.move(250,102);assertEquals(.75f,g.mergeProgress(200,false),.0001f);assertEquals(0,g.mergeProgress(200,true),.0001f);
        g.move(500,102);assertEquals(1,g.mergeProgress(200,false),.0001f);
    }

    @Test public void portraitSwipeCanDismissBeforeReachingEitherScreenEdge() {
        for (int direction : new int[]{-1, 1}) {
            RailGesture gesture = new RailGesture(26);
            int start = direction < 0 ? 132 : 1148;
            gesture.begin(start, 1180);
            gesture.move(start + direction * 65, 1182);
            assertFalse(gesture.dismiss(217, 176, 0, 1280));
            gesture.move(start + direction * 117, 1183);
            assertTrue(gesture.dismiss(217, 176, 0, 1280));
        }
    }

    @Test public void plentifulRoomKeepsOrdinaryThresholdAndEdgeTapsKeepSlopProtection() {
        RailGesture gesture = new RailGesture(8);
        gesture.begin(260, 100);
        gesture.move(200, 100);
        assertFalse(gesture.dismiss(220, 70, 0, 400));
        gesture.move(189, 100);
        assertTrue(gesture.dismiss(220, 70, 0, 400));

        gesture.begin(13, 100);
        gesture.move(1, 100);
        assertFalse(gesture.dismiss(220, 70, 0, 400));
    }

    @Test public void topRailDownwardDragStartsMergeAndUpwardSwipeDismissesWithTopEdgeCap() {
        RailGesture merge = new RailGesture(8);
        merge.begin(200, 120);
        merge.move(202, 160);
        assertTrue(merge.towardMainHorizontalRail(false));
        assertFalse(merge.dismissHorizontalRail(300, 48, 0, false, 0));
        assertEquals(.2f, merge.mergeProgressHorizontalRail(200,false), .0001f);

        RailGesture scroll = new RailGesture(8);
        scroll.begin(200, 120);
        scroll.move(260, 122);
        assertEquals(RailGesture.HORIZONTAL, scroll.axis);
        assertFalse(scroll.towardMainHorizontalRail(false));
        assertFalse(scroll.dismissHorizontalRail(300, 48, 0, false, 0));

        RailGesture dismiss = new RailGesture(12);
        dismiss.begin(200, 110);
        dismiss.move(202, 60);
        assertFalse(dismiss.dismissHorizontalRail(320, 48, 0, false, 0));
        dismiss.move(202, 20);
        assertTrue(dismiss.dismissHorizontalRail(320, 48, 0, false, 0));
    }
    @Test public void bottomRailMergesUpwardAndDismissesOnlyOutwardBeforeTheScreenEdge() {
        RailGesture gesture = new RailGesture(8);
        gesture.begin(200, 760);
        gesture.move(203, 710);
        assertTrue(gesture.towardMainHorizontalRail(true));
        assertEquals(.25f, gesture.mergeProgressHorizontalRail(200, true), .0001f);
        assertFalse(gesture.dismissHorizontalRail(300, 48, 800, true, 0));

        gesture.begin(200, 760);
        gesture.move(260, 765);
        assertEquals(RailGesture.HORIZONTAL, gesture.axis);
        assertFalse(gesture.dismissHorizontalRail(300, 48, 800, true, 0));
        gesture.begin(200, 760);
        gesture.move(203, 780);
        assertFalse(gesture.towardMainHorizontalRail(true));
        assertFalse(gesture.dismissHorizontalRail(300, 48, 800, true, 0));
        gesture.move(203, 795);
        assertTrue(gesture.dismissHorizontalRail(300, 48, 800, true, 0));
    }

    @Test public void quickFlickDismissesBelowDistanceThresholdWhileSlowDragOrMicroMoveDoesNot() {
        RailGesture flick = new RailGesture(20);
        flick.begin(260, 400, 0);
        flick.move(230, 402, 16, true, false);
        flick.move(195, 403, 32, true, false);
        assertEquals(RailGesture.HORIZONTAL, flick.axis);
        assertFalse("Pure distance below threshold", flick.pastDismiss(440, 110, 0, 1200));
        assertTrue("Brisk flick should dismiss", flick.dismiss(440, 110, 0, 1200, 650));

        RailGesture slow = new RailGesture(20);
        slow.begin(260, 400, 0);
        slow.move(230, 402, 150, true, false);
        slow.move(195, 403, 300, true, false);
        assertFalse("Slow short drag must not dismiss", slow.dismiss(440, 110, 0, 1200, 650));

        RailGesture micro = new RailGesture(20);
        micro.begin(260, 400, 0);
        micro.move(235, 400, 10, true, false);
        assertFalse("Tiny fast twitch below minFlingDistance must not dismiss", micro.dismiss(440, 110, 0, 1200, 650));
    }

    @Test public void pauseBeforeReleaseOrReverseFlickCancelsDismissal() {
        RailGesture paused = new RailGesture(20);
        paused.begin(260, 400, 0);
        paused.move(195, 400, 25, true, false);
        paused.move(195, 400, 105, true, false);
        assertEquals(0f, paused.velocityX(), .001f);
        assertFalse("Holding finger still clears fling velocity", paused.dismiss(440, 110, 0, 1200, 650));

        RailGesture reversed = new RailGesture(20);
        reversed.begin(300, 400, 0);
        reversed.move(100, 400, 40, true, false);
        reversed.move(145, 400, 70, true, false);
        assertTrue("Still past distance threshold", reversed.pastDismiss(440, 110, 0, 1200));
        assertTrue("Velocity points back toward rail", reversed.velocityX() > 1000f);
        assertFalse("Brisk pull-back cancels dismissal", reversed.dismiss(440, 110, 0, 1200, 650));
    }

    @Test public void nonScrollableRailAcceptsNaturalDiagonalSwipeAndScrollableEliminatesDeadZone() {
        RailGesture nonScrollable = new RailGesture(20);
        nonScrollable.begin(200, 400, 0);
        nonScrollable.move(170, 434, 24, false, false);
        assertEquals(RailGesture.HORIZONTAL, nonScrollable.axis);
        assertTrue(nonScrollable.lockedOutward(false));

        RailGesture straightVertical = new RailGesture(20);
        straightVertical.begin(200, 400, 0);
        straightVertical.move(190, 445, 24, false, false);
        assertEquals(RailGesture.VERTICAL, straightVertical.axis);
        assertFalse(straightVertical.dismiss(440, 110, 0, 1200, 650));

        RailGesture obliqueScrollable = new RailGesture(20);
        obliqueScrollable.begin(200, 400, 0);
        obliqueScrollable.move(170, 425, 24, true, false);
        assertEquals("Previously stuck in 37.5-47.7 deg dead zone", RailGesture.HORIZONTAL, obliqueScrollable.axis);

        RailGesture topNonScrollable = new RailGesture(20);
        topNonScrollable.begin(300, 180, 0);
        topNonScrollable.move(334, 150, 24, false, true);
        assertEquals(RailGesture.VERTICAL, topNonScrollable.axis);
        assertTrue(topNonScrollable.lockedOutwardHorizontalRail(false));
    }

    @Test public void outwardLockPreventsPullBackFromHijackingIntoMergeAndSubtractsSlopJump() {
        RailGesture leftRail = new RailGesture(24);
        leftRail.begin(200, 400, 0);
        leftRail.move(174, 400, 16, true, false);
        assertEquals(RailGesture.HORIZONTAL, leftRail.axis);
        assertEquals(-2f, leftRail.dragDx(), .01f);
        assertTrue(leftRail.lockedOutward(false));
        leftRail.move(215, 400, 40, true, false);
        assertFalse("Pulling past start must not flip to inward merge", leftRail.towardMain(false));

        RailGesture rightRail = new RailGesture(24);
        rightRail.begin(900, 400, 0);
        rightRail.move(926, 400, 16, true, false);
        assertTrue(rightRail.lockedOutward(true));
        rightRail.move(885, 400, 40, true, false);
        assertFalse(rightRail.towardMain(true));

        RailGesture topRail = new RailGesture(24);
        topRail.begin(300, 180, 0);
        topRail.move(300, 154, 16, true, true);
        assertEquals(-2f, topRail.dragDy(), .01f);
        assertTrue(topRail.lockedOutwardHorizontalRail(false));
        topRail.move(300, 195, 40, true, true);
        assertFalse(topRail.towardMainHorizontalRail(false));
    }

    @Test public void bottomRailFlicksOutwardAndCancelsOnPullback() {
        RailGesture gesture = new RailGesture(20);
        gesture.begin(300, 950, 0);
        gesture.sample(300, 990, 15);
        gesture.move(300, 1015, 30, true, true);
        assertTrue(gesture.lockedOutwardHorizontalRail(true));
        assertFalse(gesture.pastDismissHorizontalRail(360, 100, 1300, true));
        assertTrue(gesture.dismissHorizontalRail(360, 100, 1300, true, 650));
        gesture.move(300, 1120, 50, true, true);
        gesture.move(300, 1070, 70, true, true);
        assertTrue(gesture.pastDismissHorizontalRail(360, 100, 1300, true));
        assertFalse(gesture.dismissHorizontalRail(360, 100, 1300, true, 650));
        gesture.move(300, 910, 90, true, true);
        assertFalse(gesture.towardMainHorizontalRail(true));
    }

    @Test public void topRailQuickFlickAndHistoricalSamplesWorkAccurately() {
        RailGesture topFlick = new RailGesture(20);
        topFlick.begin(300, 220, 0);
        topFlick.sample(300, 200, 10);
        topFlick.sample(300, 175, 20);
        topFlick.move(300, 155, 30, true, true);
        assertEquals(RailGesture.VERTICAL, topFlick.axis);
        assertTrue(topFlick.velocityY() < -2000f);
        assertTrue(topFlick.dismissHorizontalRail(360, 100, 0, false, 650));
    }

    @Test public void allRailsReorderAtHalfACardInAllStyles() {
        for (WorkspaceStyle.PhoneRailPosition position : WorkspaceStyle.PhoneRailPosition.values()) {
            for (int mode : new int[]{WorkspaceStyle.CARDS_DEFAULT, WorkspaceStyle.CARDS_COMPACT, WorkspaceStyle.CARDS_ICONS}) {
                WorkspaceStyle style = new WorkspaceStyle(0,0,0,112,190,.19f,false,mode,1f,"",0,true,position);
                StageLayout layout = new StageLayout(1080,2400,2.625f,false,5,style);
                boolean horizontal = layout.horizontalRail();
                assertEquals(position != WorkspaceStyle.PhoneRailPosition.SIDE, horizontal);
                float spacing = layout.railItem();
                StageLayout.Bounds first = layout.target(1,0), second = layout.target(2,0);
                assertEquals(spacing, horizontal ? second.left-first.left : second.top-first.top, .01f);
                for (int direction : new int[]{-1,1}) {
                    RailGesture g = new RailGesture(8);
                    g.begin(0,0);
                    g.armReorder(2);
                    float[] fractions = {.49f, .51f, 5f};
                    int[] expectedSlots = {2, 2+direction, direction < 0 ? 1 : 4};
                    for (int i = 0; i < fractions.length; i++) {
                        float distance = direction * spacing * fractions[i];
                        g.move(horizontal ? distance : 1, horizontal ? 1 : distance, 10, false, horizontal);
                        assertTrue(g.updateReorder(horizontal, spacing, 5, 0));
                        assertEquals(expectedSlots[i], g.reorderTarget());
                        assertEquals(0, g.previewSlot(0));
                        assertEquals(5, g.previewSlot(5));
                        assertEquals(2, g.previewSlot(2));
                    }
                }
            }
        }
    }

    @Test public void onlyLongPressAlongRailSortsAndDriftCannotTriggerMergeOrDismissal() {
        RailGesture g = new RailGesture(8);
        g.begin(100,100);
        g.move(190,102,10,true,true);
        assertFalse(g.updateReorder(true,100,5,0));
        for (boolean bottom : new boolean[]{true,false}) {
            for (int sign : new int[]{-1,1}) {
                g.begin(100,100);
                g.armReorder(1);
                g.move(103,100+sign*90,10,false,true);
                assertFalse(g.updateReorder(true,100,5,0));
                assertEquals(bottom == (sign < 0), g.towardMainHorizontalRail(bottom));
                assertEquals(bottom == (sign > 0), g.lockedOutwardHorizontalRail(bottom));
            }
            g.begin(100,100);
            g.armReorder(1);
            g.move(170,102,10,true,true);
            g.move(178,400,20,true,true);
            assertTrue(g.updateReorder(true,100,5,0));
            assertEquals(2,g.reorderTarget());
            assertFalse(g.towardMainHorizontalRail(bottom));
            assertFalse(g.lockedOutwardHorizontalRail(bottom));
        }
    }

    @Test public void edgeScrollMovesNeighboursAndCancelDiscardsPreview() {
        RailGesture g = new RailGesture(8);
        g.begin(100,100);
        g.armReorder(2);
        g.move(180,104,10,true,true);
        assertTrue(g.updateReorder(true,100,7,210));
        assertEquals(5,g.reorderTarget());
        assertEquals(2,g.previewSlot(3));
        assertEquals(4,g.previewSlot(5));
        assertEquals(6,g.previewSlot(6));
        g.move(20,102,20,true,true);
        assertTrue(g.updateReorder(true,100,7,0));
        assertEquals(1,g.reorderTarget());
        assertEquals(2,g.previewSlot(1));
        g.clearReorder();
        for (int slot = 0; slot <= 7; slot++) assertEquals(slot,g.previewSlot(slot));
        assertFalse(g.updateReorder(true,100,7,0));
        assertEquals(0,g.reorderTarget());
    }
}
