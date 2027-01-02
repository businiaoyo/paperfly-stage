package cn.paperfly.workbench;

import android.view.PointerIcon;
import cn.paperfly.workbench.external.ExternalPointerTarget.Shape;
import cn.paperfly.workbench.model.WorkspaceStyle;
import org.junit.Test;

import static org.junit.Assert.*;

public class StageCornerGestureTest {
    private static StageCornerGesture gesture(WorkspaceStyle style,boolean rail,boolean handoff,int w,int h) {
        StageLayout layout=new StageLayout(w*2,h*2,2,false,3,style);
        layout.dockInset=layout.dockInsetDp()*2;
        StageLayout.Bounds card=layout.target(0,0);
        return new StageCornerGesture(style,rail,handoff,card.width()/2,card.height()/2,layout,2);
    }

    private static StageCornerGesture cornerGesture(WorkspaceStyle style,boolean rightCorner,boolean handoff,int w,int h) {
        StageLayout layout=new StageLayout(w*2,h*2,2,false,3,style);
        layout.dockInset=layout.dockInsetDp()*2;
        StageLayout.Bounds card=layout.target(0,0);
        boolean rail=StageCornerGesture.adjustsRail(rightCorner,layout.horizontalRail(),style.railRight);
        return new StageCornerGesture(style,rightCorner,rail,handoff,card.width()/2,card.height()/2,layout,2);
    }

    @Test public void railPreviewCanReturnToTheScrolledEndAfterAllCardsFit(){
        WorkspaceStyle start=WorkspaceStyle.DEFAULT.withCustomRailDimension(false,false,320);
        StageLayout original=new StageLayout(2560,1704,2,false,7,start);
        float initial=original.clampOffset(Float.MAX_VALUE);
        assertTrue(initial>0);
        StageCornerGesture drag=gesture(start,true,false,1280,852);
        drag.move(-300,0);
        StageLayout narrow=new StageLayout(2560,1704,2,false,7,drag.result());
        assertEquals(0f,narrow.clampOffset(initial),0f);
        drag.move(0,0);
        StageLayout restored=new StageLayout(2560,1704,2,false,7,drag.result());
        assertEquals(initial,restored.clampOffset(initial),0f);
    }

    @Test public void leftRailUsesPresentedWidthAndKeepsScale(){
        WorkspaceStyle start=WorkspaceStyle.DEFAULT.withPrimaryScale(.8f);
        StageCornerGesture drag=gesture(start,true,true,1280,852);
        assertEquals(190,drag.size);
        drag.move(90,3);
        assertEquals(290,drag.size);
        assertEquals(.8f,drag.result().primaryScale,0);
        assertEquals(WorkspaceStyle.CARDS_CUSTOM,drag.result().cardMode);
        drag.move(900,7);
        assertEquals(360,drag.size);
        drag.move(-900,0);
        assertEquals(48,drag.size);
        drag.move(0,0);
        assertSame(start,drag.result());
    }

    @Test public void rightRailMirrorsAndNarrowPhonesUseDynamicLimits(){
        WorkspaceStyle right=WorkspaceStyle.DEFAULT.withRailPosition(false,false,true);
        StageCornerGesture drag=gesture(right,true,true,360,752);
        int before=drag.size;
        drag.move(-40,1);
        assertEquals(before+40,drag.size);
        drag.move(-400,0);
        assertEquals(162,drag.size);
        assertTrue(drag.result().railRight);
        assertEquals(162,drag.result().customPortraitRailDp);
    }

    @Test public void mirroredGripShrinksInwardAndScalesContinuously(){
        WorkspaceStyle right=WorkspaceStyle.DEFAULT.withRailPosition(false,false,true)
                .withCustomRailDimension(false,false,275);
        StageCornerGesture drag=gesture(right,false,true,1280,852);
        drag.move(100,0);
        assertEquals(80,drag.size);
        drag.move(100,-9);
        int before=drag.size;
        drag.move(100,-10);
        assertTrue(Math.abs(before-drag.size)<=1);
        drag.move(100,-77.4f);
        assertEquals(80,drag.size);
        drag.move(0,0);
        assertEquals(100,drag.size);
        assertSame(right,drag.result());
    }

    @Test public void handoffNeedsSpaceBeyondTheFullSizeCardEvenIfTheDockIsHidden(){
        assertTrue(StageCornerGesture.enoughTravel(800,360,720,1,1));
        assertFalse(StageCornerGesture.enoughTravel(800,400,768,1,1));
        assertFalse(StageCornerGesture.enoughTravel(800,400,384,.5f,1));
        assertTrue(StageCornerGesture.enoughTravel(1600,800,1200,1,2));
    }

    @Test public void primaryScaleKeepsRailAndUsesCenteredCard(){
        WorkspaceStyle start=WorkspaceStyle.DEFAULT.withCustomRailDimension(false,false,275);
        StageCornerGesture drag=gesture(start,false,true,1280,852);
        drag.move(-100,-77.4f);
        assertEquals(80,drag.size);
        assertEquals(275,drag.result().customLandscapeRailDp);
        drag.move(-900,-600);
        assertEquals(60,drag.size);
        assertFalse(drag.armed);
        drag.move(0,0);
        assertSame(start,drag.result());
    }

    @Test public void bothCornersRequireExtraDownwardTravelAndAllowPullback(){
        for(boolean rail:new boolean[]{false,true}){
            StageCornerGesture drag=gesture(WorkspaceStyle.DEFAULT,rail,true,1280,852);
            drag.move(2,15);
            assertFalse(drag.armed);
            drag.move(3,33);
            assertTrue(drag.armed);
            assertFalse(drag.changed());
            drag.move(1,25);
            assertTrue(drag.armed);
            drag.move(0,19);
            assertFalse(drag.armed);
            StageCornerGesture disabled=gesture(WorkspaceStyle.DEFAULT,rail,false,1280,852);
            disabled.move(1,72);
            assertFalse(disabled.armed);
        }
    }

    @Test public void recoveringFullScaleDoesNotHandOffAtTheLimit(){
        StageCornerGesture drag=gesture(WorkspaceStyle.DEFAULT.withPrimaryScale(.8f),false,true,1280,852);
        drag.move(108,77.4f);
        assertEquals(100,drag.size);
        assertFalse(drag.armed);
        drag.move(108,114);
        assertTrue(drag.armed);
        drag.move(108,77);
        assertFalse(drag.armed);
    }

    @Test public void horizontalStripChangesHeightFirstAndNeverFlattensOtherPreferences(){
        for(WorkspaceStyle.RailEdge e:new WorkspaceStyle.RailEdge[]{WorkspaceStyle.RailEdge.TOP,WorkspaceStyle.RailEdge.BOTTOM}){
            WorkspaceStyle style=WorkspaceStyle.DEFAULT.withRailPosition(false,e,false,e)
                    .withCustomRailDimension(true,true,92);
            StageCornerGesture drag=gesture(style,true,true,360,752);
            drag.move(0,-44);
            assertEquals(136,drag.result().customPortraitHorizontalRailDp);
            assertEquals(e,drag.result().phonePortraitEdge);
            drag.move(0,48);
            assertEquals(44,drag.size);
            assertFalse(drag.armed);
            drag.move(0,81);
            assertTrue(drag.armed);
        }
    }

    @Test public void touchFollowsTheBendAndAvoidsDockAndToolbar(){
        for(boolean right:new boolean[]{false,true}){
            StageLayout.CornerHandle c=new StageLayout.CornerHandle(right);
            float x=right?700:100;
            int sign=right?-1:1;
            c.place(x,1200,600,6,140,true,0,720,1216,2,true);
            assertEquals(88,c.right()-c.left(),.01);
            assertEquals(1216,c.bottom(),.01);
            assertTrue(c.hit(x+sign*12,1150));
            assertTrue(c.onMark(x+sign*20,1180));
            assertFalse(c.onMark(x+sign*28,1172));
            assertTrue(c.hit(x+sign*52,1188));
            assertFalse(c.hit(x+sign*54,1152));
            assertFalse(c.hit(x,1217));
            c.place(x,1200,230,88,140,false,0,0,0,2,true);
            assertTrue(c.hit(x-sign*26,1198));
            assertFalse(c.hit(x+sign*52,1190));
            assertEquals(18,c.reach,.01);
        }
    }

    @Test public void adjustsRailMatchesCornerAndRailEdgeAcrossAllLayouts(){
        // Left vertical rail: left corner adjusts rail width, right corner adjusts primary scale.
        assertTrue(StageCornerGesture.adjustsRail(false,false,false));
        assertFalse(StageCornerGesture.adjustsRail(true,false,false));
        // Right vertical rail: right corner adjusts rail width, left corner adjusts primary scale.
        assertFalse(StageCornerGesture.adjustsRail(false,false,true));
        assertTrue(StageCornerGesture.adjustsRail(true,false,true));
        // Horizontal (top/bottom) rail: both corners adjust horizontal rail height.
        assertTrue(StageCornerGesture.adjustsRail(false,true,false));
        assertTrue(StageCornerGesture.adjustsRail(true,true,false));
        assertTrue(StageCornerGesture.adjustsRail(false,true,true));
        assertTrue(StageCornerGesture.adjustsRail(true,true,true));
    }

    @Test public void leftAndRightCornersUseSymmetricNaturalDirectionsForScaleAndRail(){
        // Left rail + right corner: outward (bottom-right: +dx,+dy) enlarges, inward (top-left: -dx,-dy) shrinks.
        WorkspaceStyle leftRail80=WorkspaceStyle.DEFAULT.withCustomRailDimension(false,false,275).withPrimaryScale(.8f);
        StageCornerGesture rightScale=cornerGesture(leftRail80,true,true,1280,852);
        assertFalse(rightScale.rail);
        rightScale.move(80,60);
        assertTrue(rightScale.size>80);
        rightScale.move(-80,-60);
        assertTrue(rightScale.size<80);

        // Right rail + left corner: outward (bottom-left: -dx,+dy) enlarges, inward (top-right: +dx,-dy) shrinks.
        WorkspaceStyle rightRail80=WorkspaceStyle.DEFAULT.withRailPosition(false,false,true)
                .withCustomRailDimension(false,false,275).withPrimaryScale(.8f);
        StageCornerGesture leftScale=cornerGesture(rightRail80,false,true,1280,852);
        assertFalse(leftScale.rail);
        leftScale.move(-80,60);
        assertTrue(leftScale.size>80);
        leftScale.move(80,-60);
        assertTrue(leftScale.size<80);
        assertEquals(rightScale.size,leftScale.size);

        // Both scale corners arm physical handoff cleanly when pulled down past 100%.
        StageCornerGesture rightScale100=cornerGesture(WorkspaceStyle.DEFAULT,true,true,1280,852);
        StageCornerGesture leftScale100=cornerGesture(WorkspaceStyle.DEFAULT.withRailPosition(false,false,true),false,true,1280,852);
        rightScale100.move(2,36);
        leftScale100.move(-2,36);
        assertTrue(rightScale100.armed);
        assertTrue(leftScale100.armed);

        // Horizontal (top & bottom) strips work identically from BOTH left and right corners.
        for(WorkspaceStyle.RailEdge edge:new WorkspaceStyle.RailEdge[]{WorkspaceStyle.RailEdge.TOP,WorkspaceStyle.RailEdge.BOTTOM}){
            WorkspaceStyle style=WorkspaceStyle.DEFAULT.withRailPosition(false,edge,false,edge)
                    .withCustomRailDimension(true,true,92);
            for(boolean rightCorner:new boolean[]{false,true}){
                StageCornerGesture drag=cornerGesture(style,rightCorner,true,360,752);
                assertTrue(drag.rail);
                drag.move(0,-44);
                assertEquals(136,drag.result().customPortraitHorizontalRailDp);
                drag.move(0,48);
                assertEquals(44,drag.size);
                assertFalse(drag.armed);
                drag.move(0,81);
                assertTrue(drag.armed);
            }
        }
    }

    @Test public void cornerPointerIconsUseSymmetricDiagonalsAndIgnoreDisabledSides(){
        assertEquals(Shape.DIAGONAL_UP,StageCornerGrips.pointerShapeFor(StageLayout.CornerSide.LEFT));
        assertEquals(Shape.DIAGONAL_DOWN,StageCornerGrips.pointerShapeFor(StageLayout.CornerSide.RIGHT));
        assertNull(StageCornerGrips.pointerShapeFor(StageLayout.CornerSide.NONE));
        assertNull(StageCornerGrips.pointerShapeFor(null));
        assertEquals(PointerIcon.TYPE_TOP_RIGHT_DIAGONAL_DOUBLE_ARROW,
                HostPointerIcons.systemType(StageCornerGrips.pointerShapeFor(StageLayout.CornerSide.LEFT)));
        assertEquals(PointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW,
                HostPointerIcons.systemType(StageCornerGrips.pointerShapeFor(StageLayout.CornerSide.RIGHT)));
    }
}
