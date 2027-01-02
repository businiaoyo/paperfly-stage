package cn.paperfly.workbench;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Insets;
import android.graphics.Rect;
import android.view.*;
import android.widget.*;

/** Bounded menu/form surface, preserving the host's Dialog focus and back handling contract. */
final class WorkbenchDialog extends Dialog {
    final LinearLayout body;
    private final Activity activity;
    private final Panel panel;
    private final LinearLayout heading, headingWords, stickyHeader, footer;
    private final ScrollView scrollView;
    private final View bottomScrollFade;
    private final ImageButton backButton;
    private final TextView breadcrumbView, name;
    private final ImageButton close;
    private final int preferredWidth;
    interface FullCanvasMetricsListener {
        void onMetrics(int usableWidthPx, int usableHeightPx, Insets pad);
    }
    private int verticalMarginDp=16;
    private boolean panelSurfaceMode;
    private boolean fullCanvasPage;
    private boolean settingsSubPageMode;
    private boolean opaqueTransition;
    private Runnable directCloseListener;
    private TextView subPageBackLabel;
    private View subPageHeaderDivider;
    private FullCanvasMetricsListener fullCanvasMetricsListener;
    private View anchor;
    private boolean centerAnchor,centerBelowAnchor;
    private final StageMenuNavigator navigation = new StageMenuNavigator();
    private HostModalSurface hostSurface;
    private boolean previewPeeking;
    private final java.util.List<View> peekDimmedViews=new java.util.ArrayList<>();
    private final java.util.List<Float> peekOriginalAlphas=new java.util.ArrayList<>();
    private final java.util.List<View> peekClearedBgViews=new java.util.ArrayList<>();
    private final java.util.List<android.graphics.drawable.Drawable> peekOriginalBgs=new java.util.ArrayList<>();
    private android.content.DialogInterface.OnDismissListener dismissed;
    WorkbenchDialog(Activity activity,String title,String subtitle,int widthDp){
        super(activity,R.style.WorkbenchDialogTheme);this.activity=activity;preferredWidth=widthDp;requestWindowFeature(Window.FEATURE_NO_TITLE);
        Context c=getContext();panel=new Panel(c);panel.setAccessibilityPaneTitle(title);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(14),dp(14),dp(14),dp(16));
        panel.setBackground(WorkbenchUi.panel(c,WorkbenchTokens.PANEL_RADIUS));panel.setClipToOutline(true);
        heading=new LinearLayout(c);heading.setGravity(Gravity.CENTER_VERTICAL);heading.setPadding(0,0,0,dp(10));
        backButton=WorkbenchUi.iconButton(c,WorkbenchIcon.Kind.BACK,"返回上一级");
        backButton.setImageDrawable(new WorkbenchIcon(WorkbenchIcon.Kind.BACK,WorkbenchTokens.SECONDARY));
        backButton.setPadding(dp(14),dp(14),dp(14),dp(14));
        backButton.setBackground(new android.graphics.drawable.InsetDrawable(WorkbenchUi.touch(c,WorkbenchTokens.ELEVATED,999),dp(5)));
        backButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams backLp=new LinearLayout.LayoutParams(dp(44),dp(44));
        backLp.rightMargin=dp(6);
        heading.addView(backButton,backLp);
        headingWords=WorkbenchUi.column(c);
        headingWords.setPadding(dp(2),0,dp(8),0);
        breadcrumbView=WorkbenchUi.text(c,"",12,WorkbenchTokens.TERTIARY);
        breadcrumbView.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        breadcrumbView.setPadding(0,0,0,dp(1));
        breadcrumbView.setVisibility(View.GONE);
        breadcrumbView.setSingleLine();
        breadcrumbView.setEllipsize(android.text.TextUtils.TruncateAt.START);
        headingWords.addView(breadcrumbView);
        name=WorkbenchUi.text(c,title,WorkbenchTokens.TITLE_SP,WorkbenchTokens.INK);name.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));headingWords.addView(name);
        if(subtitle!=null&&!subtitle.isEmpty()){TextView detail=WorkbenchUi.text(c,subtitle,12.5f,WorkbenchTokens.SECONDARY);detail.setPadding(0,dp(4),dp(4),0);detail.setMaxLines(2);detail.setLineSpacing(0f,1.2f);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);headingWords.addView(detail);}
        heading.addView(headingWords,new LinearLayout.LayoutParams(0,-2,1));
        close=WorkbenchUi.iconButton(c,WorkbenchIcon.Kind.CLOSE,"关闭"+title);
        close.setImageDrawable(new WorkbenchIcon(WorkbenchIcon.Kind.CLOSE,WorkbenchTokens.SECONDARY));
        close.setPadding(dp(14),dp(14),dp(14),dp(14));
        close.setBackground(new android.graphics.drawable.InsetDrawable(WorkbenchUi.touch(c,WorkbenchTokens.ELEVATED,999),dp(5)));
        close.setOnClickListener(v->closeDirectly());
        heading.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));panel.addView(heading);
        stickyHeader=WorkbenchUi.column(c);stickyHeader.setVisibility(View.GONE);panel.addView(stickyHeader,new LinearLayout.LayoutParams(-1,-2));
        FrameLayout scrollContainer=new FrameLayout(c);
        scrollView=new ScrollView(c);scrollView.setFillViewport(false);scrollView.setVerticalScrollBarEnabled(true);scrollView.setScrollbarFadingEnabled(true);scrollView.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        body=WorkbenchUi.column(c);scrollView.addView(body);
        scrollContainer.addView(scrollView,new FrameLayout.LayoutParams(-1,-2));
        bottomScrollFade=new View(c);
        bottomScrollFade.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00171a21,0xc0171a21}));
        bottomScrollFade.setClickable(false);
        bottomScrollFade.setFocusable(false);
        bottomScrollFade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bottomScrollFade.setVisibility(View.GONE);
        scrollContainer.addView(bottomScrollFade,new FrameLayout.LayoutParams(-1,dp(16),Gravity.BOTTOM));
        scrollView.setOnScrollChangeListener((v,sx,sy,osx,osy)->updateScrollFade());
        body.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->scrollView.post(this::updateScrollFade));
        scrollView.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->scrollView.post(this::updateScrollFade));
        panel.addView(scrollContainer,new LinearLayout.LayoutParams(-1,-2,1));
        footer=new LinearLayout(c);footer.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);footer.setPadding(0,dp(12),0,0);footer.setVisibility(View.GONE);panel.addView(footer);
        setContentView(panel);setCanceledOnTouchOutside(true);
        Window window=getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.42f);window.setElevation(dp(24));window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        // Contrast comes from the panel and dim layer, not another whole-window blur.
        panel.setOnApplyWindowInsetsListener((v,insets)->{panel.post(this::fit);return insets;});
    }
    WorkbenchDialog anchoredTo(View view){anchor=view;centerAnchor=false;centerBelowAnchor=false;return this;}
    WorkbenchDialog anchoredBelowCentered(View view){anchor=view;centerAnchor=false;centerBelowAnchor=true;return this;}
    WorkbenchDialog anchoredCenter(View view){anchor=view;centerAnchor=true;centerBelowAnchor=false;return this;}
    WorkbenchDialog backAction(String parentLabel,Runnable action){
        return backTo(action == null ? null : new StageMenuNavigator.Parent(parentLabel, action));
    }
    WorkbenchDialog backTo(StageMenuNavigator.Parent parent){
        navigation.parent(parent);
        showParent(parent == null ? null : parent.title());
        return this;
    }
    private void showParent(String label){
        boolean visible = label != null;
        if (settingsSubPageMode) {
            backButton.setVisibility(View.GONE);
            breadcrumbView.setVisibility(View.GONE);
            if (subPageBackLabel != null) {
                View pill = (View) subPageBackLabel.getParent();
                pill.setVisibility(visible ? View.VISIBLE : View.GONE);
                if (visible) {
                    subPageBackLabel.setText(label);
                    pill.setContentDescription("返回" + label);
                    pill.setTooltipText("返回" + label);
                }
            }
            return;
        }
        backButton.setVisibility(visible ? View.VISIBLE : View.GONE);
        breadcrumbView.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) return;
        backButton.setContentDescription("返回"+label);
        backButton.setTooltipText("返回"+label);
        backButton.setOnClickListener(v -> onBackPressed());
        breadcrumbView.setText(label);
    }
    void inlineHeading(String title, String parent){
        panel.setAccessibilityPaneTitle(title);
        name.setText(title);
        close.setContentDescription("关闭"+title);
        close.setTooltipText("关闭"+title);
        showParent(parent);
    }
    WorkbenchDialog panelSurface(){panelSurfaceMode=true;heading.setVisibility(View.VISIBLE);return this;}
    boolean isFullCanvasPage(){return fullCanvasPage;}
    boolean canHostAsSettingsSubPage(){return panelSurfaceMode&&!fullCanvasPage&&navigation.hasParent()&&!hasEditor(panel);}
    void setOpaqueTransition(boolean value){opaqueTransition=value;if(hostSurface!=null)hostSurface.setOpaqueTransition(value);}
    void setDirectCloseListener(Runnable listener){directCloseListener=listener;}
    void closeDirectly(){if(directCloseListener!=null)directCloseListener.run();dismiss();}
    /** Keep Level-2/3 settings continuous inside the exact same full-screen opaque Settings framework. */
    WorkbenchDialog settingsSubPage(){
        if(settingsSubPageMode)return this;
        settingsSubPageMode=true;
        fullCanvasPage=true;
        Context c=getContext();
        panel.setPadding(0,0,0,0);
        panel.setClipToOutline(false);
        panel.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{WorkbenchTokens.PAGE_BG_TOP,WorkbenchTokens.PAGE_BG_BOTTOM}));
        bottomScrollFade.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x000d0f15,0xc00d0f15}));
        Window w=getWindow();
        if(w!=null){w.setDimAmount(0f);w.setElevation(0f);}
        if(hostSurface!=null)hostSurface.setFullCanvas(true);

        // Match StageMorePanel's top bar: [‹ parentTitle] pill + 17.5sp title + 36dp circle [✕]
        backButton.setVisibility(View.GONE);
        breadcrumbView.setVisibility(View.GONE);
        String parentTitle=navigation.parentTitle();
        LinearLayout backPill=new LinearLayout(c);
        backPill.setGravity(Gravity.CENTER);
        backPill.setMinimumHeight(dp(34));
        backPill.setPadding(dp(10),dp(4),dp(12),dp(4));
        backPill.setBackground(WorkbenchUi.touchBorder(c,WorkbenchTokens.GROUP,WorkbenchTokens.HAIRLINE,999));
        backPill.setFocusable(true);
        HostPointerIcons.setHand(backPill);
        backPill.addView(WorkbenchUi.icon(c,WorkbenchIcon.Kind.BACK,WorkbenchTokens.INK),
                new LinearLayout.LayoutParams(dp(14),dp(14)));
        subPageBackLabel=WorkbenchUi.text(c,parentTitle==null?"返回":parentTitle,12.5f,WorkbenchTokens.INK);
        subPageBackLabel.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams btlp=new LinearLayout.LayoutParams(-2,-2);
        btlp.setMarginStart(dp(4));
        backPill.addView(subPageBackLabel,btlp);
        backPill.setContentDescription("返回"+(parentTitle==null?"上一级":parentTitle));
        backPill.setTooltipText("返回"+(parentTitle==null?"上一级":parentTitle));
        backPill.setOnClickListener(v->onBackPressed());
        LinearLayout.LayoutParams blp=new LinearLayout.LayoutParams(-2,-2);
        blp.setMarginEnd(dp(10));
        heading.addView(backPill,0,blp);
        if(parentTitle==null)backPill.setVisibility(View.GONE);

        name.setTextSize(17.5f);
        name.setSingleLine();
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        close.setPadding(dp(11),dp(11),dp(11),dp(11));
        close.setBackground(WorkbenchUi.touchBorder(c,WorkbenchTokens.GROUP,WorkbenchTokens.HAIRLINE,999));
        close.setContentDescription("回到工作台");
        close.setTooltipText("回到工作台");
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(36),dp(36)));

        subPageHeaderDivider=new View(c);
        subPageHeaderDivider.setBackgroundColor(WorkbenchTokens.HAIRLINE);
        int headingIndex=panel.indexOfChild(heading);
        panel.addView(subPageHeaderDivider,headingIndex+1,new LinearLayout.LayoutParams(-1,Math.max(1,dp(.75f))));

        fullCanvasMetricsListener=(usableW,usableH,pad)->{
            if(panel.getPaddingLeft()!=pad.left||panel.getPaddingTop()!=pad.top
                    ||panel.getPaddingRight()!=pad.right||panel.getPaddingBottom()!=pad.bottom){
                panel.setPadding(pad.left,pad.top,pad.right,pad.bottom);
            }
            float density=Math.max(1f,c.getResources().getDisplayMetrics().density);
            boolean wide=Math.round(usableW/density)>=640;
            boolean compactH=Math.round(usableH/density)<460;
            heading.setPadding(dp(wide?20:14),dp(compactH?8:(wide?14:12)),dp(wide?18:12),dp(compactH?6:(wide?12:10)));
            int sidePad=wide?Math.max(dp(24),(usableW-dp(780))/2):dp(12);
            body.setPadding(sidePad,dp(compactH?6:(wide?14:8)),sidePad,dp(compactH?12:20));
            stickyHeader.setPadding(sidePad,0,sidePad,0);
            footer.setPadding(sidePad,dp(compactH?6:10),sidePad,dp(compactH?8:14));
        };
        return this;
    }
    /** Independent edge-to-edge full-screen page mode for "全部设置" (opaque canvas, zero peeking workbench). */
    WorkbenchDialog fullCanvasPage(){
        fullCanvasPage=true;
        heading.setVisibility(View.GONE);
        scrollView.setVisibility(View.GONE);
        bottomScrollFade.setVisibility(View.GONE);
        panel.setPadding(0,0,0,0);
        panel.setClipToOutline(false);
        panel.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{WorkbenchTokens.PAGE_BG_TOP,WorkbenchTokens.PAGE_BG_BOTTOM}));
        Window w=getWindow();
        if(w!=null){w.setDimAmount(0f);w.setElevation(0f);}
        if(hostSurface!=null)hostSurface.setFullCanvas(true);
        return this;
    }
    void setFullCanvasContent(View content,FullCanvasMetricsListener metricsListener){
        fullCanvasMetricsListener=metricsListener;
        // Attach a self-managed full-height page view (top bar + responsive nav + content pane).
        stickyHeader.removeAllViews();
        stickyHeader.setVisibility(View.GONE);
        View scrollParent=(View)scrollView.getParent();
        if(scrollParent instanceof FrameLayout frame){
            frame.removeAllViews();
            frame.addView(content,new FrameLayout.LayoutParams(-1,-1));
            LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)frame.getLayoutParams();
            lp.height=0;lp.weight=1f;
            frame.setLayoutParams(lp);
        }
    }
    void headingAction(String label,String description,Runnable action){
        Button button=WorkbenchUi.button(getContext(),label,false);
        button.setContentDescription(description);
        button.setPadding(dp(12),0,dp(12),0);
        button.setOnClickListener(v->runAfterDismiss(action));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(40));
        lp.rightMargin=dp(10);
        heading.addView(button,heading.getChildCount()-1,lp);
    }
    /** In-place header action pill that keeps the dialog/sub-page open and preserves vertical space in landscape. */
    void headingActionLive(String label,String description,Runnable action){
        Context c=getContext();
        TextView pill=WorkbenchUi.text(c,label,12.5f,WorkbenchTokens.SECONDARY);
        pill.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        pill.setGravity(Gravity.CENTER);
        pill.setMinimumHeight(dp(34));
        pill.setPadding(dp(12),dp(4),dp(12),dp(4));
        pill.setBackground(WorkbenchUi.touchBorder(c,WorkbenchTokens.GROUP,WorkbenchTokens.HAIRLINE,999));
        pill.setFocusable(true);
        pill.setContentDescription(description);
        pill.setTooltipText(description);
        HostPointerIcons.setHand(pill);
        pill.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(34));
        lp.rightMargin=dp(8);
        heading.addView(pill,heading.getChildCount()-1,lp);
    }
    WorkbenchDialog customSurface(android.graphics.drawable.Drawable background){panel.setBackground(background);return this;}
    WorkbenchDialog menuSurface(){return menuSurface(WorkbenchUi.menuPanel(getContext(),WorkbenchTokens.PANEL_RADIUS),false);}
    WorkbenchDialog stageMenuSurface(boolean compact){return menuSurface(WorkbenchUi.surface(getContext(),WorkbenchTokens.PANEL_RADIUS,WorkbenchTokens.MENU_TOP,WorkbenchTokens.MENU_BOTTOM),compact);}
    WorkbenchDialog stageMenuSurface(boolean compact,boolean twoColumn){
        menuSurface(WorkbenchUi.surface(getContext(),WorkbenchTokens.PANEL_RADIUS,WorkbenchTokens.MENU_TOP,WorkbenchTokens.MENU_BOTTOM),compact);
        if(twoColumn){
            verticalMarginDp=6;
            int v=dp(7);
            panel.setPadding(dp(14),v,dp(14),v);
            footer.setPadding(0,dp(4),0,0);
        }
        return this;
    }
    private WorkbenchDialog menuSurface(android.graphics.drawable.Drawable background,boolean compact){
        panel.setBackground(background);
        int vertical=dp(compact?10:14);
        panel.setPadding(dp(14),vertical,dp(14),vertical);
        heading.setVisibility(View.GONE);
        scrollView.setVerticalScrollBarEnabled(false);
        footer.setPadding(0,dp(compact?8:10),0,0);
        return this;
    }
    void setStickyHeader(View view){
        stickyHeader.removeAllViews();
        if(view==null){
            stickyHeader.setVisibility(View.GONE);
            return;
        }
        stickyHeader.addView(view,new LinearLayout.LayoutParams(-1,-2));
        stickyHeader.setVisibility(View.VISIBLE);
    }
    <T extends View> T findPanelViewWithTag(Object tag){
        return panel.findViewWithTag(tag);
    }
    private void updateScrollFade(){
        boolean canScrollDown=!previewPeeking&&scrollView.canScrollVertically(1);
        int target=canScrollDown?View.VISIBLE:View.GONE;
        if(bottomScrollFade.getVisibility()!=target)bottomScrollFade.setVisibility(target);
    }
    Button action(String label,boolean primary,Runnable action){Button button=WorkbenchUi.button(getContext(),label,primary);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);if(footer.getChildCount()>0)lp.leftMargin=dp(10);footer.addView(button,lp);footer.setVisibility(View.VISIBLE);button.setOnClickListener(v->action.run());return button;}
    // Start both host animations in the same frame so the stage never appears between panels.
    void replaceWith(Runnable showNext){
        if(!inHost()){runAfterDismiss(showNext);return;}
        dismiss();
        showNext.run();
    }
    void runAfterDismiss(Runnable action){dismiss();activity.getWindow().getDecorView().post(action);}
    void row(WorkbenchIcon.Kind icon,String label,String detail,boolean arrow,boolean danger,Runnable action){LinearLayout row=WorkbenchUi.row(getContext(),icon,label,detail,arrow,danger);body.addView(row);row.setOnClickListener(v->runAfterDismiss(action));}
    Switch switchRow(WorkbenchIcon.Kind icon,String label,String detail,boolean checked,Runnable action){
        return switchRow(body,icon,label,detail,checked,action);
    }
    Switch switchRow(LinearLayout target,WorkbenchIcon.Kind icon,String label,String detail,boolean checked,Runnable action){
        Context c=getContext();LinearLayout row=WorkbenchUi.row(c,icon,label,detail,false,false);Switch toggle=new Switch(c);toggle.setShowText(false);toggle.setContentDescription(label);toggle.setChecked(checked);
        WorkbenchUi.styleSwitch(toggle);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.leftMargin=dp(12);row.addView(toggle,lp);target.addView(row);
        row.setOnClickListener(v->{if(toggle.isEnabled())toggle.performClick();});
        if(action!=null)toggle.setOnClickListener(v->runAfterDismiss(action));
        return toggle;
    }
    /** Structured section header with optional scope pill + borderless dark group card container. */
    LinearLayout settingsGroup(String title,String scopeTag){
        Context c=getContext();
        LinearLayout header=new LinearLayout(c);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8),body.getChildCount()==0?dp(2):dp(14),dp(8),dp(6));
        TextView titleView=WorkbenchUi.text(c,title,12,WorkbenchTokens.TERTIARY);
        titleView.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        header.addView(titleView,new LinearLayout.LayoutParams(0,-2,1));
        if(scopeTag!=null&&!scopeTag.isEmpty()){
            TextView badge=WorkbenchUi.text(c,scopeTag,12,WorkbenchTokens.SECONDARY);
            badge.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
            badge.setPadding(dp(8),dp(2),dp(8),dp(2));
            badge.setBackground(WorkbenchUi.shape(c,WorkbenchTokens.ELEVATED,999));
            header.addView(badge,new LinearLayout.LayoutParams(-2,-2));
        }
        body.addView(header,new LinearLayout.LayoutParams(-1,-2));
        return settingsCard();
    }
    LinearLayout settingsCard(){
        Context c=getContext();
        LinearLayout card=WorkbenchUi.column(c);
        card.setBackground(WorkbenchUi.groupCard(c,WorkbenchTokens.GROUP_RADIUS));
        card.setClipToOutline(true);
        body.addView(card,new LinearLayout.LayoutParams(-1,-2));
        return card;
    }
    /** High-readability Level-2 settings row inside a group card, with unboxed linear icon and clean value. */
    TextView settingsRow(LinearLayout group,WorkbenchIcon.Kind icon,String title,String subtitle,
                             String statusPill,boolean statusActive,boolean arrow,boolean dividerBelow,
                             boolean dismissOnClick,Runnable action){
        Context c=getContext();
        LinearLayout row=new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean compact=subtitle==null||subtitle.isEmpty();
        row.setMinimumHeight(dp(compact?46:56));
        row.setPadding(dp(13),dp(compact?6:10),dp(13),dp(compact?6:10));
        row.setBackground(WorkbenchUi.touch(c,0,0));
        row.setFocusable(true);
        if(icon!=null){
            FrameLayout iconBox=new FrameLayout(c);
            iconBox.addView(WorkbenchUi.icon(c,icon,statusActive?WorkbenchTokens.INK:WorkbenchTokens.SECONDARY),
                    new FrameLayout.LayoutParams(dp(17),dp(17),Gravity.CENTER));
            LinearLayout.LayoutParams iconLp=new LinearLayout.LayoutParams(dp(22),dp(22));
            iconLp.rightMargin=dp(11);
            row.addView(iconBox,iconLp);
        }
        LinearLayout words=WorkbenchUi.column(c);
        LinearLayout topLine=new LinearLayout(c);
        topLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleView=WorkbenchUi.text(c,title,14,WorkbenchTokens.INK);
        titleView.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        titleView.setMaxLines(1);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        topLine.addView(titleView,new LinearLayout.LayoutParams(0,-2,1));
        if(statusPill!=null&&!statusPill.isEmpty()){
            TextView pill=WorkbenchUi.text(c,statusPill,12,statusActive?WorkbenchTokens.INK:WorkbenchTokens.TERTIARY);
            pill.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
            if(statusActive){
                pill.setPadding(dp(8),dp(3),dp(8),dp(3));
                pill.setBackground(WorkbenchUi.shape(c,WorkbenchTokens.ACTIVE_TILE,999));
            }
            LinearLayout.LayoutParams pillLp=new LinearLayout.LayoutParams(-2,-2);
            pillLp.leftMargin=dp(8);
            topLine.addView(pill,pillLp);
        }
        words.addView(topLine,new LinearLayout.LayoutParams(-1,-2));
        if(subtitle!=null&&!subtitle.isEmpty()){
            TextView sub=WorkbenchUi.text(c,subtitle,12,WorkbenchTokens.TERTIARY);
            sub.setPadding(0,dp(3),0,0);
            sub.setMaxLines(2);
            sub.setLineSpacing(0f,1.22f);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(sub,new LinearLayout.LayoutParams(-1,-2));
        }
        row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        if(arrow){
            LinearLayout.LayoutParams arrowLp=new LinearLayout.LayoutParams(dp(13),dp(13));
            arrowLp.leftMargin=dp(6);
            row.addView(WorkbenchUi.icon(c,WorkbenchIcon.Kind.NEXT,WorkbenchTokens.TERTIARY),arrowLp);
        }
        if(action!=null){
            HostPointerIcons.setHand(row);
            row.setOnClickListener(v->{
                if(!dismissOnClick)action.run();
                else if(arrow)replaceWith(action);
                else runAfterDismiss(action);
            });
        }
        group.addView(row,new LinearLayout.LayoutParams(-1,-2));
        if(dividerBelow)groupDivider(group);
        return titleView;
    }
    /** In-place toggle row inside a group card: toggles immediately WITHOUT dismissing the dialog. */
    Switch switchRowLive(LinearLayout group,WorkbenchIcon.Kind icon,String title,String subtitle,
                         boolean checked,boolean dividerBelow,java.util.function.Consumer<Boolean> onToggle){
        return switchRowLive(group,icon,title,subtitle,checked,true,dividerBelow,null,null,onToggle);
    }
    /** Enhanced in-place toggle row that syncs icon, status pill, and dynamic subtitle on change. */
    Switch switchRowLive(LinearLayout group,WorkbenchIcon.Kind icon,String title,String subtitle,
                         boolean checked,boolean enabled,boolean dividerBelow,
                         java.util.function.Function<Boolean,String> statusText,
                         java.util.function.Function<Boolean,String> subtitleText,
                         java.util.function.Consumer<Boolean> onToggle){
        Context c=getContext();
        LinearLayout row=new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean compact=subtitle==null||subtitle.isEmpty();
        row.setMinimumHeight(dp(compact?46:56));
        row.setPadding(dp(13),dp(compact?6:10),dp(13),dp(compact?6:10));
        row.setBackground(WorkbenchUi.touch(c,0,0));
        row.setFocusable(enabled);
        row.setEnabled(enabled);
        row.setAlpha(enabled?1f:.48f);
        HostPointerIcons.setHand(row,enabled);
        ImageView iconView=null;
        if(icon!=null){
            FrameLayout iconBox=new FrameLayout(c);
            iconView=WorkbenchUi.icon(c,icon,WorkbenchTokens.SECONDARY);
            iconBox.addView(iconView,new FrameLayout.LayoutParams(dp(17),dp(17),Gravity.CENTER));
            LinearLayout.LayoutParams iconLp=new LinearLayout.LayoutParams(dp(22),dp(22));
            iconLp.rightMargin=dp(11);
            row.addView(iconBox,iconLp);
        }
        LinearLayout words=WorkbenchUi.column(c);
        LinearLayout topLine=new LinearLayout(c);
        topLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleView=WorkbenchUi.text(c,title,14,WorkbenchTokens.INK);
        titleView.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        titleView.setMaxLines(1);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        topLine.addView(titleView,new LinearLayout.LayoutParams(0,-2,1));
        TextView pillView=null;
        if(statusText!=null){
            pillView=WorkbenchUi.text(c,"",12,WorkbenchTokens.TERTIARY);
            pillView.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
            pillView.setPadding(dp(8),dp(3),dp(8),dp(3));
            LinearLayout.LayoutParams pillLp=new LinearLayout.LayoutParams(-2,-2);
            pillLp.leftMargin=dp(8);
            topLine.addView(pillView,pillLp);
        }
        words.addView(topLine,new LinearLayout.LayoutParams(-1,-2));
        String initialSub=subtitleText!=null?subtitleText.apply(checked):subtitle;
        TextView subView=null;
        if(initialSub!=null&&!initialSub.isEmpty()||subtitleText!=null){
            subView=WorkbenchUi.text(c,initialSub==null?"":initialSub,12,WorkbenchTokens.TERTIARY);
            subView.setPadding(0,dp(3),0,0);
            subView.setMaxLines(2);
            subView.setLineSpacing(0f,1.22f);
            subView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(subView);
        }
        row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        Switch toggle=new Switch(c);
        toggle.setShowText(false);
        toggle.setContentDescription(title);
        toggle.setChecked(checked);
        toggle.setEnabled(enabled);
        WorkbenchUi.styleSwitch(toggle);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
        lp.leftMargin=dp(12);
        row.addView(toggle,lp);
        final ImageView finalIconView=iconView;
        final TextView finalPillView=pillView;
        final TextView finalSubView=subView;
        java.util.function.Consumer<Boolean> syncVisuals=isChecked->{
            if(finalIconView!=null){
                finalIconView.setImageDrawable(new WorkbenchIcon(icon,isChecked?WorkbenchTokens.INK:WorkbenchTokens.SECONDARY));
            }
            if(finalPillView!=null&&statusText!=null){
                String text=statusText.apply(isChecked);
                if(text==null||text.isEmpty()){
                    finalPillView.setVisibility(View.GONE);
                }else{
                    finalPillView.setVisibility(View.VISIBLE);
                    finalPillView.setText(text);
                    finalPillView.setTextColor(isChecked?WorkbenchTokens.INK:WorkbenchTokens.TERTIARY);
                    finalPillView.setBackground(WorkbenchUi.shape(c,isChecked?WorkbenchTokens.ACTIVE_TILE:WorkbenchTokens.GROUP,999));
                }
            }
            if(finalSubView!=null&&subtitleText!=null){
                String text=subtitleText.apply(isChecked);
                finalSubView.setText(text==null?"":text);
                finalSubView.setVisibility(text==null||text.isEmpty()?View.GONE:View.VISIBLE);
            }
        };
        syncVisuals.accept(checked);
        row.setOnClickListener(v->{if(toggle.isEnabled())toggle.performClick();});
        toggle.setOnCheckedChangeListener((buttonView,isChecked)->{
            syncVisuals.accept(isChecked);
            if(onToggle!=null)onToggle.accept(isChecked);
        });
        group.addView(row,new LinearLayout.LayoutParams(-1,-2));
        if(dividerBelow)groupDivider(group);
        return toggle;
    }
    void groupDivider(LinearLayout group){
        groupDivider(group,46);
    }
    void groupDividerFull(LinearLayout group){
        groupDivider(group,13);
    }
    private void groupDivider(LinearLayout group,int startDp){
        View line=new View(getContext());
        line.setBackgroundColor(WorkbenchTokens.HAIRLINE);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,Math.max(1,dp(.75f)));
        lp.setMarginStart(dp(startDp));
        group.addView(line,lp);
    }
    void divider(){View line=new View(getContext());line.setBackgroundColor(WorkbenchUi.LINE);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.setMargins(dp(12),dp(8),dp(12),dp(8));body.addView(line,lp);}
    /** Stage menus stay in the host window; text editors keep a separate IME-capable window. */
    // An editor can require a separate phone Dialog window, outside the Activity's
    // normal dispatch. Route the mouse only. Fingers and IME interaction stay local.
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        return forwardMouse(event,false)||super.dispatchTouchEvent(event);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event){
        return forwardMouse(event,true)||super.dispatchGenericMotionEvent(event);
    }
    private boolean forwardMouse(MotionEvent event,boolean generic){
        return activity instanceof StageActivity stage && stage.forwardDialogMouse(event,generic);
    }

    void preferHostSurface(){if(!hasEditor(panel)){hostSurface=new HostModalSurface(activity,panel,this::dismiss,this::fit);if(fullCanvasPage)hostSurface.setFullCanvas(true);if(opaqueTransition)hostSurface.setOpaqueTransition(true);}}
    void preferHostSurface(android.widget.FrameLayout targetHost){
        if(targetHost==null){preferHostSurface();return;}
        if(!hasEditor(panel)){hostSurface=new HostModalSurface(targetHost,activity.getCurrentFocus(),panel,this::dismiss,this::fit);if(fullCanvasPage)hostSurface.setFullCanvas(true);if(opaqueTransition)hostSurface.setOpaqueTransition(true);}
    }
    private static boolean hasEditor(View view){
        if(view instanceof EditText)return true;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(hasEditor(group.getChildAt(i)))return true;}
        return false;
    }
    boolean inHost(){return hostSurface!=null;}
    void setPreviewPeek(boolean active,View keepVisible){
        if(previewPeeking==active)return;
        previewPeeking=active;
        if(hostSurface!=null)hostSurface.setPreviewPeek(active);
        if(active){
            bottomScrollFade.setVisibility(View.GONE);
            peekDimmedViews.clear();
            peekOriginalAlphas.clear();
            peekClearedBgViews.clear();
            peekOriginalBgs.clear();
            applyPeekAlpha(panel,keepVisible,0f);
        }else{
            restorePeekAlpha();
            scrollView.post(this::updateScrollFade);
        }
    }
    private boolean applyPeekAlpha(View view,View target,float hiddenAlpha){
        if(view==target)return true;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            boolean contains=false;
            for(int i=0;i<group.getChildCount();i++){
                if(containsView(group.getChildAt(i),target)){contains=true;break;}
            }
            if(contains){
                android.graphics.drawable.Drawable bg=view.getBackground();
                if(bg!=null){
                    peekClearedBgViews.add(view);
                    peekOriginalBgs.add(bg);
                    view.setBackground(null);
                }
                for(int i=0;i<group.getChildCount();i++)applyPeekAlpha(group.getChildAt(i),target,hiddenAlpha);
                return true;
            }
        }
        peekDimmedViews.add(view);
        peekOriginalAlphas.add(view.getAlpha());
        view.setAlpha(hiddenAlpha);
        return false;
    }
    private static boolean containsView(View root,View target){
        if(root==target)return true;
        if(!(root instanceof ViewGroup))return false;
        ViewGroup group=(ViewGroup)root;
        for(int i=0;i<group.getChildCount();i++)if(containsView(group.getChildAt(i),target))return true;
        return false;
    }
    private void restorePeekAlpha(){
        for(int i=0;i<peekClearedBgViews.size();i++){
            peekClearedBgViews.get(i).setBackground(peekOriginalBgs.get(i));
        }
        peekClearedBgViews.clear();
        peekOriginalBgs.clear();
        for(int i=0;i<peekDimmedViews.size();i++){
            peekDimmedViews.get(i).setAlpha(peekOriginalAlphas.get(i));
        }
        peekDimmedViews.clear();
        peekOriginalAlphas.clear();
    }
    @Override public boolean isShowing(){return inHost()?hostSurface.isShowing():super.isShowing();}
    @Override public void setOnDismissListener(android.content.DialogInterface.OnDismissListener listener){dismissed=listener;super.setOnDismissListener(listener);}
    @Override public void show(){if(inHost()){hostSurface.show();fit();}else{fitWindow();super.show();}}
    @Override public void dismiss(){
        if(previewPeeking)setPreviewPeek(false,null);
        if(!inHost()){super.dismiss();return;}
        if(!isShowing())return;hostSurface.dismiss();if(dismissed!=null)dismissed.onDismiss(this);
    }
    /** Dismiss a temporary in-panel choice before leaving the host dialog. */
    void inlineBackAction(Runnable action){navigation.inline(action);}
    void scrollToStart(){scrollView.scrollTo(0,0);}
    int scrollY(){return scrollView==null?0:Math.max(0,scrollView.getScrollY());}
    /** Restores scroll position synchronously before the first visible draw, surviving late inset layout passes. */
    void restoreScrollBeforeDraw(int targetScrollY){
        if(scrollView==null||targetScrollY<=0)return;
        final int minReadyPx=dp(100);
        final int[] deferred={0};
        final boolean[] active={true};
        final ViewTreeObserver[] registeredVto={null};
        final ViewTreeObserver.OnPreDrawListener[] preDrawRef=new ViewTreeObserver.OnPreDrawListener[1];
        final View.OnLayoutChangeListener[] layoutRef=new View.OnLayoutChangeListener[1];
        final View.OnAttachStateChangeListener[] attachRef=new View.OnAttachStateChangeListener[1];
        Runnable cleanupPreDraw=()->{
            ViewTreeObserver vto=registeredVto[0];
            if(vto!=null&&vto.isAlive()&&preDrawRef[0]!=null)vto.removeOnPreDrawListener(preDrawRef[0]);
            if(scrollView.getViewTreeObserver().isAlive()&&preDrawRef[0]!=null){
                scrollView.getViewTreeObserver().removeOnPreDrawListener(preDrawRef[0]);
            }
            registeredVto[0]=null;
            preDrawRef[0]=null;
        };
        Runnable cleanupAll=()->{
            active[0]=false;
            cleanupPreDraw.run();
            if(layoutRef[0]!=null)scrollView.removeOnLayoutChangeListener(layoutRef[0]);
            if(attachRef[0]!=null)scrollView.removeOnAttachStateChangeListener(attachRef[0]);
            layoutRef[0]=null;
            attachRef[0]=null;
        };
        Runnable applyClamp=()->{
            int viewH=scrollView.getHeight();
            int childH=scrollView.getChildCount()>0?scrollView.getChildAt(0).getHeight():body.getHeight();
            if(viewH<=minReadyPx||childH<=0)return;
            int maxScroll=Math.max(0,childH-viewH);
            int clamped=Math.min(targetScrollY,maxScroll);
            if(scrollView.getScrollY()!=clamped)scrollView.scrollTo(0,clamped);
            if(clamped>=targetScrollY)cleanupAll.run();
        };
        preDrawRef[0]=()->{
            if(!active[0]){cleanupAll.run();return true;}
            int viewH=scrollView.getHeight();
            int childH=scrollView.getChildCount()>0?scrollView.getChildAt(0).getHeight():body.getHeight();
            if(viewH<=minReadyPx||childH<=0){
                if(deferred[0]++<2)return false;
                cleanupAll.run();
                return true;
            }
            applyClamp.run();
            cleanupPreDraw.run();
            return true;
        };
        layoutRef[0]=(v,l,t,r,b,ol,ot,or,ob)->{
            if(!active[0])return;
            if(b-t!=ob-ot||r-l!=or-ol)applyClamp.run();
        };
        scrollView.setOnTouchListener((v,event)->{
            if(active[0]&&event.getActionMasked()==MotionEvent.ACTION_DOWN)cleanupAll.run();
            return false;
        });
        attachRef[0]=new View.OnAttachStateChangeListener(){
            @Override public void onViewAttachedToWindow(View v){}
            @Override public void onViewDetachedFromWindow(View v){cleanupAll.run();}
        };
        registeredVto[0]=scrollView.getViewTreeObserver();
        registeredVto[0].addOnPreDrawListener(preDrawRef[0]);
        scrollView.addOnLayoutChangeListener(layoutRef[0]);
        scrollView.addOnAttachStateChangeListener(attachRef[0]);
    }
    @Override public void onBackPressed(){
        if(!isShowing() || navigation.back(this::replaceWith))return;
        if(inHost())dismiss();else super.onBackPressed();
    }
    void fit(){
        if(isShowing())fitWindow();
    }
    private void fitWindow(){
        Rect bounds=WindowCompat.currentWindowBounds(activity);
        WindowInsets metricsInsets=WindowCompat.currentWindowInsets(activity,activity.getWindow().getDecorView());
        Insets safe=fullCanvasPage&&!WindowCompat.areSystemBarsHidden(activity.getWindow())
                ?WindowCompat.systemBarsAndCutoutInsetsIgnoringVisibility(metricsInsets)
                :WindowCompat.systemBarsAndCutoutInsets(metricsInsets);
        WindowInsets root=panel.getRootWindowInsets();int keyboard=WindowCompat.imeInsets(root).bottom;
        int vGap=dp(verticalMarginDp);
        if(inHost()){
            Rect usable=hostSurface.isCustomHost()
                    ?hostSurface.available(bounds,Insets.NONE,0)
                    :hostSurface.available(bounds,safe,keyboard);
            if(fullCanvasPage){
                int hostW=hostSurface.hostWidth()>0?hostSurface.hostWidth():bounds.width();
                int hostH=hostSurface.hostHeight()>0?hostSurface.hostHeight():bounds.height();
                Insets pad=hostSurface.isCustomHost()
                        ?Insets.NONE
                        :Insets.of(usable.left,usable.top,Math.max(0,hostW-usable.right),Math.max(0,hostH-usable.bottom));
                int usableW=Math.max(0,hostW-pad.left-pad.right);
                int usableH=Math.max(0,hostH-pad.top-pad.bottom);
                if(fullCanvasMetricsListener!=null)fullCanvasMetricsListener.onMetrics(usableW,usableH,pad);
                panel.maxHeight=hostH;
                panel.measure(View.MeasureSpec.makeMeasureSpec(hostW,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(hostH,View.MeasureSpec.EXACTLY));
                hostSurface.placeFullCanvas(hostW,hostH);return;
            }
            int width=Math.max(dp(240),Math.min(dp(preferredWidth),usable.width()-dp(32)));
            panel.maxHeight=Math.max(dp(160),usable.height()-vGap*2);
            panel.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(panel.maxHeight,View.MeasureSpec.AT_MOST));
            hostSurface.place(width,panel.getMeasuredHeight(),usable,anchor,centerAnchor,centerBelowAnchor,verticalMarginDp);return;
        }
        if(fullCanvasPage){
            int width=bounds.width();
            int height=bounds.height();
            Insets pad=Insets.of(safe.left,safe.top,safe.right,Math.max(safe.bottom,keyboard));
            int usableW=Math.max(0,width-pad.left-pad.right);
            int usableH=Math.max(0,height-pad.top-pad.bottom);
            if(fullCanvasMetricsListener!=null)fullCanvasMetricsListener.onMetrics(usableW,usableH,pad);
            panel.maxHeight=height;
            WindowManager.LayoutParams attrs=getWindow().getAttributes();
            if(attrs.width!=ViewGroup.LayoutParams.MATCH_PARENT||attrs.height!=ViewGroup.LayoutParams.MATCH_PARENT||attrs.gravity!=Gravity.TOP||attrs.x!=0||attrs.y!=0){
                attrs.width=ViewGroup.LayoutParams.MATCH_PARENT;attrs.height=ViewGroup.LayoutParams.MATCH_PARENT;attrs.gravity=Gravity.TOP;attrs.x=0;attrs.y=0;
                getWindow().setAttributes(attrs);
            }
            return;
        }
        int available=Math.max(dp(160),bounds.height()-safe.top-Math.max(safe.bottom,keyboard)-vGap*2);
        int width=Math.max(dp(240),Math.min(dp(preferredWidth),bounds.width()-safe.left-safe.right-dp(32)));
        boolean resized=panel.maxHeight!=available;panel.maxHeight=available;panel.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(available,View.MeasureSpec.AT_MOST));
        WindowManager.LayoutParams attrs=getWindow().getAttributes();int gravity=Gravity.CENTER,x=0,y=0;
        if(anchor!=null&&anchor.isAttachedToWindow()){
            int[] location=new int[2];anchor.getLocationOnScreen(location);gravity=Gravity.TOP|Gravity.LEFT;
            if(centerAnchor){
                int cx=location[0]+anchor.getWidth()/2-bounds.left-safe.left;
                int cy=location[1]+anchor.getHeight()/2-bounds.top-safe.top;
                x=Math.max(dp(16),Math.min(cx-width/2,bounds.width()-safe.left-safe.right-width-dp(16)));
                y=Math.max(vGap,Math.min(cy-panel.getMeasuredHeight()/2,bounds.height()-safe.top-safe.bottom-panel.getMeasuredHeight()-vGap));
            }else{
                int rawX=centerBelowAnchor?location[0]+(anchor.getWidth()-width)/2-bounds.left-safe.left:location[0]-bounds.left-safe.left;
                x=Math.max(dp(16),Math.min(rawX,bounds.width()-safe.left-safe.right-width-dp(16)));
                y=Math.max(vGap,Math.min(location[1]+anchor.getHeight()+dp(8)-bounds.top-safe.top,bounds.height()-safe.top-safe.bottom-panel.getMeasuredHeight()-vGap));
            }
        }
        if(attrs.width!=width||attrs.height!=WindowManager.LayoutParams.WRAP_CONTENT||attrs.gravity!=gravity||attrs.x!=x||attrs.y!=y){attrs.width=width;attrs.height=WindowManager.LayoutParams.WRAP_CONTENT;attrs.gravity=gravity;attrs.x=x;attrs.y=y;getWindow().setAttributes(attrs);}
        if(resized)panel.requestLayout();
    }
    private int dp(float value){return WorkbenchUi.dp(getContext(),value);}
    private final class Panel extends LinearLayout {
        int maxHeight=Integer.MAX_VALUE;
        @Override public PointerIcon onResolvePointerIcon(MotionEvent event,int index){
            if(!inHost()&&activity instanceof StageActivity stage){
                PointerIcon icon=stage.dialogMouseIcon(event);
                if(icon!=null)return icon;
            }
            PointerIcon child=super.onResolvePointerIcon(event,index);
            return child!=null?child:HostPointerIcons.arrow(getContext());
        }
        Panel(Context c){super(c);}
        @Override protected void onMeasure(int width,int height){int limit=Math.min(maxHeight,View.MeasureSpec.getSize(height));super.onMeasure(width,View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST));}
    }
}
