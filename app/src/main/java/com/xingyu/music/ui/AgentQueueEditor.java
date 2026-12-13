package com.xingyu.music.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;

import com.xingyu.music.agent.AgentRuntime;
import java.util.ArrayList;

/**
 * Composer-owned, purely visual permutation of a bounded (<=20) native batch.
 * A slot never owns the recording: each stable row tracks the finger directly
 * while its neighbours retarget from their actual presentation positions.
 */
final class AgentQueueEditor extends ScrollView {
    private final int rowHeight, first, slop;
    private final ArrayList<Row> order=new ArrayList<>();
    private final FrameLayout canvas;
    private Row lifted;
    private int origin,downScroll;
    private float downY,rawY,downTop;
    private boolean dragging;
    private final int[] screen=new int[2];
    private PopupMenu menu;

    AgentQueueEditor(Context c,AgentRuntime.ChoiceForm form){
        super(c);
        first=form.firstUpcoming;
        rowHeight=Ui.dp(c,48);
        slop=ViewConfiguration.get(c).getScaledTouchSlop();
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalScrollBarEnabled(true);
        setClipToPadding(true);
        canvas=new FrameLayout(c);
        // ScrollView can measure its child with an UNSPECIFIED height. All rows
        // share a layout origin and translation does not affect measurement.
        // Keep every translated slot drawable, touchable and scrollable.
        canvas.setMinimumHeight(form.labels.size()*rowHeight);
        addView(canvas,new ScrollView.LayoutParams(-1,form.labels.size()*rowHeight));
        for(int i=0;i<form.labels.size();i++){
            Row row=new Row(c,i,form.labels.get(i));
            order.add(row);
            canvas.addView(row,new FrameLayout.LayoutParams(-1,rowHeight));
            row.setTranslationY(i*rowHeight);
            row.slot(i);
            if(form.labels.size()==1)row.handle.setVisibility(GONE);
        }
    }

    boolean busy(){return lifted!=null;}
    int[] indices(){
        int[] result=new int[order.size()];
        for(int i=0;i<order.size();i++)result[i]=order.get(i).index;
        return result;
    }

    private final class Row extends LinearLayout {
        final int index;
        final String text;
        final TextView rank;
        final View handle;
        Row(Context c,int i,String caption){
            super(c);setGravity(Gravity.CENTER_VERTICAL);index=i;text=caption;
            rank=Ui.text(c,"",12,Ui.CYAN,true);
            rank.setGravity(Gravity.CENTER);
            rank.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(rank,Ui.lp(Ui.dp(c,44),rowHeight));
            TextView song=Ui.text(c,caption,13,Ui.TEXT,true);
            song.setMaxLines(2);song.setEllipsize(TextUtils.TruncateAt.END);
            addView(song,new LinearLayout.LayoutParams(0,-2,1));
            handle=new View(c){
                final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas g){
                    float x=getWidth()*.5f,y=getHeight()*.5f;
                    pen.setColor(Ui.TEXT_2);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeWidth(Ui.dp(c,1.6f));
                    for(int k=-1;k<=1;k++){
                        float half=Ui.dp(c,k==0?8:6),line=y+Ui.dp(c,k*4);
                        g.drawLine(x-half,line,x+half,line,pen);
                    }
                }
            };
            handle.setFocusable(true);handle.setFocusableInTouchMode(false);
            handle.setOnClickListener(v->alternatives(this));
            handle.setOnTouchListener((v,event)->touch(this,event));
            addView(handle,Ui.lp(rowHeight,rowHeight));
        }
        void slot(int i){
            rank.setText("+"+(first+i));
            handle.setContentDescription("调整顺序："+text+"，待播第 "+(first+i)+" 首，拖动或点击");
        }
        void settle(int slot){
            animate().cancel();
            float target=slot*rowHeight;
            if(SpringMotion.isReducedMotion())setTranslationY(target);
            else animate().translationY(target).setDuration(SpringMotion.selectionDuration())
                    .setInterpolator(SpringMotion.LAND).start();
        }
    }

    private void alternatives(Row row){
        if(lifted!=null||!isAttachedToWindow())return;
        int at=order.indexOf(row);
        menu=new PopupMenu(getContext(),row.handle);
        if(at>0)menu.getMenu().add(0,1,0,"上移一位");
        if(at+1<order.size())menu.getMenu().add(0,2,1,"下移一位");
        menu.setOnMenuItemClickListener(item->{
            if(lifted!=null||!isAttachedToWindow())return false;
            int to=at+(item.getItemId()==1?-1:1);
            relocate(row,to);
            row.announceForAccessibility(row.handle.getContentDescription());
            if(to*rowHeight<getScrollY())scrollTo(0,to*rowHeight);
            else if((to+1)*rowHeight>getScrollY()+getHeight())scrollTo(0,(to+1)*rowHeight-getHeight());
            return true;
        });
        menu.show();
    }
    private boolean touch(Row row,MotionEvent event){
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN -> {
                if(lifted!=null)return false;
                lifted=row;origin=order.indexOf(row);
                row.animate().cancel();
                downTop=row.getTranslationY();downY=rawY=event.getRawY();downScroll=getScrollY();dragging=false;
                requestDisallowInterceptTouchEvent(true);
                row.setTranslationZ(Ui.dp(getContext(),4));
                row.setBackground(Ui.tintedGlass(Ui.CYAN,12,getContext()));
            }
            case MotionEvent.ACTION_MOVE -> {
                if(lifted!=row)return false;
                rawY=event.getRawY();
                dragging|=Math.abs(rawY-downY)>slop;
                if(dragging)follow();
            }
            case MotionEvent.ACTION_UP -> {
                if(lifted!=row)return false;
                boolean tap=!dragging;
                release(false);
                if(tap)row.handle.performClick();
            }
            case MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN -> release(true);
        }
        return true;
    }
    private final Runnable edgeScroll=()->{if(lifted!=null&&dragging)follow();};
    private void follow(){
        removeCallbacks(edgeScroll);
        getLocationOnScreen(screen);
        float y=rawY-screen[1],edge=Math.min(rowHeight*.42f,getHeight()/4f);
        int step=Ui.dp(getContext(),6);
        int scroll=y<edge?-step:y>getHeight()-edge?step:0;
        if(scroll!=0&&canScrollVertically(Integer.signum(scroll))){
            scrollBy(0,scroll);
            postOnAnimation(edgeScroll);
        }
        float top=downTop+(rawY-downY)+(getScrollY()-downScroll);
        top=Math.min(Math.max(top,0),(order.size()-1)*rowHeight);
        lifted.setTranslationY(top);
        int slot=Math.round(top/rowHeight);
        if(order.indexOf(lifted)!=slot){
            relocate(lifted,slot);
            lifted.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }
    private void relocate(Row row,int slot){
        int from=order.indexOf(row);
        order.remove(from);order.add(slot,row);
        for(int i=Math.min(slot,from);i<=Math.max(slot,from);i++){
            Row item=order.get(i);
            item.slot(i);
            if(item!=lifted)item.settle(i);
        }
    }
    private void release(boolean cancel){
        removeCallbacks(edgeScroll);
        if(lifted==null)return;
        Row row=lifted;
        if(cancel)relocate(row,origin);
        row.setTranslationZ(0);row.setBackground(null);
        row.settle(order.indexOf(row));
        lifted=null;dragging=false;
        requestDisallowInterceptTouchEvent(false);
    }
    @Override protected void onDetachedFromWindow(){
        release(true);
        if(menu!=null)menu.dismiss();
        for(Row row:order)row.animate().cancel();
        super.onDetachedFromWindow();
    }
}
