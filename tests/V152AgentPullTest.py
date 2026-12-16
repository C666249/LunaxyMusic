"""V153: exercise production touch dispatch, lifecycle, buttons and a one-shot top sheet.

The stubs provide Android events and record drawing properties, not a replacement recognition
or animation algorithm. Pixel output, device dispatch and IME behavior still need an Android run.
"""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess

src = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/xingyu/music'
activity = (src / 'MainActivity.java').read_text(encoding='utf-8')
start = activity.index('    @Override protected void onPause()')
dispatch = activity[start:activity.index('    private void configureSystemSplashExit()', start)]
buttons = activity[activity.index('    private void showAgentPanel()'):activity.index('    private void handleAgentLaunchIntent(')]
focus = activity[activity.index('    @Override public void onWindowFocusChanged('):activity.index('    private void buildShell()')]
stubs = {
    'android/view/MotionEvent.java': """
package android.view;
public class MotionEvent {
    public static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5,ACTION_POINTER_UP=6;
    private int action; private final long time; private final float[] points;
    public MotionEvent(int action,long time,float... points){this.action=action;this.time=time;this.points=points;}
    public int getActionMasked(){return action;} public int getActionIndex(){return getPointerCount()-1;}
    public int getPointerCount(){return points.length/3;}
    public int getPointerId(int i){return (int)points[i*3];}
    public int findPointerIndex(int id){for(int i=0;i<getPointerCount();i++)if(getPointerId(i)==id)return i;return -1;}
    public float getX(int i){return points[i*3+1];} public float getY(int i){return points[i*3+2];}
    public long getEventTime(){return time;}
    public void setAction(int a){action=a;} public void recycle(){}
    public static MotionEvent obtain(MotionEvent e){return new MotionEvent(e.action,e.time,e.points);}
}
""",
    'android/view/View.java': """
package android.view;
public class View {
    public static final int VISIBLE=0,GONE=8,IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
    public int visibility,access,height=1600,mounts;
    public float y,alpha=1,firstY,hiddenY; public boolean focus,touchFocusable;
    public interface OnLayoutChangeListener { void moved(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob); }
    OnLayoutChangeListener resize;
    public void addOnLayoutChangeListener(OnLayoutChangeListener l){resize=l;}
    public void removeOnLayoutChangeListener(OnLayoutChangeListener l){if(resize==l)resize=null;}
    public void resize(int px){height=px;if(resize!=null)resize.moved(this,0,0,720,px,0,0,0,0);}
    public boolean isFocusableInTouchMode(){return touchFocusable;}
    public void setFocusableInTouchMode(boolean flag){touchFocusable=flag;}
    public void requestFocus(){focus=touchFocusable && visibility==VISIBLE;}
    public boolean hasFocus(){return focus;} public void clearFocus(){focus=false;}
    public void setTranslationY(float value){y=value;} public float getTranslationY(){return y;}
    public void setScaleX(float s){} public void setScaleY(float s){}
    public void setAlpha(float value){alpha=value;} public int getWidth(){return 720;} public int getHeight(){return height;}
    public int getVisibility(){return visibility;}
    public void setVisibility(int v){if(v==VISIBLE){mounts++;firstY=y;}else hiddenY=y;visibility=v;}
    public void setImportantForAccessibility(int a){access=a;} public int getImportantForAccessibility(){return access;}
    public View animate(){return this;} public void cancel(){} public Object getWindowToken(){return this;}
    public void setPivotX(float v){} public void setPivotY(float v){} public void getLocationInWindow(int[] xy){}
    public View translationY(float v){y=v;return this;} public View alpha(float v){alpha=v;return this;}
    public View scaleX(float v){return this;} public View scaleY(float v){return this;}
    public View setDuration(long ms){return this;} public View setInterpolator(Object i){return this;}
    Runnable end;
    public View withEndAction(Runnable r){end=r;return this;} public void start(){Runnable r=end;end=null;if(r!=null)r.run();}
}
""",
    'android/view/animation/PathInterpolator.java': """
package android.view.animation;
public class PathInterpolator { public PathInterpolator(float a,float b,float c,float d){} }
""",
    'android/animation/Animator.java': 'package android.animation; public class Animator {}',
    'android/animation/AnimatorListenerAdapter.java': """
package android.animation;
public class AnimatorListenerAdapter { public void onAnimationEnd(Animator a){} }
""",
    'android/animation/ValueAnimator.java': """
package android.animation;
public class ValueAnimator extends Animator {
    public static ValueAnimator clock;
    public interface Listener {void update(ValueAnimator a);}
    Listener listener; AnimatorListenerAdapter end;
    float from,to,value;
    public static boolean enabled=true; public static boolean areAnimatorsEnabled(){return enabled;}
    public static ValueAnimator ofFloat(float a,float b){ValueAnimator v=new ValueAnimator();v.from=a;v.to=b;return v;}
    public void setDuration(long ms){} public void setInterpolator(Object i){}
    public void addUpdateListener(Listener l){listener=l;} public void addListener(AnimatorListenerAdapter a){end=a;}
    public void cancel(){end.onAnimationEnd(this);} public void start(){clock=this;frame(0);}
    public Object getAnimatedValue(){return value;}
    public void frame(float t){value=from+(to-from)*t;listener.update(this);if(t==1)end.onAnimationEnd(this);}
}
""",
    'com/xingyu/music/ui/SpringMotion.java': """
package com.xingyu.music.ui;
public final class SpringMotion {
    public static boolean reduced; public static boolean isReducedMotion(){return reduced;}
    public static Object SNAPPY,PRESS,TAB_PAGE,SOFT;
    public static long pressDownDuration(){return 1;} public static long pressUpDuration(){return 1;}
    public static long sheetDuration(){return 1;} public static long fadeDuration(){return 1;}
    public static long selectionDuration(){return 1;}
}
""",
    'PullCheck.java': """
import android.view.*;
import android.animation.ValueAnimator;
import static android.view.MotionEvent.*;
import com.xingyu.music.ui.*;
import com.xingyu.music.agent.AgentTwoFingerWake;

class Parent {
    int cancels;
    protected void onPause(){} public void onWindowFocusChanged(boolean f){}
    public boolean dispatchTouchEvent(MotionEvent e){if(e.getActionMasked()==ACTION_CANCEL)cancels++;return false;}
}
public class PullCheck extends Parent {
    View agentPanel=new View(),safeLayer=new View(),playerOverlay,modalOverlay,onboardingOverlay,contextCoachOverlay;
    boolean playerClosing,miniPlayerMorphDragging;
    Object activePlayerHeroAnimator,activePlaylistSharedAnimator;
    class ReorderGestureController {
        boolean isActive(){return true;} int events;
        void consumeGlobalTouch(MotionEvent e){events++;} void emergencyAbort(){throw new AssertionError();}
    }
    ReorderGestureController activeReorderController;
    static class Context { static final String INPUT_METHOD_SERVICE="ime"; }
    class InputMethodManager { int hides; void hideSoftInputFromWindow(Object w,int flags){hides++;} }
    InputMethodManager ime=new InputMethodManager();
    Object getSystemService(String s){return ime;}
    PullCheck getResources(){return this;} PullCheck getDisplayMetrics(){return this;}
    float density=2;
    static class Ui {static int dp(Object c,int n){return n;}}
    class Renderer {boolean rendering=true; void setRendering(boolean value){rendering=value;}}
    Renderer nowSeekFlow,miniProgress,miniResolverStatus=new Renderer(),detailResolverStatus=new Renderer();
    boolean playerVisualsResumed;
    void stopAgentVoiceInput(){}
    void applyImmersiveStatusBar(){}
    PullCheck main=this; void postDelayed(Runnable r,long ms){}
    View agentNavItem=new View(),appRoot=new View();
    int prepares;
    void prepareAgentPanel(){prepares++;}
""" + dispatch + focus + buttons + """
    long t;
    PullCheck(){agentPanel.setVisibility(View.GONE);safeLayer.y=3;}
    boolean event(int action,float... points){t+=16;return dispatchTouchEvent(new MotionEvent(action,t,points));}
    void first(){event(ACTION_DOWN,7,0,0);}
    void second(){event(ACTION_POINTER_DOWN,7,0,0,11,200,0);}
    void pair(){first();second();}
    boolean move(float dp){return event(ACTION_MOVE,7,0,2*dp,11,200,2*dp);}
    void release(float dp){
        check(event(ACTION_POINTER_UP,7,0,2*dp,11,200,2*dp),"consume pointer up");
        check(event(ACTION_MOVE,7,0,2*dp),"consume trailing single move");
        check(event(ACTION_UP,7,0,2*dp),"consume terminal up");
    }
    static void check(boolean c,String name){if(!c)throw new AssertionError(name);}
    void untouched(String name){
        check(prepares==0 && cancels==0 && agentPanel.mounts==0 && ime.hides==0 && !agentPanel.focus,name);
        closed(name);
    }
    void closed(String name){check(agentPanel.visibility==View.GONE && agentPanel.y==0
            && safeLayer.y==3 && safeLayer.access==0 && !agentPull.ownsPanel()
            && !agentPanel.touchFocusable && !agentPull.isSettling(),name);}
    void opened(String name){check(agentPanel.visibility==View.VISIBLE && agentPanel.y==0
            && agentPanel.alpha==1 && safeLayer.y==3 && agentPanel.access==0 && agentPull.ownsPanel()
            && !agentPull.isSettling(),name);}

    public static void main(String[] args) {
        PullCheck s=new PullCheck(); s.first();s.event(ACTION_MOVE,7,0,70);s.second();s.move(80);s.untouched("single scroll + late pointer");
        s=new PullCheck();s.first();s.t+=400;s.second();s.move(80);s.untouched("timeout");
        s=new PullCheck();s.pair();s.event(ACTION_MOVE,7,90,5,11,290,8);s.move(90);s.untouched("horizontal lock");
        s=new PullCheck();s.pair();s.event(ACTION_MOVE,7,-22,122,11,222,122);s.untouched("pinching while travelling down");
        s=new PullCheck();s.pair();s.event(ACTION_MOVE,7,0,-40,11,200,-40);s.move(85);s.untouched("upward lock");
        s=new PullCheck();s.pair();s.activeReorderController=s.new ReorderGestureController();s.move(85);
        s.untouched("reorder");check(s.activeReorderController.events==1,"reorder still owns MOVE");
        s=new PullCheck();s.modalOverlay=new View();s.pair();s.move(85);s.untouched("modal owns touches");
        s=new PullCheck();s.pair();s.event(ACTION_MOVE,7,0,150,17,200,150);s.untouched("missing pointer id");
        s=new PullCheck();s.pair();s.move(24);s.event(ACTION_POINTER_DOWN,7,0,48,11,200,48,13,100,40);
        s.untouched("third finger");
        s=new PullCheck();s.pair();s.move(32);s.event(ACTION_CANCEL);s.closed("cancel");
        check(s.cancels==1 && s.prepares==0 && s.ime.hides==0,"only original cancel reaches child");
        s=new PullCheck();s.pair();s.move(31);s.event(ACTION_MOVE,7,-50,108,11,250,108);s.untouched("late pinch before threshold");
        s=new PullCheck();s.pair();check(!s.move(10) && !s.move(26) && !s.move(51),"no premature ownership");
        s.untouched("subthreshold has no preview");
        check(!s.event(ACTION_POINTER_UP,7,0,102,11,200,102) && !s.event(ACTION_UP,7,0,102),"no child cancellation");
        s.untouched("subthreshold release");

        // V152 failed on this exact sequence: a visible preview after 24dp,
        // then a late change of span aborted a swipe that had already crossed 52dp.
        s=new PullCheck();s.pair();s.move(24);s.untouched("no flicker at 24dp");
        check(s.move(56),"commit on move");
        ValueAnimator entry=ValueAnimator.clock;
        check(s.agentPanel.firstY==-1600 && s.agentPanel.y==-1600 && s.safeLayer.y==3,"first frame starts offscreen");
        check(s.ime.hides==1 && s.agentPanel.focus,"surface focus only");
        entry.frame(.4f);float y=s.agentPanel.y;
        check(y<0 && y>-1600 && s.safeLayer.y==3,"panel falls over a static page");
        check(s.event(ACTION_MOVE,7,-20,210,11,220,210),"late splay consumed");
        for (int i=0;i<80;i++)check(s.move(i),"repeated move");
        check(s.agentPanel.y==y && ValueAnimator.clock==entry,"no finger tracking or restart");
        s.release(26);entry.frame(1);s.opened("late splay and reversal cannot retract");
        check(s.prepares==1 && s.agentPanel.mounts==1 && s.cancels==1 && s.ime.hides==1,"single mount and child cancel");
        check(!s.event(ACTION_DOWN,7,0,0) && !s.event(ACTION_UP,7,0,0),"next touch goes to panel");
        s.hideAgentPanel();ValueAnimator closing=ValueAnimator.clock;closing.frame(.5f);
        check(s.agentPanel.y<0 && s.agentPanel.y>-1600 && s.safeLayer.y==3,"exit towards top");
        s.hideAgentPanel();check(ValueAnimator.clock==closing,"duplicate close does not restart");
        closing.frame(1);s.closed("after exit");check(s.agentPanel.hiddenY==-1600,"hide before transform reset");
        s.pair();check(s.move(60),"reopen");s.release(60);ValueAnimator.clock.frame(1);s.opened("reopen");
        check(s.agentPanel.mounts==2 && s.cancels==2,"one entry per stream");

        s=new PullCheck();s.playerOverlay=new View();s.playerOverlay.y=8;s.agentPanel.height=0;s.pair();
        check(s.event(ACTION_MOVE,11,200,104,7,0,104),"pointer indices may swap");
        check(s.agentPanel.firstY==-1600,"zero-height first layout fallback");
        ValueAnimator.clock.frame(.5f);s.agentPanel.resize(1500);
        check(s.agentPanel.y==-750 && s.playerOverlay.y==8 && s.safeLayer.y==3,"resize; player and lyrics stationary");
        ValueAnimator.clock.frame(1);s.opened("animation may finish before pointer up");
        check(s.playerOverlay.access==4 && s.safeLayer.access==0,"only active source hidden to accessibility");
        s.release(52);s.hideAgentPanel();ValueAnimator.clock.frame(1);s.closed("player reverse");
        check(s.playerOverlay.access==0 && s.playerOverlay.y==8,"player restored");

        s=new PullCheck();s.pair();s.release(66);ValueAnimator.clock.frame(1);s.opened("fast pointer-up-only swipe");
        s=new PullCheck();s.pair();s.move(36);s.onWindowFocusChanged(false);s.move(70);s.untouched("lost focus before commit");
        s=new PullCheck();s.pair();s.move(72);entry=ValueAnimator.clock;entry.frame(.3f);s.onPause();
        check(!s.miniResolverStatus.rendering && !s.detailResolverStatus.rendering,"pause stops both playback status surfaces");
        s.opened("pause during entry");s.release(70);entry.frame(.75f);s.opened("late frame ignored");
        s.hideAgentPanel();closing=ValueAnimator.clock;closing.frame(.3f);s.onWindowFocusChanged(false);
        closing.frame(1);s.closed("focus loss during close");

        s=new PullCheck();s.pair();s.move(74);entry=ValueAnimator.clock;entry.frame(.6f);
        check(s.event(ACTION_CANCEL),"swallow terminal cancel");y=s.agentPanel.y;
        s.hideAgentPanel();closing=ValueAnimator.clock;entry.frame(1);
        check(s.agentPanel.y==y && closing!=entry,"back during entry reverses without jumping");
        closing.frame(.5f);y=s.agentPanel.y;s.showAgentPanel();
        check(s.agentPanel.y==y,"button relaunch retargets");closing.frame(1);ValueAnimator.clock.frame(1);
        s.opened("stale close ignored");
        s.hideAgentPanel();closing=ValueAnimator.clock;
        check(s.event(ACTION_DOWN,7,0,0),"in-flight touch captured");closing.frame(1);
        check(s.event(ACTION_UP,7,0,0),"touch cannot leak after close");s.closed("completed exit");
        s.showAgentPanel();check(s.agentPanel.visibility==View.VISIBLE && !s.agentPull.ownsPanel(),"ordinary button still works");
        s.hideAgentPanel();s.closed("ordinary button close");

        SpringMotion.reduced=true;
        s=new PullCheck();s.pair();s.move(25);s.untouched("reduced no preview");
        check(s.move(70),"reduced commit");s.release(70);s.opened("reduced open");
        s.hideAgentPanel();s.closed("reduced close");
        SpringMotion.reduced=false;ValueAnimator.enabled=false;
        s=new PullCheck();s.pair();s.move(70);s.release(70);s.opened("system animations disabled");
        s.hideAgentPanel();s.closed("system animations disabled close");
        System.out.println("PASS V153 production dispatch: conflicts, no preview, one-shot wake, stale callbacks, lifecycle, reverse, buttons, accessibility, IME request and reduced motion");
    }
}
"""
}
with TemporaryDirectory() as tmp:
    files = [src/'agent/AgentTwoFingerWake.java', src/'ui/AgentPullTransition.java']
    for name, content in stubs.items():
        path = Path(tmp) / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding='utf-8')
        files.append(path)
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', tmp, *map(str, files)], check=True)
    subprocess.run(['java', '-cp', tmp, 'PullCheck'], check=True)
