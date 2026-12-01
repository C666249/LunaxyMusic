"""V105: opt-in latest-follow scroll + rotating dots -> morphing arrow Java contract.

Android SDK is not available in the source-test runner, so the drawable is compiled
and exercised against minimal Android signatures. The gesture-to-follow source
contract protects the previously approved Runtime and player path.
"""
from pathlib import Path
import subprocess, tempfile, hashlib

root = Path(__file__).resolve().parents[1]
uipath = root/'app/src/main/java/com/xingyu/music/ui'
ui = (uipath/'AgentPanel.java').read_text(encoding='utf-8')
icon = (uipath/'AgentLatestJumpView.java').read_text(encoding='utf-8')
assert (root/'qa/android-project/app/src/main/java/com/xingyu/music/ui/AgentPanel.java').read_text()==ui
assert (root/'qa/android-project/app/src/main/java/com/xingyu/music/ui/AgentLatestJumpView.java').read_text()==icon
checks = [
 ('ScrollView interception', 'onInterceptTouchEvent(MotionEvent event)' in ui),
 ('ScrollView touch capture', 'observeTranscriptGesture(event)' in ui),
 ('user scroll prevents forced following', 'followLatest = false;' in ui and 'distance > touchSlop' in ui),
 ('return to bottom restores following', 'distanceFromLatest() <= Ui.dp(getContext(), 10)' in ui),
 ('content layout observation', 'messages.addOnLayoutChangeListener' in ui),
 ('anchoring while following', 'if (followLatest) scheduleFollowLatest();' in ui),
 ('coalesced frame update', 'scrollFollowScheduled' in ui and 'scroll.postOnAnimation(' in ui),
 ('jump button centered above composer', 'Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM' in ui and 'latestLp.bottomMargin = Ui.dp(context, 144)' in ui),
 ('jump button hidden at bottom', 'latestJump.setVisibility(GONE);' in ui),
 ('explicit jump to newest', 'scroll.smoothScrollTo(0, latestScrollY());' in ui),
 ('running on begin', 'agentRunning = true;' in ui),
 ('finished on assistant and error', ui.count('agentRunning = false;') >= 2),
 ('keyboard alignment', 'latestJump.animate().translationY(targetY)' in ui),
 ('preserved V104 background', 'new AgentFogBackdrop(AppearanceSystem.isLight())' in ui),
 ('preserved V104 tool hooks', 'activeTrace.startToolStep(name, friendly, args)' in ui and 'activeTrace.finishToolStep(name, success, preview)' in ui),
 ('three orbit dots', 'for (int i = 0; i < 3; i++)' in icon and 'setRepeatCount(ValueAnimator.INFINITE)' in icon),
 ('dots converge', 'float gathered = Math.min(1f, morph / .67f)' in icon),
 ('drawn arrow', 'PathMeasure measure' in icon and 'canvas.drawPath(segment, paint)' in icon),
 ('accessibility', 'setContentDescription("跳转到最新消息")' in icon),
]
for label, condition in checks:
 assert condition, label

stubs = {
 'android/content/Context.java': '''package android.content; public class Context{}''',
 'android/animation/ValueAnimator.java': '''package android.animation; public class ValueAnimator{
   public static final int INFINITE = -1; private float value=1f;
   public static ValueAnimator ofFloat(float a,float b){ValueAnimator v=new ValueAnimator();v.value=b;return v;}
   public ValueAnimator setDuration(long d){return this;}public void setRepeatCount(int n){}
   public void setInterpolator(Object o){}public void addUpdateListener(AnimatorUpdateListener l){}
   public void start(){}public void cancel(){}public boolean isRunning(){return false;}
   public Object getAnimatedValue(){return value;} public interface AnimatorUpdateListener {void onAnimationUpdate(ValueAnimator v);}
 }''',
 'android/util/DisplayMetrics.java': '''package android.util; public class DisplayMetrics{public float density=1f;}''',
 'android/content/res/Resources.java': '''package android.content.res; public class Resources{
   public android.util.DisplayMetrics getDisplayMetrics(){return new android.util.DisplayMetrics();}
 }''',
 'android/graphics/Canvas.java': '''package android.graphics;public class Canvas{
   public void drawCircle(float x,float y,float r,Paint p){}public void drawPath(Path s,Paint p){}
 }''',
 'android/graphics/Color.java': '''package android.graphics;public class Color{
   public static int argb(int a,int r,int g,int b){return 1;}
 }''',
 'android/graphics/Paint.java': '''package android.graphics;public class Paint{
   public static final int ANTI_ALIAS_FLAG=1;public enum Style{FILL,STROKE}
   public enum Cap{ROUND}public enum Join{ROUND}
   public Paint(int f){}public void setStyle(Style s){}public void setStrokeWidth(float w){}
   public void setColor(int c){}public void setStrokeCap(Cap c){}public void setStrokeJoin(Join j){}
 }''',
 'android/graphics/Path.java': '''package android.graphics;public class Path{
   public void reset(){}public void moveTo(float a,float b){}public void lineTo(float a,float b){}
 }''',
 'android/graphics/PathMeasure.java': '''package android.graphics;public class PathMeasure{
   public PathMeasure(Path p,boolean c){}public float getLength(){return 10f;}
   public boolean nextContour(){return false;}public void setPath(Path p,boolean c){}
   public boolean getSegment(float a,float b,Path p,boolean m){return true;}
 }''',
 'android/view/View.java': '''package android.view;
   import android.content.Context;import android.content.res.Resources;import android.graphics.Canvas;
   public class View{
     public static final int VISIBLE=0,GONE=8;private int visibility=VISIBLE;
     public View(Context c){}public void setClickable(boolean b){}public void setFocusable(boolean b){}
     public void setContentDescription(CharSequence c){}public int getWidth(){return 45;}
     public int getHeight(){return 45;}public Resources getResources(){return new Resources();}
     public boolean isAttachedToWindow(){return false;}public int getVisibility(){return visibility;}
     public void setVisibility(int v){visibility=v;onVisibilityChanged(this,v);}
     protected void onVisibilityChanged(View v,int state){}protected void onAttachedToWindow(){}protected void onDetachedFromWindow(){}
     protected void onDraw(Canvas c){}public void draw(Canvas c){onDraw(c);}public void invalidate(){}
   }''',
 'android/view/animation/LinearInterpolator.java': '''package android.view.animation; public class LinearInterpolator {}''',
 'android/view/animation/LinearInterpolator.java': '''package android.view.animation; public class LinearInterpolator {}''',
 'android/view/animation/DecelerateInterpolator.java': '''package android.view.animation; public class DecelerateInterpolator {
    public DecelerateInterpolator(float f){}
 }''',
 'com/xingyu/music/ui/SpringMotion.java': '''package com.xingyu.music.ui;public class SpringMotion{
   public static boolean isReducedMotion(){return true;}
 }''',
}
with tempfile.TemporaryDirectory(prefix='lunaxy-v105-') as dirname:
 d = Path(dirname)
 files = []
 for name, text in stubs.items():
  f=d/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text,encoding='utf-8');files.append(str(f))
 args=['javac','-encoding','UTF-8','--release','17','-d',str(d),*files,str(uipath/'AgentLatestJumpView.java')]
 result=subprocess.run(args,text=True,capture_output=True,timeout=30)
 assert result.returncode==0,result.stderr
 check=d/'CheckJump.java'
 check.write_text('''import com.xingyu.music.ui.AgentLatestJumpView;
 import android.content.Context;import android.graphics.Canvas;
 public class CheckJump{
   static void check(boolean yes){if(!yes)throw new AssertionError();}
   public static void main(String[] args)throws Exception{
     AgentLatestJumpView view=new AgentLatestJumpView(new Context());
     java.lang.reflect.Field m=view.getClass().getDeclaredField("morph");m.setAccessible(true);
     java.lang.reflect.Field running=view.getClass().getDeclaredField("running");running.setAccessible(true);
     check(m.getFloat(view)==1f);view.draw(new Canvas());
     view.setRunning(true);check(running.getBoolean(view));check(m.getFloat(view)==0f);
     view.draw(new Canvas());view.setRunning(false);check(!running.getBoolean(view));
     check(m.getFloat(view)==1f);view.draw(new Canvas());
     view.setRunning(false);check(m.getFloat(view)==1f);
     view.setVisibility(8);view.setVisibility(0);
     System.out.println("PASS V105 drawable contract + lifecycle and idempotency");
   }
 }''',encoding='utf-8')
 r=subprocess.run(['javac','-encoding','UTF-8','--release','17','-cp',str(d),'-d',str(d),str(check)],text=True,capture_output=True,timeout=25)
 assert r.returncode==0,r.stderr
 r=subprocess.run(['java','-cp',str(d),'CheckJump'],text=True,capture_output=True,timeout=15)
 assert r.returncode==0,r.stderr
 print(r.stdout.strip())
print(f'PASS V105 contextual follow contract: {len(checks)} assertions')
