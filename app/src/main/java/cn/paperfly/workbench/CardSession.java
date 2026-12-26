package cn.paperfly.workbench;

import cn.paperfly.workbench.model.*;
import java.util.*;

/** Session-only window bindings and card-level commands. No Android or rendering dependencies. */
final class CardSession {
    private WorkspaceDraft draft;
    private final Map<Integer,String> bindings=new LinkedHashMap<>();
    private WorkspaceDefinition cached;
    private int revision,cachedRevision=-1;
    private static final class WindowSlot {
        final int id;
        int slot=-1,representative;
        WindowSlot(int id){this.id=id;}
    }
    private final Map<String,WindowSlot> windowSlots=new LinkedHashMap<>();
    private final List<WorkspaceCard> activeCache=new ArrayList<>();
    private int primaryId=-1;
    private void ensure(){
        WorkspaceDefinition value=draft==null?null:draft.snapshot();if(value==cached&&revision==cachedRevision)return;
        if(revision!=cachedRevision){
            windowSlots.clear();
            for(Map.Entry<Integer,String> entry:bindings.entrySet())
                windowSlots.putIfAbsent(entry.getValue(),new WindowSlot(entry.getKey()));
            cachedRevision=revision;
        }else{
            for(WindowSlot window:windowSlots.values())window.slot=-1;
        }
        cached=value;activeCache.clear();primaryId=-1;
        if(value==null)return;
        pruneRules(value);
        for(WorkspaceCard card:value.cards){
            WindowSlot first=null;
            for(AppTarget app:card.apps){
                WindowSlot window=windowSlots.get(app.id);
                if(window==null)continue;
                if(first==null)first=window;
                window.slot=activeCache.size();
                window.representative=first.id;
            }
            if(first!=null)activeCache.add(card);
        }
        if(activeCache.isEmpty())return;
        WindowSlot focused=windowSlots.get(activeCache.get(0).focusedWindowId);
        if(focused!=null)primaryId=focused.id;
        // Missing focus falls back in binding order. The rail representative uses card order.
        else for(WindowSlot window:windowSlots.values())if(window.slot==0){primaryId=window.id;break;}
    }
    void bind(WorkspaceDraft draft){this.draft=draft;rules.clear();bindings.clear();revision++;}
    void add(int id,String component){bindings.put(id,component.contains("/")?new AppTarget(component).id:component);revision++;}
    void add(int id,AppTarget target){bindings.put(id,target.id);revision++;}
    WorkspaceCard card(int id){int slot=slotOf(id);return slot<0?null:activeCache.get(slot);}
    private List<WorkspaceCard> active(){ensure();return activeCache;}
    int size(){return active().size();}
    List<String> activeCardIds(){
        List<String> ids=new ArrayList<>();
        for(WorkspaceCard card:active())ids.add(card.id);
        return ids;
    }
    private WindowSlot window(int id){ensure();return windowSlots.get(bindings.get(id));}
    int slotOf(int id){WindowSlot window=window(id);return window==null?-1:window.slot;}
    boolean primaryCard(int id){return slotOf(id)==0;}
    int representative(int id){
        WindowSlot window=window(id);
        return window==null||window.slot<0?-1:window.representative;
    }
    int primary(){ensure();return primaryId;}
    // Holds follow window IDs. The target stays at its pane index across exchanges.
    private static final class Rules {
        final Set<String> held=new HashSet<>();
        int target=-1,count;
        Rules(WorkspaceCard card){count=card.apps.size();}
        boolean empty(){return held.isEmpty()&&target<0;}
    }
    private final Map<String,Rules> rules=new HashMap<>();
    private void pruneRules(WorkspaceDefinition value){
        if(rules.isEmpty())return;
        rules.entrySet().removeIf(entry->{
            Rules rule=entry.getValue();
            for(WorkspaceCard card:value.cards){
                if(!card.id.equals(entry.getKey()))continue;
                rule.held.retainAll(card.paneWeights.keySet());
                if(card.apps.size()!=rule.count)rule.target=-1;
                rule.count=card.apps.size();
                return rule.count<2||rule.empty();
            }
            return true;
        });
    }
    boolean held(WorkspaceCard card,String member){
        Rules rule=rules.get(card.id);
        return rule!=null&&rule.held.contains(member);
    }
    int target(WorkspaceCard card){
        Rules rule=rules.get(card.id);
        return rule==null?-1:rule.target;
    }
    void toggleRule(WorkspaceCard group,int index,boolean hold){
        if(group!=card(primary())||group.apps.size()<2||index<0||index>=group.apps.size())return;
        Rules rule=rules.computeIfAbsent(group.id,k->new Rules(group));
        String member=group.apps.get(index).id;
        if(hold){
            if(!rule.held.remove(member))rule.held.add(member);
        }else rule.target=rule.target==index?-1:index;
        if(rule.empty())rules.remove(group.id);
    }

    static final class Exchange {
        final WorkspaceCard main,side;
        final int incoming,outgoing;
        final String error;
        Exchange(WorkspaceCard main,WorkspaceCard side,int incoming,int outgoing,String error){
            this.main=main;this.side=side;this.incoming=incoming;this.outgoing=outgoing;this.error=error;
        }
    }
    /** null keeps the original whole-card selection path. Never fall back on a blocked tap. */
    Exchange planExchange(int incoming){
        WorkspaceCard main=card(primary()),side=card(incoming);
        if(main==null||side==null||side==main||main.effectiveFreeform())return null;
        Rules rule=rules.get(main.id);
        if(rule==null)return null;
        String destination=null,error=null;
        if(held(side,bindings.get(incoming)))error="侧卡中的窗口已固定，请先取消固定";
        else if(rule.target>=0){
            destination=main.apps.get(rule.target).id;
            if(rule.held.contains(destination))error="换窗位已固定，请取消固定或重新指定";
        }else{
            for(AppTarget member:main.apps){
                if(rule.held.contains(member.id)||!windowSlots.containsKey(member.id))continue;
                if(destination==null||main.focusedWindowId.equals(member.id))destination=member.id;
            }
            if(destination==null)error="没有可替换的窗口，请先取消固定";
        }
        WindowSlot out=windowSlots.get(destination);
        if(error==null&&out==null)error="指定窗口不可用，请重新指定换窗位";
        return new Exchange(main,side,incoming,out==null?-1:out.id,error);
    }
    boolean exchange(Exchange plan){
        // Revalidate after a delayed launch or resume.
        Exchange now=planExchange(plan.incoming);
        if(plan.error!=null||now==null||now.error!=null||plan.main!=now.main||plan.side!=now.side
                ||plan.outgoing!=now.outgoing)return false;
        WorkspaceDefinition current=draft.snapshot();
        List<WorkspaceCard> cards=new ArrayList<>(current.cards);
        WorkspaceCard main=plan.main,side=plan.side;
        AppTarget in=member(side,bindings.get(plan.incoming)),out=member(main,bindings.get(plan.outgoing));
        cards.set(cards.indexOf(main),substitute(main,out,in,true));
        cards.set(cards.indexOf(side),substitute(side,in,out,false));
        draft.replace(current.withCards(cards));
        return true;
    }
    private static AppTarget member(WorkspaceCard card,String id){
        return card.apps.stream().filter(a->a.id.equals(id)).findFirst().get();
    }
    private static WorkspaceCard substitute(WorkspaceCard card,AppTarget out,AppTarget in,boolean focus){
        List<AppTarget> members=new ArrayList<>(card.apps);
        members.set(members.indexOf(out),in);
        String selected=focus||out.id.equals(card.focusedWindowId)?in.id:card.focusedWindowId;
        return card.withApps(members,selected,SplitWeights.ordered(members,card.weights))
                .withPlacement(in.id,card.placements.get(out.id));
    }
    boolean select(int id){
        WorkspaceCard card=card(id);if(card==null)return false;
        WorkspaceDefinition current=draft.snapshot();
        String selected=bindings.get(id);
        boolean focusChanged=!card.focusedWindowId.equals(selected);
        // A missing card may precede the first active slot in the draft.
        if(!focusChanged&&current.cards.get(0)==card)return false;
        List<WorkspaceCard> cards=new ArrayList<>(current.cards);int from=cards.indexOf(card);
        if(focusChanged)cards.set(from,card.withFocus(selected));
        if(from!=0)Collections.swap(cards,0,from);
        draft.replace(current.withCards(cards));return true;
    }
    void remove(int id){String component=bindings.remove(id);revision++;if(component!=null)draft.removeWindow(component);}
    boolean moveSide(int id,int delta){
        WorkspaceCard card=card(id);if(card==null||Math.abs(delta)!=1)return false;
        List<WorkspaceCard> cards=new ArrayList<>(draft.snapshot().cards);int from=cards.indexOf(card),to=from+delta;
        if(from<=0||to<=0||to>=cards.size())return false;Collections.swap(cards,from,to);draft.replace(draft.snapshot().withCards(cards));return true;
    }
    /** Rail drag reorder: place a side card at the given active slot, never touching the primary card. */
    boolean moveToSlot(int id,int targetSlot){
        WorkspaceCard card=card(id);if(card==null)return false;
        List<WorkspaceCard> activeCards=active();int from=activeCards.indexOf(card);
        if(from<=0||targetSlot<=0||targetSlot>=activeCards.size()||targetSlot==from)return false;
        WorkspaceCard target=activeCards.get(targetSlot);
        List<WorkspaceCard> cards=new ArrayList<>(draft.snapshot().cards);
        int fromIndex=cards.indexOf(card),toIndex=cards.indexOf(target);
        if(fromIndex<0||toIndex<0)return false;
        cards.remove(fromIndex);cards.add(toIndex,card);
        draft.replace(draft.snapshot().withCards(cards));return true;
    }
    /** Persist parallel tile arrangement by placing visible cards first while keeping hidden/unavailable cards intact. */
    boolean orderCardsFront(List<String> frontCardIds){
        if(draft==null||frontCardIds==null||frontCardIds.isEmpty())return false;
        List<WorkspaceCard> current=draft.snapshot().cards;
        List<WorkspaceCard> remaining=new ArrayList<>(current);
        List<WorkspaceCard> ordered=new ArrayList<>(current.size());
        for(String id:frontCardIds){
            for(int i=0;i<remaining.size();i++){
                if(remaining.get(i).id.equals(id)){ordered.add(remaining.remove(i));break;}
            }
        }
        ordered.addAll(remaining);
        if(ordered.equals(current))return false;
        draft.replace(draft.snapshot().withCards(ordered));
        return true;
    }
    void mergeIntoPrimary(int id){
        WorkspaceCard other=card(id),main=card(primary());if(other==null||main==null||other.id.equals(main.id))return;
        List<AppTarget> apps=new ArrayList<>(main.apps);apps.addAll(other.apps);
        List<WorkspaceCard> cards=new ArrayList<>(draft.snapshot().cards);cards.remove(other);
        cards.set(cards.indexOf(main),main.withApps(apps,main.focusedWindowId,SplitWeights.join(main.paneWeights,other.paneWeights)));
        draft.replace(draft.snapshot().withCards(cards));
    }
    void splitPrimary(){
        WorkspaceCard card=card(primary());if(card==null||card.apps.size()==1)return;
        List<WorkspaceCard> cards=new ArrayList<>(draft.snapshot().cards);int at=cards.indexOf(card);cards.remove(at);
        for(int i=0;i<card.apps.size();i++)cards.add(at+i,WorkspaceCard.single(i==0?card.id:UUID.randomUUID().toString(),card.apps.get(i)));
        draft.replace(draft.snapshot().withCards(cards));
    }
    void splitOptions(float firstWeight,int axis){
        WorkspaceCard card=card(primary());if(card==null)return;List<WorkspaceCard> cards=new ArrayList<>(draft.snapshot().cards);
        cards.set(cards.indexOf(card),card.withSplit(firstWeight,axis));draft.replace(draft.snapshot().withCards(cards));
    }
    void splitOptions(List<Float> weights,int axis){
        WorkspaceCard card=card(primary());if(card!=null)replace(card,card.withSplit(weights,axis));
    }

    void freeform(int id,boolean value){replace(card(id),card(id).withFreeform(value));}
    void place(int id,WindowPlacement value){WorkspaceCard card=card(id);if(card!=null)replace(card,card.withPlacement(bindings.get(id),value));}
    private void replace(WorkspaceCard before,WorkspaceCard after){
        List<WorkspaceCard> cards=new ArrayList<>(draft.snapshot().cards);int at=cards.indexOf(before);
        if(at>=0){cards.set(at,after);draft.replace(draft.snapshot().withCards(cards));}
    }
    boolean detach(int id){
        WorkspaceCard card=card(id);if(card==null||card.apps.size()<2)return false;
        String component=bindings.get(id);List<AppTarget> apps=new ArrayList<>(card.apps);
        AppTarget target=apps.stream().filter(a->a.id.equals(component)).findFirst().get();apps.remove(target);
        List<WorkspaceCard> cards=new ArrayList<>(draft.snapshot().cards);int at=cards.indexOf(card);
        cards.set(at,card.withApps(apps,card.focusedWindowId.equals(component)?apps.get(0).id:card.focusedWindowId));
        cards.add(at+1,WorkspaceCard.single(UUID.randomUUID().toString(),target).withFreeform(card.freeform));
        draft.replace(draft.snapshot().withCards(cards));return true;
    }
    void moveMember(int id,int targetId){
        WorkspaceCard source=card(id),target=card(targetId);if(source==null||target==null||source.id.equals(target.id))return;
        String component=bindings.get(id);AppTarget app=source.apps.stream().filter(a->a.id.equals(component)).findFirst().get();
        List<WorkspaceCard> cards=new ArrayList<>(draft.snapshot().cards);List<AppTarget> remaining=new ArrayList<>(source.apps);remaining.remove(app);
        if(remaining.isEmpty())cards.remove(source);else cards.set(cards.indexOf(source),source.withApps(remaining,source.focusedWindowId.equals(component)?remaining.get(0).id:source.focusedWindowId));
        List<AppTarget> joined=new ArrayList<>(target.apps);joined.add(app);cards.set(cards.indexOf(target),target.withApps(joined,component));
        draft.replace(draft.snapshot().withCards(cards));
    }
    List<Integer> ids(){return new ArrayList<>(bindings.keySet());}
}
