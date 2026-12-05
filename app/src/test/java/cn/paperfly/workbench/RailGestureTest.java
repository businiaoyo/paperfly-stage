package cn.paperfly.workbench;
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
        assertFalse(merge.dismissHorizontalRail(300, 48, 0, false));
        assertEquals(.2f, merge.mergeProgressHorizontalRail(200,false), .0001f);

        RailGesture scroll = new RailGesture(8);
        scroll.begin(200, 120);
        scroll.move(260, 122);
        assertEquals(RailGesture.HORIZONTAL, scroll.axis);
        assertFalse(scroll.towardMainHorizontalRail(false));
        assertFalse(scroll.dismissHorizontalRail(300, 48, 0, false));

        RailGesture dismiss = new RailGesture(12);
        dismiss.begin(200, 110);
        dismiss.move(202, 60);
        assertFalse(dismiss.dismissHorizontalRail(320, 48, 0, false));
        dismiss.move(202, 20);
        assertTrue(dismiss.dismissHorizontalRail(320, 48, 0, false));
    }
    @Test public void bottomRailMergesUpwardAndDismissesOnlyOutwardBeforeTheScreenEdge() {
        RailGesture gesture = new RailGesture(8);
        gesture.begin(200, 760);
        gesture.move(203, 710);
        assertTrue(gesture.towardMainHorizontalRail(true));
        assertEquals(.25f, gesture.mergeProgressHorizontalRail(200, true), .0001f);
        assertFalse(gesture.dismissHorizontalRail(300, 48, 800, true));

        gesture.begin(200, 760);
        gesture.move(260, 765);
        assertEquals(RailGesture.HORIZONTAL, gesture.axis);
        assertFalse(gesture.dismissHorizontalRail(300, 48, 800, true));
        gesture.begin(200, 760);
        gesture.move(203, 780);
        assertFalse(gesture.towardMainHorizontalRail(true));
        assertFalse(gesture.dismissHorizontalRail(300, 48, 800, true));
        gesture.move(203, 795);
        assertTrue(gesture.dismissHorizontalRail(300, 48, 800, true));
    }
}
