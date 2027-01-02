package cn.paperfly.workbench;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.function.IntConsumer;

/** Shared Obsidian Glass primitives, independent of storage and live windows. */
final class WorkbenchUi {
    static final int INK=WorkbenchTokens.INK,MUTED=WorkbenchTokens.TERTIARY,MUTED_READABLE=WorkbenchTokens.SECONDARY,ACCENT=WorkbenchTokens.ACCENT,ON_ACCENT=WorkbenchTokens.ON_ACCENT;
    static final int SURFACE=WorkbenchTokens.SURFACE,TILE=WorkbenchTokens.ELEVATED,FIELD=WorkbenchTokens.ELEVATED,GROUP=WorkbenchTokens.GROUP,GROUP_CARD=WorkbenchTokens.GROUP;
    static final int LINE=WorkbenchTokens.HAIRLINE,RIM=WorkbenchTokens.RIM,DANGER=WorkbenchTokens.DANGER,DANGER_SURFACE=WorkbenchTokens.DANGER_BG,SUCCESS=WorkbenchTokens.SUCCESS;
    static final int SCOPE_BG=WorkbenchTokens.INFO_BG,SCOPE_INK=WorkbenchTokens.INFO,STATUS_ON_BG=WorkbenchTokens.ACTIVE_TILE,STATUS_OFF_BG=WorkbenchTokens.GROUP;
    private WorkbenchUi(){}
    static int dp(Context c,float value){return Math.round(value*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable shape(Context c,int color,float radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;}
    static RippleDrawable touch(Context c,int color,float radius){return new RippleDrawable(ColorStateList.valueOf(0x28ffffff),shape(c,color,radius),shape(c,0xffffffff,radius));}
    static RippleDrawable touchBorder(Context c,int color,int strokeColor,float radius){
        GradientDrawable fill=shape(c,color,radius);
        fill.setStroke(Math.max(1,dp(c,.75f)),strokeColor);
        return new RippleDrawable(ColorStateList.valueOf(0x28ffffff),fill,shape(c,0xffffffff,radius));
    }
    static Drawable glass(Context c,float radius){
        return glass(c,radius,0xd61a1d22,0xe6121418,RIM,0x18ffffff);
    }
    static Drawable glassBorderless(Context c,float radius){
        return glass(c,radius,0xd61a1d22,0xe6121418,0,0x18ffffff);
    }
    static Drawable glassPanel(Context c,float radius,boolean frosted){
        return glass(c,radius,frosted?0xbe1b1e24:0xee191c21,frosted?0xcf13161b:0xf5111317,
                RIM,frosted?0x1cffffff:0x14ffffff);
    }
    private static Drawable glass(Context c,float radius,int startTint,int endTint,int rim,int highlight){
        GradientDrawable base=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{startTint,endTint});
        base.setCornerRadius(dp(c,radius));
        if(rim!=0)base.setStroke(Math.max(1,dp(c,.75f)),rim);
        GradientDrawable sheen=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{highlight,0x06ffffff,0x00ffffff});
        sheen.setCornerRadius(dp(c,radius));
        return new LayerDrawable(new Drawable[]{base,sheen});
    }
    static Drawable panel(Context c,float radius){
        return surface(c,radius,WorkbenchTokens.PANEL_TOP,WorkbenchTokens.PANEL_BOTTOM);
    }
    static Drawable menuPanel(Context c,float radius){
        return surface(c,radius,WorkbenchTokens.POPOVER_TOP,WorkbenchTokens.POPOVER_BOTTOM);
    }
    static Drawable surface(Context c,float radius,int top,int bottom){
        return new WorkbenchSurface(c,radius,top,bottom,WorkbenchTokens.RIM,WorkbenchTokens.HIGHLIGHT);
    }
    static Drawable porcelain(Context c,float radius){
        return shape(c,ACCENT,radius);
    }
    private static RippleDrawable ripple(Context c,Drawable fill,float radius){
        return new RippleDrawable(ColorStateList.valueOf(0x24ffffff),fill,shape(c,0xffffffff,radius));
    }
    static Drawable keycap(Context c,boolean primary,float radius){
        return ripple(c,primary?porcelain(c,radius):shape(c,WorkbenchTokens.ELEVATED,radius),radius);
    }
    static Drawable option(Context c,boolean selected,float radius){
        return ripple(c,shape(c,selected?WorkbenchTokens.ACCENT:WorkbenchTokens.GROUP,radius),radius);
    }
    static Drawable segment(Context c,boolean selected,float radius){
        return ripple(c,shape(c,selected?WorkbenchTokens.ACCENT:0,radius),radius);
    }
    static void styleOption(TextView button,boolean active){
        button.setSelected(active);
        button.setTextColor(active?ON_ACCENT:WorkbenchTokens.SECONDARY);
        button.setBackground(option(button.getContext(),active,12));
    }
    static void styleSegment(TextView button,boolean active){
        button.setSelected(active);
        button.setTextColor(active?ON_ACCENT:WorkbenchTokens.SECONDARY);
        button.setBackground(segment(button.getContext(),active,10));
    }
    static GradientDrawable segmentedTrack(Context c,float radius){
        GradientDrawable background=shape(c,WorkbenchTokens.SEG_TRACK,radius);
        background.setStroke(Math.max(1,dp(c,.75f)),0x16ffffff);
        return background;
    }
    static GradientDrawable sliderWell(Context c,float radius){
        GradientDrawable background=shape(c,WorkbenchTokens.SLIDER_WELL,radius);
        background.setStroke(Math.max(1,dp(c,.75f)),0x14ffffff);
        return background;
    }
    static GradientDrawable field(Context c,float radius){
        GradientDrawable background=shape(c,0x14ffffff,radius);
        background.setStroke(Math.max(1,dp(c,.75f)),LINE);
        return background;
    }
    static GradientDrawable groupCard(Context c,float radius){
        GradientDrawable background=shape(c,WorkbenchTokens.GROUP,radius);
        background.setStroke(Math.max(1,dp(c,.75f)),0x18ffffff);
        return background;
    }
    static TextView text(Context c,String value,int sp,int color){return text(c,value,(float)sp,color);}
    static TextView text(Context c,String value,float sp,int color){TextView t=new TextView(c);t.setText(value);t.setTextSize(Math.max(WorkbenchTokens.MIN_SP,sp));t.setTextColor(color);t.setIncludeFontPadding(false);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
    static LinearLayout column(Context c){LinearLayout b=new LinearLayout(c);b.setOrientation(LinearLayout.VERTICAL);return b;}
    static void space(LinearLayout box,int height){box.addView(new View(box.getContext()),new LinearLayout.LayoutParams(1,dp(box.getContext(),height)));}
    static void section(LinearLayout box,String label){Context c=box.getContext();TextView t=text(c,label,12,MUTED);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setPadding(dp(c,4),dp(c,18),0,dp(c,8));box.addView(t);}
    static ImageView icon(Context c,WorkbenchIcon.Kind kind,int color){ImageView v=new ImageView(c);v.setImageDrawable(new WorkbenchIcon(kind,color));v.setScaleType(ImageView.ScaleType.FIT_CENTER);v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;}
    static ImageButton iconButton(Context c,WorkbenchIcon.Kind kind,String label){ImageButton b=new ImageButton(c);b.setImageDrawable(new WorkbenchIcon(kind,INK));b.setScaleType(ImageView.ScaleType.FIT_CENTER);b.setPadding(dp(c,12),dp(c,12),dp(c,12),dp(c,12));b.setBackground(touch(c,0,24));b.setContentDescription(label);b.setTooltipText(label);HostPointerIcons.setHand(b);return b;}
    static Button button(Context c,String label,boolean primary){Button b=new Button(c);b.setText(label);b.setTextSize(14);b.setAllCaps(false);b.setIncludeFontPadding(false);b.setGravity(Gravity.CENTER);b.setTextColor(primary?ON_ACCENT:INK);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setPadding(dp(c,14),dp(c,10),dp(c,14),dp(c,10));b.setMinHeight(dp(c,48));b.setMinimumHeight(dp(c,48));b.setMinWidth(0);b.setMinimumWidth(0);b.setStateListAnimator(null);b.setBackground(keycap(c,primary,14));HostPointerIcons.setHand(b);return b;}
    static LinearLayout row(Context c,WorkbenchIcon.Kind glyph,String label,String detail,boolean arrow,boolean danger){
        return row(c,glyph,label,detail,arrow,danger,false);
    }
    static LinearLayout row(Context c,WorkbenchIcon.Kind glyph,String label,String detail,boolean arrow,boolean danger,boolean selected){
        int fg=selected?WorkbenchTokens.ON_ACCENT:(danger?DANGER:INK);
        int subFg=selected?WorkbenchTokens.ON_ACCENT_SUB:MUTED;
        LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(c,14),dp(c,12),dp(c,14),dp(c,12));row.setMinimumHeight(dp(c,56));row.setBackground(selected?option(c,true,14):touch(c,0,14));
        if(glyph!=null)row.addView(icon(c,glyph,fg),new LinearLayout.LayoutParams(dp(c,22),dp(c,22)));
        LinearLayout words=column(c);TextView title=text(c,label,15,fg);title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));words.addView(title);
        if(detail!=null&&!detail.isEmpty()){TextView subtitle=text(c,detail,12,subFg);subtitle.setPadding(0,dp(c,4),0,0);subtitle.setMaxLines(2);subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);words.addView(subtitle);}
        LinearLayout.LayoutParams wl=new LinearLayout.LayoutParams(0,-2,1);wl.leftMargin=dp(c,glyph==null?0:14);row.addView(words,wl);
        if(arrow){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(c,16),dp(c,16));lp.leftMargin=dp(c,8);row.addView(icon(c,WorkbenchIcon.Kind.NEXT,subFg),lp);}
        row.setFocusable(true);HostPointerIcons.setHand(row);return row;
    }
    static LinearLayout menuRow(Context c,WorkbenchIcon.Kind glyph,String label,boolean danger){
        LinearLayout row=new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(c,10),dp(c,5),dp(c,10),dp(c,5));
        row.setMinimumHeight(dp(c,48));
        row.setBackground(touch(c,0,11));
        row.setFocusable(true);
        row.setContentDescription(label);
        HostPointerIcons.setHand(row);
        if(glyph!=null){
            row.addView(icon(c,glyph,danger?DANGER:MUTED),new LinearLayout.LayoutParams(dp(c,18),dp(c,18)));
        }
        TextView title=text(c,label,14,danger?DANGER:INK);
        title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
        if(glyph!=null)lp.setMarginStart(dp(c,10));
        row.addView(title,lp);
        return row;
    }
    static EditText input(Context c,String hint){EditText input=new EditText(c);input.setSingleLine();input.setTextSize(16);input.setTextColor(INK);input.setHintTextColor(MUTED);input.setHint(hint);input.setPadding(dp(c,16),dp(c,14),dp(c,16),dp(c,14));input.setBackground(field(c,14));input.setSelectAllOnFocus(true);input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});return input;}
    static Switch toggle(Context c,LinearLayout box,String label,String detail,boolean checked){
        LinearLayout row=row(c,null,label,detail,false,false);Switch toggle=new Switch(c);toggle.setShowText(false);toggle.setContentDescription(label);toggle.setChecked(checked);
        styleSwitch(toggle);
        row.addView(toggle);row.setOnClickListener(v->toggle.setChecked(!toggle.isChecked()));box.addView(row);return toggle;
    }
    static void styleSwitch(Switch toggle){
        styleSwitch(toggle,40,23,17,3,WorkbenchTokens.SWITCH_ON_TRACK,WorkbenchTokens.SWITCH_ON_THUMB);
    }
    static void styleCompactSwitch(Switch toggle){
        styleSwitch(toggle,36,21,15,3,WorkbenchTokens.SWITCH_ON_TRACK,WorkbenchTokens.SWITCH_ON_THUMB);
    }
    static void styleInvertedCompactSwitch(Switch toggle){
        styleSwitch(toggle,36,21,15,3,WorkbenchTokens.SWITCH_INV_ON_TRACK,WorkbenchTokens.SWITCH_INV_ON_THUMB);
    }
    private static void styleSwitch(Switch toggle,int trackWDp,int trackHDp,int thumbDp,int insetDp,int onTrackColor,int onThumbColor){
        Context c=toggle.getContext();
        int trackW=dp(c,trackWDp),trackH=dp(c,trackHDp),thumbSize=dp(c,thumbDp),inset=dp(c,insetDp);
        GradientDrawable trackOn=new GradientDrawable();
        trackOn.setShape(GradientDrawable.RECTANGLE);
        trackOn.setSize(trackW,trackH);
        trackOn.setCornerRadius(trackH/2f);
        trackOn.setColor(onTrackColor);
        trackOn.setPadding(inset,inset,inset,inset);
        GradientDrawable trackOff=new GradientDrawable();
        trackOff.setShape(GradientDrawable.RECTANGLE);
        trackOff.setSize(trackW,trackH);
        trackOff.setCornerRadius(trackH/2f);
        trackOff.setColor(WorkbenchTokens.SWITCH_OFF_TRACK);
        trackOff.setPadding(inset,inset,inset,inset);
        android.graphics.drawable.StateListDrawable track=new android.graphics.drawable.StateListDrawable();
        track.addState(new int[]{android.R.attr.state_checked},trackOn);
        track.addState(new int[]{},trackOff);

        GradientDrawable thumbOnCore=new GradientDrawable();
        thumbOnCore.setShape(GradientDrawable.OVAL);
        thumbOnCore.setSize(thumbSize,thumbSize);
        thumbOnCore.setColor(onThumbColor);
        GradientDrawable thumbOffCore=new GradientDrawable();
        thumbOffCore.setShape(GradientDrawable.OVAL);
        thumbOffCore.setSize(thumbSize,thumbSize);
        thumbOffCore.setColor(WorkbenchTokens.SWITCH_OFF_THUMB);
        android.graphics.drawable.StateListDrawable thumb=new android.graphics.drawable.StateListDrawable();
        thumb.addState(new int[]{android.R.attr.state_checked},new android.graphics.drawable.InsetDrawable(thumbOnCore,0,inset,0,inset));
        thumb.addState(new int[]{},new android.graphics.drawable.InsetDrawable(thumbOffCore,0,inset,0,inset));

        toggle.setTrackTintList(null);
        toggle.setThumbTintList(null);
        toggle.setTrackDrawable(track);
        toggle.setThumbDrawable(thumb);
        toggle.setSwitchMinWidth(trackW);
        toggle.refreshDrawableState();
        toggle.jumpDrawablesToCurrentState();
        HostPointerIcons.setHand(toggle, toggle.isEnabled());
    }
    static void slider(Context c, LinearLayout box, String label, int initial, int min, int max,
                       int defaultValue, String suffix, IntConsumer onSelect) {
        slider(c, box, label, initial, min, max, defaultValue, suffix, onSelect, false);
    }

    interface SliderState {
        void show(Integer progress, boolean enabled);
    }

    static SliderState slider(Context c, LinearLayout box, String label, int initial, int min, int max,
                              int defaultValue, String suffix, IntConsumer onSelect, boolean live) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text(c, label, 15, INK), new LinearLayout.LayoutParams(0, -2, 1));
        TextView reset = text(c, "恢复默认", 12, MUTED_READABLE);
        reset.setGravity(Gravity.CENTER);
        reset.setFocusable(true);
        reset.setBackground(touch(c, 0, 10));
        reset.setMinimumWidth(dp(c, 80));
        reset.setMinimumHeight(dp(c, 40));
        reset.setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4));
        HostPointerIcons.setHand(reset);
        row.addView(reset, new LinearLayout.LayoutParams(-2, -2));
        TextView value = text(c, "", 13, INK);
        value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        value.setGravity(Gravity.CENTER);
        value.setBackground(shape(c, TILE, 99));
        value.setMinimumWidth(dp(c, 60));
        value.setMinimumHeight(dp(c, 28));
        value.setPadding(dp(c, 6), dp(c, 3), dp(c, 6), dp(c, 3));
        row.addView(value, new LinearLayout.LayoutParams(-2, -2));
        box.addView(row);

        SeekBar bar = new SeekBar(c);
        bar.setMin(min);
        bar.setMax(max);
        bar.setKeyProgressIncrement(1);
        bar.setProgress(initial);
        value.setText(bar.getProgress() + suffix);
        bar.setProgressTintList(ColorStateList.valueOf(INK));
        bar.setThumbTintList(ColorStateList.valueOf(0xffffffff));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x30ffffff));
        bar.setContentDescription(label);
        HostPointerIcons.setHand(bar);
        box.addView(bar, new LinearLayout.LayoutParams(-1, dp(c, 46)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean tracking;
            @Override public void onStartTrackingTouch(SeekBar s) { tracking = true; }
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                value.setText(progress + suffix);
                // Keyboard and accessibility adjustments have no touch release.
                if (fromUser && (live || !tracking)) onSelect.accept(progress);
            }
            @Override public void onStopTrackingTouch(SeekBar s) {
                tracking = false;
                if (!live) onSelect.accept(s.getProgress());
            }
        });
        reset.setOnClickListener(v -> {
            bar.setProgress(defaultValue);
            onSelect.accept(defaultValue);
        });
        return (progress, enabled) -> {
            if (bar.isEnabled() != enabled) {
                bar.setEnabled(enabled);
                reset.setEnabled(enabled);
                HostPointerIcons.setHand(reset, enabled);
                HostPointerIcons.setHand(bar, enabled);
                reset.setAlpha(enabled ? 1f : 0.5f);
                bar.setAlpha(enabled ? 1f : 0.5f);
            }
            if (progress == null) value.setText("—");
            else {
                bar.setProgress(progress);
                value.setText(progress + suffix);
            }
        };
    }
    static Button optionButton(Context c, String label, boolean active) {
        Button button = new Button(c);
        button.setText(label);
        button.setAllCaps(false);
        button.setIncludeFontPadding(false);
        button.setTextSize(12.5f);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setPadding(dp(c, 4), 0, dp(c, 4), 0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(c, 35));
        button.setMinimumHeight(dp(c, 35));
        button.setStateListAnimator(null);
        styleSegment(button, active);
        HostPointerIcons.setHand(button);
        return button;
    }

    static final class Choices extends LinearLayout {
        private int selected;
        private Runnable changed;
        void onChange(Runnable listener) { changed = listener; }

        Choices(Context c, String[] labels, int initial) { this(c, labels, initial, null); }

        Choices(Context c, String[] labels, int initial, IntConsumer onSelect) {
            super(c);
            selected = initial;
            int pad = dp(c, 3);
            setPadding(pad, pad, pad, pad);
            setBackground(segmentedTrack(c, 13));
            for (int i = 0; i < labels.length; i++) {
                final int index = i;
                Button button = optionButton(c, labels[i], i == initial);
                LayoutParams params = new LayoutParams(0, -2, 1);
                if (i > 0) params.setMarginStart(dp(c, 2));
                addView(button, params);
                button.setOnClickListener(v -> {
                    if (index != selected) {
                        if (selected >= 0 && selected < getChildCount())
                            styleSegment((Button) getChildAt(selected), false);
                        selected = index;
                        styleSegment(button, true);
                        if (changed != null) changed.run();
                    }
                    if (onSelect != null) onSelect.accept(index);
                });
            }
        }

        int selected() { return selected; }
    }
}
