package cn.paperfly.workbench;

import cn.paperfly.workbench.model.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SplitExchangeTest {
    private final AppTarget a=new AppTarget("a/.Main"),b=new AppTarget("b/.Main"),
            c=new AppTarget("c/.Main"),d=new AppTarget("d/.Main"),e=new AppTarget("e/.Main");
    private final WorkspaceCard main=new WorkspaceCard("main",Arrays.asList(a,b,c),c.id).withSplit(.5f,1);
    private final WorkspaceCard side=new WorkspaceCard("side",Arrays.asList(d,e),e.id).withSplit(.6f,2);
    private final WorkspaceDraft draft=new WorkspaceDraft(new WorkspaceDefinition("test","Test",
            Arrays.asList(main,side),WorkspaceStyle.DEFAULT));
    private final CardSession s=new CardSession();
    public SplitExchangeTest(){
        s.bind(draft);s.add(1,a);s.add(2,b);s.add(3,c);s.add(4,d);s.add(5,e);
    }
    @Test public void defaultsToWholeGroupAndOnlyHoldsUseFocusThenOrder(){
        assertNull(s.planExchange(4));
        s.toggleRule(main,0,true);
        assertEquals(3,s.planExchange(4).outgoing);
        s.toggleRule(main,2,true);
        assertEquals(2,s.planExchange(4).outgoing);
        s.toggleRule(main,2,true);s.toggleRule(main,0,true);
        assertNull(s.planExchange(4));
    }
    @Test public void repeatedTargetStaysInPlaceAcrossFocusChangesAndGroupedRailKeepsOrder(){
        s.toggleRule(main,1,false);
        assertTrue(s.exchange(s.planExchange(4)));
        assertEquals(Arrays.asList(a,d,c),s.card(1).apps);
        assertEquals(Arrays.asList(b,e),s.card(2).apps);
        assertEquals(e.id,s.card(2).focusedWindowId);
        assertEquals(main.weights,s.card(1).weights);
        assertEquals(side.weights,s.card(2).weights);
        assertEquals(4,s.primary());
        s.select(3);
        assertTrue(s.exchange(s.planExchange(5)));
        assertEquals(Arrays.asList(a,e,c),s.card(1).apps);
        assertEquals(Arrays.asList(b,d),s.card(2).apps);
        assertEquals(1,s.slotOf(4));
        assertEquals(1,s.target(s.card(1)));
    }
    @Test public void blockedTapCannotFallBackToAnotherPaneOrGroup(){
        s.toggleRule(main,1,false);s.toggleRule(main,1,true);
        assertNotNull(s.planExchange(4).error);
        assertFalse(s.exchange(s.planExchange(4)));
        s.toggleRule(main,1,false);s.toggleRule(main,0,true);s.toggleRule(main,2,true);
        assertNotNull(s.planExchange(4).error);
        assertSame(main,s.card(1));assertSame(side,s.card(4));
    }
    @Test public void targetsWindowIdentityEvenForTwoInstancesOfOneApp(){
        AppTarget clone=new AppTarget(UUID.randomUUID().toString(),a.component);
        WorkspaceCard group=new WorkspaceCard("group",Arrays.asList(a,clone),a.id);
        s.bind(new WorkspaceDraft(new WorkspaceDefinition("test","Test",Arrays.asList(group,
                WorkspaceCard.single("rail",d)),WorkspaceStyle.DEFAULT)));
        s.add(1,a);s.add(2,clone);s.add(4,d);
        s.toggleRule(group,0,true);
        assertTrue(s.exchange(s.planExchange(4)));
        assertEquals(Arrays.asList(a,d),s.card(1).apps);
        assertEquals(Collections.singletonList(clone),s.card(2).apps);
    }
    @Test public void staleLaunchAndDissolvedGroupCannotReuseRules(){
        s.toggleRule(main,1,false);
        CardSession.Exchange pending=s.planExchange(4);
        s.toggleRule(main,0,false);
        assertFalse(s.exchange(pending));
        s.splitPrimary();
        assertNull(s.planExchange(4));
        s.mergeIntoPrimary(2);
        assertNull(s.planExchange(4));
    }
    @Test public void holdsFollowWindowWhileTargetFollowsIndex(){
        s.toggleRule(main,0,true);s.toggleRule(main,1,false);
        List<AppTarget> order=Arrays.asList(b,a,c);
        draft.replace(draft.snapshot().withCards(Arrays.asList(main.withApps(order,c.id),side)));
        assertNotNull(s.planExchange(4).error);
        s.toggleRule(s.card(1),1,true);
        assertEquals(1,s.planExchange(4).outgoing);
        s.bind(draft);s.add(1,a);s.add(4,d);
        assertNull(s.planExchange(4));
    }
}
