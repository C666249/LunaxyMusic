package com.xingyu.music.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import com.xingyu.music.agent.AgentRuntime;
import java.util.TreeSet;

/** An unresolved, native choice only exists in the active composer. Selection is inert until Apply. */
final class AgentChoicePanel extends LinearLayout {
    interface Submit {void send(int[] indices,String label);}
    private final TreeSet<Integer> selected=new TreeSet<>();
    private boolean settled;
    AgentChoicePanel(Context c,AgentRuntime.ChoiceForm form,Submit submit){
        super(c);setOrientation(VERTICAL);
        int pad=Ui.dp(c,12);setPadding(pad,Ui.dp(c,6),pad,Ui.dp(c,2));setBackground(Ui.functionalGlass(16,c));
        TextView heading=Ui.text(c,form.title+(form.multiple?" · 可多选":""),14,Ui.TEXT,true);
        if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        addView(heading,Ui.lp(-1,-2));
        ListView list=new ListView(c);
        list.setDivider(null);list.setFocusableInTouchMode(false);list.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        int rowH=Ui.dp(c,48);
        // Scroll candidates, not the entire conversation/composer. Never measure all queue rows.
        addView(list,Ui.lp(-1,Math.min(rowH*form.labels.size(),Math.max(rowH,Math.min(rowH*3,c.getResources().getDisplayMetrics().heightPixels/5)))));
        LinearLayout actions=Ui.row(c);addView(actions,Ui.lp(-1,-2));
        TextView cancel=action(c,"取消"),apply=action(c,"确认选择");
        actions.addView(cancel,new LinearLayout.LayoutParams(0,rowH,1));actions.addView(apply,new LinearLayout.LayoutParams(0,rowH,1));
        apply.setTextColor(Ui.CYAN);apply.setEnabled(false);apply.setAlpha(.45f);
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return form.labels.size();}
            public Object getItem(int i){return form.labels.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View old,ViewGroup parent){
                Row row=old instanceof Row?(Row)old:new Row(c);
                row.bind(i,form.labels.get(i),selected.contains(i),false);return row;
            }
        });
        list.setOnItemClickListener((parent,view,i,id)->{
            if(settled)return;
            if(form.multiple&&selected.contains(i))selected.remove(i);
            else{
                if(!form.multiple)selected.clear();
                if(selected.size()<20)selected.add(i);
            }
            for(int j=0;j<list.getChildCount();j++)if(list.getChildAt(j) instanceof Row row)
                row.bind(row.position,form.labels.get(row.position),selected.contains(row.position),true);
            apply.setEnabled(!selected.isEmpty());apply.setAlpha(selected.isEmpty()?.45f:1f);
            apply.setText(form.multiple&&!selected.isEmpty()?"确认选择（"+selected.size()+"）":"确认选择");
        });
        cancel.setOnClickListener(v->{if(!settled){settled=true;submit.send(null,"取消选择");}});
        apply.setOnClickListener(v->{
            if(settled||selected.isEmpty())return;settled=true;
            int[] indices=new int[selected.size()];int n=0;for(int at:selected)indices[n++]=at;
            submit.send(indices,indices.length==1?"选择："+form.labels.get(indices[0]):"已选择 "+indices.length+" 首歌曲");
        });
        if(!SpringMotion.isReducedMotion()){
            addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->setPivotY(b-t));setAlpha(.5f);setScaleY(.94f);setTranslationY(Ui.dp(c,8));
            animate().alpha(1f).scaleY(1f).translationY(0f).setDuration(205).setInterpolator(SpringMotion.SOFT).start();
        }
    }
    private static TextView action(Context c,String label){
        TextView t=Ui.text(c,label,13,Ui.TEXT_2,true);t.setGravity(Gravity.CENTER);
        t.setFocusable(true);t.setFocusableInTouchMode(false);Ui.applyRipple(t,0x3375aadf);return t;
    }
    private static final class Row extends LinearLayout{
        final TextView label;final Mark mark;int position;
        Row(Context c){super(c);setGravity(Gravity.CENTER_VERTICAL);
            setLayoutParams(new android.widget.AbsListView.LayoutParams(-1,Ui.dp(c,48)));
            label=Ui.text(c,"",13,Ui.TEXT,false);label.setMaxLines(2);label.setEllipsize(TextUtils.TruncateAt.END);
            mark=new Mark(c);addView(label,new LinearLayout.LayoutParams(0,-2,1));addView(mark,Ui.lp(Ui.dp(c,26),Ui.dp(c,26)));
        }
        void bind(int i,String text,boolean chosen,boolean animate){
            position=i;label.setText(text);setActivated(chosen);setContentDescription(text+(chosen?"，已选":"，未选"));mark.drawTo(chosen,animate);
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
