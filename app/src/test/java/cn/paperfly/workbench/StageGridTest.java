package cn.paperfly.workbench;

import cn.paperfly.workbench.data.WorkspaceCodec;
import cn.paperfly.workbench.model.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class StageGridTest {
    private final StageLayout.Bounds area=new StageLayout.Bounds(167,41,1367,841);

    private WorkspaceCard card(ParallelLayout.Preset preset){
        List<AppTarget> members=new ArrayList<>();
        for(int i=0;i<preset.tileCount;i++)members.add(new AppTarget("test.app"+i+"/.Main"));
        return new WorkspaceCard("group",members,members.get(0).id)
                .withGrid(ParallelLayoutPreferences.DEFAULT.withPreset(members.size(),preset.name()));
    }
    private WorkspaceDefinition workspace(WorkspaceCard card){
        return new WorkspaceDefinition("current","Test",Collections.singletonList(card),WorkspaceStyle.DEFAULT);
    }
    @Test public void allPresetsUseStageAreaAndExposeValidSwapsAndDragLimits(){
        for(ParallelLayout.Preset preset:ParallelLayout.Preset.values()){
            WorkspaceCard card=card(preset);
            ParallelLayout grid=ParallelLayout.forCard(card,area,2);
            assertEquals(preset,grid.preset());
            assertEquals(area.left,grid.cardMember(area,0).left,.01f);
            assertEquals(area.top,grid.cardMember(area,0).top,.01f);
            assertEquals(area.right,grid.cardMember(area,preset.tileCount-1).right,.01f);
            assertEquals(area.bottom,grid.cardMember(area,preset.tileCount-1).bottom,.01f);
            for(ParallelLayout.Axis axis:ParallelLayout.Axis.values()){
                if(grid.divider(axis)==null)continue;
                boolean found=false;
                for(int i=0;i<preset.tileCount;i++)for(int j=i+1;j<preset.tileCount;j++)
                    found|=grid.oppositeSides(i,j,axis);
                assertTrue(preset+" "+axis,found);
                for(float coordinate:new float[]{-500,300,2000}){
                    float[] values=card.grid.fractionsFor(preset.name());
                    StagePresentation.adjustFraction(values,preset,axis,
                            grid.constrainedFraction(axis,grid.fractionFor(axis,coordinate)));
                    WorkspaceCard next=card.withGrid(card.grid.withFractions(preset.name(),values));
                    ParallelLayout changed=ParallelLayout.forCard(next,area,2);
                    for(int i=0;i<preset.tileCount;i++){
                        assertTrue(changed.tile(i).width()>0);
                        assertTrue(changed.tile(i).height()>0);
                    }
                }
            }
        }
    }
    @Test public void gridRowsAreIndependentAndDoNotCrossColumns(){
        WorkspaceCard card=card(ParallelLayout.Preset.FOUR_GRID);
        float[] ratios=card.grid.fractionsFor("FOUR_GRID");
        ratios[1]=.35f;ratios[2]=.65f;
        ParallelLayout grid=ParallelLayout.forCard(card.withGrid(card.grid.withFractions("FOUR_GRID",ratios)),area,1);
        assertTrue(grid.tile(0).height()<grid.tile(1).height());
        assertTrue(grid.oppositeSides(0,2,ParallelLayout.Axis.ROWS));
        assertFalse(grid.oppositeSides(1,3,ParallelLayout.Axis.ROWS));
        assertTrue(grid.oppositeSides(1,3,ParallelLayout.Axis.TRAILING_ROWS));
    }
    @Test public void swapPreservesFocusAndGeometryAndRejectsStaleEditor(){
        WorkspaceCard original=card(ParallelLayout.Preset.THREE_LEFT_MAIN);
        CardSession session=new CardSession();
        session.bind(new WorkspaceDraft(workspace(original)));
        for(int i=0;i<3;i++)session.add(i,original.apps.get(i));
        assertTrue(session.swapPanes(original,0,2));
        WorkspaceCard next=session.card(0);
        assertEquals(0,session.primary());
        assertEquals(original.apps.get(0),next.apps.get(2));
        assertEquals(original.grid,next.grid);
        assertEquals(original.weights,next.weights);
        assertFalse(session.swapPanes(original,0,2));
        assertFalse(session.updateGrid(original,ParallelLayoutPreferences.DEFAULT));
        assertTrue(next.withSplit(.6f,1).grid.isDefault());
        assertTrue(session.detach(1));
        assertTrue(session.card(0).grid.isDefault());
    }
    @Test public void roundTripKeepsStageAndGlobalRatiosSeparateAndReadsOldCards() throws Exception {
        WorkspaceCodec codec=new WorkspaceCodec();
        WorkspaceCard card=card(ParallelLayout.Preset.THREE_LEFT_MAIN);
        float[] ratios=card.grid.fractionsFor("THREE_LEFT_MAIN");
        ratios[0]=.62f;ratios[2]=.42f;
        WorkspaceCard next=card.withGrid(card.grid.withFractions("THREE_LEFT_MAIN",ratios));
        WorkspaceLibrary library=new WorkspaceLibrary(workspace(next),Collections.emptyList());
        WorkspaceLibrary restored=codec.decode(codec.encode(library));
        assertEquals(next.grid,restored.current.cards.get(0).grid);
        assertTrue(restored.parallelLayouts.isDefault());
        String legacy=codec.encode(library.withCurrent(workspace(card.withSplit(.6f,1))));
        assertFalse(legacy.contains("stageGrid"));
        assertTrue(codec.decode(legacy).current.cards.get(0).grid.isDefault());
    }
    @Test(expected=IllegalArgumentException.class) public void wrongCardSizeCannotLoad(){
        card(ParallelLayout.Preset.THREE_LEFT_MAIN).withGrid(card(ParallelLayout.Preset.FOUR_GRID).grid);
    }
}
