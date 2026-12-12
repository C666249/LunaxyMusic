"""Exercise production touch dispatch, pull recognizer and transition using a controllable JVM frame clock.

The stubs provide Android events and record drawing properties, not a replacement recognition
or animation algorithm. Pixel output, device dispatch and IME behavior still need an Android run.
"""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess

src = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/xingyu/music'
activity = (src / 'MainActivity.java').read_text(encoding='utf-8')
start = activity.index('    private final AgentTwoFingerWake agentTwoFingerWake')
dispatch = activity[start:activity.index('    private void configureSystemSplashExit()', start)]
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
    'android/graphics/Rect.java': """
package android.graphics;
public class Rect {
    public int right,bottom;
    public boolean isEmpty(){return right<=0||bottom<=0;}
    public void set(int a,int b,int w,int h){right=w;bottom=h;}
}
""",
    'android/graphics/Outline.java': """
package android.graphics;
public class Outline {
    public void setEmpty(){} public void setRoundRect(int x,int y,int r,int b,float c){}
}
""",
    'android/view/ViewOutlineProvider.java': """
package android.view;
public abstract class ViewOutlineProvider {
    public abstract void getOutline(View view,android.graphics.Outline outline);
}
""",
    'android/view/View.java': """
package android.view;
import android.graphics.Rect;
public class View {
    public static final int VISIBLE=0,GONE=8,IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
    public int visibility,access; public float y,alpha=1; public Rect clip; public boolean focus,rounded;
    public interface OnLayoutChangeListener { void moved(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob); }
    public void addOnLayoutChangeListener(OnLayoutChangeListener l){} public void removeOnLayoutChangeListener(OnLayoutChangeListener l){}
    public void setFocusableInTouchMode(boolean flag){} public void requestFocus(){focus=true;}
    public void setTranslationY(float value){y=value;} public float getTranslationY(){return y;}
    public void setScaleX(float s){} public void setScaleY(float s){}
    public void setAlpha(float value){alpha=value;} public int getWidth(){return 720;} public int getHeight(){return 1600;}
    public int getVisibility(){return visibility;} public void setVisibility(int v){visibility=v;}
    public void setImportantForAccessibility(int a){access=a;} public int getImportantForAccessibility(){return access;}
    public ViewOutlineProvider getOutlineProvider(){return null;} public void setOutlineProvider(ViewOutlineProvider p){}
    public void invalidateOutline(){} public void setClipBounds(Rect r){clip=r;} public Rect getClipBounds(){return clip;}
    public boolean getClipToOutline(){return rounded;} public void setClipToOutline(boolean v){rounded=v;}
    public View animate(){return this;} public void cancel(){} public Object getWindowToken(){return this;}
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
    public static boolean areAnimatorsEnabled(){return true;}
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
public final class SpringMotion { public static boolean reduced; public static boolean isReducedMotion(){return reduced;} }
""",
    'PullCheck.java': """
import android.view.*;
import android.animation.ValueAnimator;
import static android.view.MotionEvent.*;
import com.xingyu.music.ui.*;
import com.xingyu.music.agent.AgentTwoFingerWake;

class Parent {
    int cancels;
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
    int prepares;
    void prepareAgentPanel(){prepares++;}
""" + dispatch + """
    long t;
    PullCheck(){agentPanel.setVisibility(View.GONE);safeLayer.y=3;}
    boolean event(int action,float... points){t+=16;return dispatchTouchEvent(new MotionEvent(action,t,points));}
    void first(){event(ACTION_DOWN,7,0,0);}
    void second(){event(ACTION_POINTER_DOWN,7,0,0,11,200,0);}
    void pair(){first();second();}
    boolean move(float dp){return event(ACTION_MOVE,7,0,2*dp,11,200,2*dp);}
    void release(float dp){event(ACTION_POINTER_UP,7,0,2*dp,11,200,2*dp);event(ACTION_UP,7,0,2*dp);}
    static void check(boolean c,String name){if(!c)throw new AssertionError(name);}
    void untouched(String name){check(prepares==0 && cancels==0 && !agentPull.ownsPanel(),name);}
    void closed(String name){check(agentPanel.visibility==View.GONE && agentPanel.clip==null && !agentPanel.rounded
            && safeLayer.y==3 && safeLayer.access==0 && !agentPull.ownsPanel(),name);}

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
        ValueAnimator.clock.frame(1);s.closed("third finger retracts");
        s=new PullCheck();s.pair();s.move(32);s.event(ACTION_CANCEL);ValueAnimator.clock.frame(1);s.closed("cancel");
        s=new PullCheck();s.pair();s.move(31);s.event(ACTION_MOVE,7,-50,108,11,250,108);ValueAnimator.clock.frame(1);s.closed("late pinch");
        s=new PullCheck();s.pair();check(!s.move(10),"slop leaked");check(s.move(26),"claim");
        check(s.agentPanel.clip != null && s.agentPanel.rounded && s.safeLayer.y>3 && s.cancels==1,"mounted and pushed");
        float before=s.agentPanel.clip.bottom+s.agentPanel.y;
        check(s.event(ACTION_MOVE,11,200,92,7,0,92),"pointer indices may swap");
        float after=s.agentPanel.clip.bottom+s.agentPanel.y;
        check(Math.abs(after-before-40)<1.01f && s.cancels==1,"pixel-accurate tracking, single child cancellation");
        s.release(51);ValueAnimator.clock.frame(1);s.closed("subthreshold");
        check(s.ime.hides==0 && !s.agentPanel.focus,"cancel does not change focus");
        s=new PullCheck();s.pair();s.move(112);s.move(26);s.release(26);ValueAnimator.clock.frame(1);s.closed("reversal");
        s=new PullCheck();s.playerOverlay=new View();s.pair();s.move(52);s.release(52);
        check(s.agentPanel.focus && s.ime.hides==1,"surface focus only");
        ValueAnimator.clock.frame(.5f);
        check(s.playerOverlay.y>0 && s.safeLayer.y==3 && s.agentPanel.clip.bottom>800,"player and lyrics source");
        ValueAnimator.clock.frame(1);
        check(s.agentPanel.visibility==View.VISIBLE && s.agentPanel.clip==null && s.agentPanel.y==0
            && s.playerOverlay.y==0 && s.playerOverlay.access==4,"full bounds and accessibility");
        s.agentPull.settle(false,0);ValueAnimator closing=ValueAnimator.clock;closing.frame(.14f);
        int currentEdge=s.agentPanel.clip.bottom;
        s.pair();s.move(12);check(Math.abs(currentEdge-s.agentPanel.clip.bottom)<=1,"retarget without snapping");
        closing.frame(1);check(s.agentPull.isDragging(),"stale completion ignored");
        s.release(28);ValueAnimator.clock.frame(1);s.closed("reverse exits");check(s.playerOverlay.access==0,"access restored");
        s=new PullCheck();s.pair();s.move(33);s.finishAgentPull();s.closed("focus lost");
        SpringMotion.reduced=true;
        s=new PullCheck();s.pair();s.move(70);check(s.safeLayer.y==3 && s.agentPanel.clip.isEmpty(),"reduced preview");
        s.release(70);check(!s.agentPull.isSettling() && s.agentPanel.clip==null && s.agentPanel.visibility==View.VISIBLE,"reduced open");
        s.agentPull.settle(false,0);s.closed("reduced close");
        System.out.println("PASS V152 production dispatch: directional lock, conflicts, release, clip, parallax, IME request, reverse, interruptions and reduced motion");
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
