package com.xingyu.music.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.xingyu.music.agent.AgentTasteFeedback;
import com.xingyu.music.agent.AgentTasteFeedback.*;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local controls for verified recommendation rows. Nothing here can play, save
 * a song to a playlist, send a new prompt or authorize a pending operation. */
final class AgentFeedbackCard extends LinearLayout {
    private static final ExecutorService EDITOR=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"Lunaxy-Feedback");t.setDaemon(true);return t;
    });
    private final AgentTasteFeedback store;
    private final Offer offer;
    private final TextView caption, status;
    private int index;
    private boolean editing;

    AgentFeedbackCard(Context c,AgentTasteFeedback store,Offer offer,Runnable manage){
        super(c);this.offer=offer;this.store=store;
        int inset=Ui.dp(c,12);
        setOrientation(VERTICAL);setPadding(inset,0,inset,Ui.dp(c,8));
        setBackground(Ui.labOpticalGlass(20,Ui.PURPLE,c));
        LinearLayout header=Ui.row(c);
        header.addView(new IconView(c,IconView.Type.TUNE,Ui.PURPLE),Ui.lp(Ui.dp(c,18),Ui.dp(c,18)));
        header.addView(Ui.text(c,offer.filtered()?"  已按偏好筛选":"  调整推荐",13,Ui.TEXT,true),slot());
        TextView edit=action(c,"管理偏好",Ui.CYAN);
        edit.setOnClickListener(v->{if(!editing)manage.run();});
        header.addView(edit,Ui.lp(Ui.dp(c,78),-2));
        addView(header,Ui.lp(-1,-2));
        caption=Ui.text(c,"",13,Ui.TEXT,true);
        status=Ui.text(c,"",11.5f,Ui.TEXT_2,false);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        if(offer.items().isEmpty())return;
        LinearLayout tracks=Ui.row(c);
        caption.setEllipsize(TextUtils.TruncateAt.END);caption.setMaxLines(2);
        tracks.addView(caption,slot());
        if(offer.items().size()>1){
            for(int delta:new int[]{-1,1}){
                FrameLayout arrow=Ui.iconButton(c,IconView.Type.BACK,44,Ui.TEXT_2,Color.TRANSPARENT);
                // Flip only the glyph. Keep the control's hit box and accessibility
                // geometry untransformed, including while the press spring runs.
                if(delta>0)arrow.getChildAt(0).setRotation(180f);
                arrow.setContentDescription(delta>0?"下一条推荐":"上一条推荐");
                arrow.setOnClickListener(v->{if(!editing)select(delta);});
                tracks.addView(arrow,Ui.lp(Ui.dp(c,46),Ui.dp(c,48)));
            }
        }
        addView(tracks,Ui.lp(-1,-2));
        LinearLayout buttons=Ui.row(c);
        buttons.setBackground(Ui.segmentedSurface(15,c));
        for(Action x:Action.values()){
            String label=switch(x){case MORE->"多来点这种";case HIDE_TRACK->"这首不喜欢";case MUTE->"今晚别推这类";};
            TextView button=action(c,label,x==Action.MORE?Ui.CYAN:Ui.TEXT);
            button.setOnClickListener(v->respond(x));
            buttons.addView(button,new LinearLayout.LayoutParams(0,-2,x==Action.MUTE?1.2f:1f));
        }
        addView(buttons,Ui.lp(-1,-2));
        status.setPadding(0,Ui.dp(c,7),0,Ui.dp(c,3));
        addView(status,Ui.lp(-1,-2));
        select(0);
    }
    boolean editing(){return editing;}
    boolean offerEmpty(){return offer.items().isEmpty();}
    private static LayoutParams slot(){return new LayoutParams(0,-2,1);}
    private static TextView action(Context c,String title,int color){
        TextView button=Ui.text(c,title,12.5f,color,true);
        button.setGravity(Gravity.CENTER);button.setMinHeight(Ui.dp(c,48));button.setMaxLines(2);
        button.setFocusable(true);button.setFocusableInTouchMode(false);
        Ui.applyRipple(button,0);return button;
    }
    void select(int delta){
        index=(index+delta+offer.items().size())%offer.items().size();
        Item item=offer.items().get(index);
        caption.setText((index+1)+"/"+offer.items().size()+"   "+item.title()+" · "+item.artist());
        status.setText("前两项只影响下次推荐 · 「这类」按"+item.basis());
        if(delta==0||SpringMotion.isReducedMotion())return;
        caption.animate().cancel();
        caption.setTranslationX(delta*Ui.dp(getContext(),9));
        caption.animate().translationX(0).setDuration(SpringMotion.selectionDuration()).setInterpolator(SpringMotion.SOFT).start();
    }
    private void respond(Action x){
        if(editing||!isShown())return;
        Item seed=offer.items().get(index);
        Scope scope=x==Action.MUTE?Scope.NIGHT:Scope.NEXT;
        editing=true;status.setText("正在更新本机偏好…");
        EDITOR.execute(()->{
            try{
                Rule saved=store.add(seed,x,scope);
                post(()->{
                    editing=false;
                    status.setText(saved.label()+" · "+scopeText(saved)+"。可在管理里修改。");
                });
            }catch(Exception e){post(()->{editing=false;status.setText("没能核验偏好，请打开管理检查。");});}
        });
    }
    private static String scopeText(Rule rule){
        return switch(rule.scope()){
            case NEXT -> "仅本对话下次推荐";
            case NIGHT -> "至 "+DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(ZoneId.systemDefault())
                    .format(Instant.ofEpochMilli(rule.end()));
            case ALWAYS -> "长期";
        };
    }

    /** Management remains reachable from the suggestion strip, including if a
     * filter removes every row or the original conversation was discarded. */
    static final class Manager extends FrameLayout {
        private final AgentTasteFeedback store;
        private final LinearLayout box,rows;
        private final TextView message;
        private boolean saving,closing;
        private final Runnable onClosed;
        private float fraction;
        private android.animation.ValueAnimator animator;
        Manager(Context c, AgentTasteFeedback store, int bottom, StarfieldView stars, LabBackdropFrame transcript,Runnable onClosed){
            super(c);this.store=store;this.onClosed=onClosed;
            setElevation(Ui.dp(c,24));setOnClickListener(v->close());setClickable(true);
            int inset=Ui.dp(c,14);
            setPadding(inset,inset,inset,bottom+inset);
            box=Ui.column(c);box.setClickable(true);box.setPadding(inset,Ui.dp(c,4),inset,inset);
            box.setBackground(Build.VERSION.SDK_INT>=33&&!Ui.isReducedTransparency()
                    ?new LabLiquidGlassDrawable(box,24f,stars,null,transcript,null,null,LabLiquidGlassDrawable.presetValues(2))
                    :Ui.transientGlass(24,c));
            LinearLayout head=Ui.row(c);
            head.addView(Ui.text(c,"推荐偏好",16,Ui.TEXT,true),slot());
            TextView done=action(c,"完成",Ui.CYAN);done.setOnClickListener(v->close());
            head.addView(done,Ui.lp(Ui.dp(c,60),-2));
            box.addView(head,Ui.lp(-1,-2));
            message=Ui.text(c,"只管 Agent 推荐，不改收藏和播放。今晚至本地早上 6 点。",12,Ui.TEXT_2,false);
            message.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            box.addView(message,Ui.lp(-1,-2));
            ScrollView scroll=new ScrollView(c){
                @Override protected void onMeasure(int widthSpec,int heightSpec){
                    int desired=(int)(getResources().getDisplayMetrics().heightPixels*.52f);
                    super.onMeasure(widthSpec,MeasureSpec.makeMeasureSpec(Math.min(MeasureSpec.getSize(heightSpec),desired),
                            MeasureSpec.AT_MOST));
                }
            };
            rows=Ui.column(c);
            scroll.addView(rows,new ScrollView.LayoutParams(-1,-2));
            box.addView(scroll,new LinearLayout.LayoutParams(-1,-2,1));
            addView(box,Ui.frame(-1,-2,Gravity.BOTTOM));
            box.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->drawAt(fraction));
            refresh(null);
        }
        private void refresh(RunnableEdit change) {
            if(saving||closing)return;
            saving=true;
            EDITOR.execute(()->{
                try{
                    if(change!=null)change.run();
                    List<Rule> data=store.rules();
                    post(()->{
                        saving=false;if(closing)return;
                        rows.removeAllViews();
                        if(change!=null)message.setText("已更新 · 今晚至本地早上 6 点，下次仅限当前对话。");
                        if(data.isEmpty()){
                            TextView empty=Ui.text(getContext(),"还没有主动设置的推荐偏好。跳过一首歌不会被记为不喜欢。",13,Ui.TEXT,false);
                            empty.setPadding(0,Ui.dp(getContext(),16),0,0);rows.addView(empty,Ui.lp(-1,-2));
                        }
                        for(Rule rule:data)bind(rule);
                    });
                }catch(Exception error){post(()->{saving=false;message.setText("偏好可能已更新或过期，请重新打开核对。");});}
            });
        }
        private void bind(Rule r){
            Context c=getContext();
            TextView text=Ui.text(c,r.label()+" · "+scopeText(r),13,Ui.TEXT,true);
            text.setPadding(0,Ui.dp(c,17),0,Ui.dp(c,6));rows.addView(text,Ui.lp(-1,-2));
            LinearLayout switches=Ui.row(c);switches.setBackground(Ui.segmentedSurface(15,c));
            for(Scope s:Scope.values()){
                String label=switch(s){case NEXT->"仅下次";case NIGHT->"今晚";case ALWAYS->"长期";};
                TextView option=action(c,label,s==r.scope()?Ui.CYAN:Ui.TEXT_2);
                option.setSelected(s==r.scope());
                if(option.isSelected())option.setBackground(Ui.tintedGlass(Ui.CYAN,15,c));
                option.setContentDescription(label+"："+r.label());
                option.setOnClickListener(v->{if(s!=r.scope())refresh(()->store.change(r,s));});
                switches.addView(option,slot());
            }
            TextView delete=action(c,"移除",Ui.RED);delete.setContentDescription("移除："+r.label());
            delete.setOnClickListener(v->refresh(()->store.remove(r)));switches.addView(delete,slot());
            rows.addView(switches,Ui.lp(-1,-2));
        }
        void open(){move(1f);}
        void close(){if(!closing&&!saving){closing=true;move(0f);}}
        private void drawAt(float value){
            fraction=Math.min(1f,Math.max(0f,value));
            setBackgroundColor(Color.argb(Math.round(86*fraction),0,0,0));
            int bottom=box.getHeight();
            box.setClipBounds(fraction>=.999f?null:new Rect(0,Math.round(bottom*(1-fraction)),box.getWidth(),bottom));
        }
        private void move(float to){
            if(animator!=null)animator.cancel();
            if(SpringMotion.isReducedMotion()||Math.abs(to-fraction)<.01f){settle(to);return;}
            animator=android.animation.ValueAnimator.ofFloat(fraction,to);
            animator.setInterpolator(SpringMotion.TAB_SELECTION);
            animator.setDuration(Math.max(70L,Math.round(SpringMotion.sheetDuration()*Math.abs(to-fraction))));
            animator.addUpdateListener(v->drawAt((float)v.getAnimatedValue()));
            animator.addListener(new android.animation.AnimatorListenerAdapter(){
                boolean cancelled;
                @Override public void onAnimationCancel(android.animation.Animator a){cancelled=true;}
                @Override public void onAnimationEnd(android.animation.Animator a){if(!cancelled)settle(to);}
            });
            animator.start();
        }
        private void settle(float to){drawAt(to);if(to==0f)onClosed.run();}
        @Override protected void onDetachedFromWindow(){if(animator!=null)animator.cancel();super.onDetachedFromWindow();}
        private interface RunnableEdit {void run() throws Exception;}
    }
}
