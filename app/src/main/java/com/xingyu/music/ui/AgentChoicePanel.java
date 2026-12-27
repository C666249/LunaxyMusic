package com.xingyu.music.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Rect;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.animation.PathInterpolator;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import com.xingyu.music.agent.AgentRuntime;
import java.util.LinkedHashSet;

/** An unresolved, native choice only exists in the active composer. Selection is inert until Apply. */
final class AgentChoicePanel extends LinearLayout {
    interface Submit {void send(int[] indices,String label);}
    private final LinkedHashSet<Integer> selected=new LinkedHashSet<>();
    private boolean settled;
    private float revealFraction;
    private ValueAnimator drawerMotion;
    private int motionGeneration;
    private final Rect revealClip = new Rect();
    private static final PathInterpolator DRAWER_EASE = new PathInterpolator(.20f,.76f,.23f,1f);
    private final Runnable onFraction;
    private final Runnable edit;
    AgentChoicePanel(Context c,AgentRuntime.ChoiceForm form,Submit submit,Runnable edit,Runnable onFraction){
        super(c);setOrientation(VERTICAL);
        this.edit=edit;this.onFraction=onFraction;
        int pad=Ui.dp(c,14);setPadding(pad,Ui.dp(c,13),pad,Ui.dp(c,8));
        if(form.queueBefore!=null){
            buildPreview(c,form,submit);
            addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->applyReveal(revealFraction));
            return;
        }
        TextView heading=Ui.text(c,form.title,15,Ui.TEXT,true);
        heading.setPadding(Ui.dp(c,4),0,Ui.dp(c,4),Ui.dp(c,5));
        if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        addView(heading,Ui.lp(-1,-2));
        if(form.multiple){
            TextView hint=Ui.text(c,"按点选顺序排列，点第二次取消选择",12,Ui.TEXT_2,false);
            hint.setPadding(Ui.dp(c,4),0,0,Ui.dp(c,4));addView(hint,Ui.lp(-1,-2));
        }
        ListView list=new ListView(c);
        list.setDivider(new android.graphics.drawable.ColorDrawable(0x20839bb5));list.setDividerHeight(1);
        list.setFocusableInTouchMode(false);list.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        int rowH=Ui.dp(c,48);
        // Scroll candidates, not the entire conversation/composer. Never measure all queue rows.
        int visible=Math.min(form.labels.size(),c.getResources().getDisplayMetrics().heightPixels<Ui.dp(c,600)?2:3);
        addView(list,Ui.lp(-1,rowH*visible+visible-1));
        LinearLayout actions=Ui.row(c);addView(actions,Ui.lp(-1,-2));
        TextView cancel=action(c,"取消"),apply=action(c,"确认选择");
        addActions(c,actions,cancel,apply);
        int cap=form.multiple?(form.expectedCount>0?Math.min(form.expectedCount,20):20):1;
        apply.setTextColor(Ui.CYAN);
        apply.setMaxLines(1);
        apply.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        updateApply(apply,form);
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return form.labels.size();}
            public Object getItem(int i){return form.labels.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View old,ViewGroup parent){
                Row row=old instanceof Row?(Row)old:new Row(c);
                row.bind(i,form.labels.get(i),orderOf(i),form.multiple,false);return row;
            }
        });
        list.setOnItemClickListener((parent,view,i,id)->{
            if(settled)return;
            if(form.multiple&&selected.contains(i))selected.remove(i);
            else{
                if(!form.multiple)selected.clear();
                if(selected.size()>=cap){
                    android.widget.Toast.makeText(c,"最多选择 "+cap+" 首，先取消一首再换选",android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                selected.add(i);
            }
            for(int j=0;j<list.getChildCount();j++)if(list.getChildAt(j) instanceof Row row)
                row.bind(row.position,form.labels.get(row.position),orderOf(row.position),form.multiple,true);
            updateApply(apply,form);
        });
        cancel.setOnClickListener(v->{if(!settled){settled=true;submit.send(null,"取消选择");}});
        apply.setOnClickListener(v->{
            if(settled||!validCount(form))return;settled=true;
            int[] indices=new int[selected.size()];int n=0;for(int at:selected)indices[n++]=at;
            submit.send(indices,indices.length==1?"选择："+form.labels.get(indices[0]):"已选择 "+indices.length+" 首歌曲");
        });
        addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->applyReveal(revealFraction));
    }

    private void buildPreview(Context c,AgentRuntime.ChoiceForm form,Submit submit){
        int rowH=Ui.dp(c,48),count=form.labels.size();
        TextView heading=Ui.text(c,form.title+(count>1?"  ·  拖动右侧调序":"")+"  ·  不切歌",14,Ui.TEXT,true);
        if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        heading.setPadding(0,Ui.dp(c,5),0,Ui.dp(c,5));addView(heading,Ui.lp(-1,-2));
        for(String line:new String[]{"原来     "+form.queueBefore,"调整后  "+form.queueAfter}){
            TextView caption=Ui.text(c,line,12,Ui.TEXT_2,false);
            caption.setMaxLines(2);caption.setEllipsize(TextUtils.TruncateAt.END);
            caption.setPadding(0,0,0,Ui.dp(c,4));addView(caption,Ui.lp(-1,-2));
        }
        AgentQueueEditor editor=new AgentQueueEditor(c,form);
        int display=c.getResources().getDisplayMetrics().heightPixels;
        addView(editor,Ui.lp(-1,Math.max(rowH,Math.min(rowH*Math.min(count,4),display/4))));
        LinearLayout actions=Ui.row(c);
        TextView cancel=action(c,"取消"),apply=action(c,"确认排队");
        apply.setTextColor(Ui.CYAN);
        addActions(c,actions,cancel,apply);
        addView(actions,Ui.lp(-1,-2));
        cancel.setOnClickListener(v->{if(!settled){settled=true;submit.send(null,"取消预览");}});
        apply.setOnClickListener(v->{
            if(settled||editor.busy())return;
            settled=true;submit.send(editor.indices(),"确认按预览顺序排队（"+count+" 首）");
        });
    }

    private void addActions(Context c,LinearLayout actions,TextView cancel,TextView apply){
        TextView other=action(c,"其他 · 编辑");
        other.setContentDescription("其他，编辑原话后重新发送");
        other.setOnClickListener(v->{if(!settled){settled=true;edit.run();}});
        actions.setPadding(0,Ui.dp(c,6),0,0);
        int h=Ui.dp(c,48);
        actions.addView(cancel,new LinearLayout.LayoutParams(0,h,.65f));
        actions.addView(other,new LinearLayout.LayoutParams(0,h,1.1f));
        apply.setBackground(Ui.stroke(0x243faada,18f,0x4858c9fd,c));
        actions.addView(apply,new LinearLayout.LayoutParams(0,h,1.35f));
    }

    private boolean validCount(AgentRuntime.ChoiceForm form) {
        return !selected.isEmpty() && selected.size()<=20
                && (form.expectedCount<=0 || selected.size()==form.expectedCount);
    }

    private void updateApply(TextView apply, AgentRuntime.ChoiceForm form) {
        boolean ready=validCount(form);
        apply.setEnabled(ready);
        apply.setAlpha(ready?1f:.5f);
        String count=form.expectedCount>0?selected.size()+"/"+form.expectedCount:Integer.toString(selected.size());
        apply.setText(form.multiple&&(form.expectedCount>0||!selected.isEmpty())?"确认选择（"+count+"）":"确认选择");
    }

    private int orderOf(int position) {
        int rank=0;
        for(int index:selected) {
            rank++;
            if(index==position)return rank;
        }
        return 0;
    }

    float visibleFraction() { return revealFraction; }

    // Full layout height is reserved exactly once. The glass and content are revealed from
    // the composer edge without scaling text, moving the IME or remeasuring at each frame.
    private void applyReveal(float fraction) {
        revealFraction=Math.max(0f,Math.min(1f,fraction));
        onFraction.run();
        if(revealFraction>=.999f){setClipBounds(null);return;}
        int width=getWidth(), height=getHeight();
        int top=height-Math.round(height*revealFraction);
        revealClip.set(0,top,width,height);
        setClipBounds(revealClip);
    }

    void enter(float priorFraction) {
        applyReveal(SpringMotion.isReducedMotion()?1f:priorFraction);
        moveDrawerTo(1f,null);
    }

    void retire(Runnable after) {
        settled=true;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        moveDrawerTo(0f,after);
    }

    void stopDrawer() {
        motionGeneration++;
        if(drawerMotion!=null){drawerMotion.cancel();drawerMotion=null;}
    }

    private void moveDrawerTo(float target,Runnable after) {
        stopDrawer(); int generation=motionGeneration;
        float gap=Math.abs(target-revealFraction);
        if(SpringMotion.isReducedMotion()||!isAttachedToWindow()||gap<.005f){
            applyReveal(target);if(after!=null)after.run();return;
        }
        ValueAnimator motion=ValueAnimator.ofFloat(revealFraction,target);drawerMotion=motion;
        motion.setInterpolator(DRAWER_EASE);
        motion.setDuration(Math.max(80L,Math.round((target>0?265f:190f)*gap)));
        motion.addUpdateListener(a->{if(generation==motionGeneration)applyReveal((float)a.getAnimatedValue());});
        motion.addListener(new android.animation.AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(android.animation.Animator a){
                if(generation!=motionGeneration)return;
                drawerMotion=null;applyReveal(target);if(after!=null)after.run();
            }
        });
        motion.start();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if(settled)return false;
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN&&event.getY()<getHeight()*(1f-revealFraction))return false;
        return super.dispatchTouchEvent(event);
    }

    @Override protected void onDetachedFromWindow(){stopDrawer();super.onDetachedFromWindow();}
    private static TextView action(Context c,String label){
        TextView t=Ui.text(c,label,13,Ui.TEXT_2,true);t.setGravity(Gravity.CENTER);t.setMaxLines(1);
        t.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        t.setFocusable(true);t.setFocusableInTouchMode(false);Ui.applyRipple(t,0x3375aadf);return t;
    }
    private static final class Row extends LinearLayout{
        final TextView label,rank;final Mark mark;int position;
        Row(Context c){super(c);setGravity(Gravity.CENTER_VERTICAL);
            setPadding(Ui.dp(c,6),0,Ui.dp(c,6),0);
            setLayoutParams(new android.widget.AbsListView.LayoutParams(-1,Ui.dp(c,48)));
            label=Ui.text(c,"",13,Ui.TEXT,false);label.setMaxLines(2);label.setEllipsize(TextUtils.TruncateAt.END);
            mark=new Mark(c);addView(mark,Ui.lp(Ui.dp(c,26),Ui.dp(c,26)));
            label.setPadding(Ui.dp(c,9),0,0,0);addView(label,new LinearLayout.LayoutParams(0,-2,1));
            rank=Ui.text(c,"",12,Ui.CYAN,true);rank.setGravity(Gravity.CENTER);
            rank.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(rank,Ui.lp(Ui.dp(c,24),-2));
        }
        void bind(int i,String text,int order,boolean multiple,boolean animate){
            position=i;
            boolean chosen=order>0;
            if(!text.contentEquals(label.getText()))label.setText(text);
            rank.setVisibility(multiple?VISIBLE:GONE);
            rank.setText(chosen&&multiple?Integer.toString(order):"");
            setActivated(chosen);
            label.setTextColor(chosen?Ui.CYAN:Ui.TEXT);
            setBackground(chosen?Ui.round(0x1857c2ff,13,getContext()):null);
            setContentDescription(text+(!chosen?"，未选":multiple?"，已选，第 "+order+" 首":"，已选"));
            mark.drawTo(chosen,animate);
        }
    }
    /** Reversible ink, one shape, including a no-animation accessibility path. */
    private static final class Mark extends View{
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);final Path path=new Path(),part=new Path();final PathMeasure length=new PathMeasure();
        ValueAnimator anim;float progress;boolean target;
        Mark(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(Ui.dp(c,1.8f));pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);}
        void drawTo(boolean chosen,boolean animate){
            if(animate&&target==chosen)return;
            target=chosen;if(anim!=null)anim.cancel();float to=chosen?1f:0f;
            if(!animate||SpringMotion.isReducedMotion()){progress=to;invalidate();return;}
            anim=ValueAnimator.ofFloat(progress,to);anim.setDuration(165);anim.setInterpolator(SpringMotion.SOFT);
            anim.addUpdateListener(a->{progress=(float)a.getAnimatedValue();invalidate();});anim.start();
        }
        protected void onDraw(Canvas c){float w=getWidth(),h=getHeight();pen.setColor(0x557e9dbb);c.drawCircle(w*.5f,h*.5f,w*.34f,pen);
            path.reset();path.moveTo(w*.30f,h*.50f);path.lineTo(w*.45f,h*.64f);path.lineTo(w*.71f,h*.36f);
            length.setPath(path,false);part.reset();length.getSegment(0,length.getLength()*Math.min(1,Math.max(0,progress)),part,true);pen.setColor(Ui.CYAN);c.drawPath(part,pen);}
        protected void onDetachedFromWindow(){if(anim!=null)anim.cancel();super.onDetachedFromWindow();}
    }
}
