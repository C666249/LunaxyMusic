"""Native Android Canvas FMV-STATUS-001 Java compilation + lifecycle contract.
No Android SDK present: fake framework contracts are deliberately tiny.
"""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java/com/xingyu/music/ui'
s= (src/'AgentStatusMorphView.java').read_text()
timeline=(src/'AgentToolTimelineRow.java').read_text()
trace=(src/'AgentTraceCard.java').read_text()
assert 'new AgentStatusMorphView(context)' in timeline
assert 'statusIcon.finish(success)' in timeline
assert 'statusIcon.setText(' not in timeline and 'TodoDisclosureChevronView' not in timeline
assert 'chevron = new TodoDisclosureChevronView' not in trace
assert 'head.setOnClickListener(v -> toggle())' in trace
assert 'head.setOnClickListener(v -> setExpanded(!expanded))' in timeline
assert 'heightAnimation = ValueAnimator.ofInt(from, to)' in timeline
assert 'animateRows(open)' in trace
assert 'length.getSegment(0f, total * reveal' in s
assert 'motion.setDuration(510L)' in s and 'isAttachedToWindow()' in s
stubs={
'android/content/Context.java': 'package android.content; public class Context {}',
'android/animation/ValueAnimator.java':'''package android.animation;
public class ValueAnimator {
 public static final int INFINITE=-1,RESTART=1; private float value;
 public static ValueAnimator ofFloat(float from,float to){ValueAnimator a=new ValueAnimator();a.value=to;return a;}
 public ValueAnimator setDuration(long n){return this;} public void setRepeatCount(int n){} public void setRepeatMode(int n){} public void setInterpolator(Object i){}
 public void addUpdateListener(AnimatorUpdateListener a){} public Object getAnimatedValue(){return value;}
 public void start(){} public void cancel(){} public interface AnimatorUpdateListener{void onAnimationUpdate(ValueAnimator a);}
}''',
'android/graphics/Canvas.java':'''package android.graphics;public class Canvas { public void save(){} public void restore(){}public void translate(float a,float b){}public void scale(float a,float b){}public void drawArc(RectF r,float start,float sweep,boolean center,Paint p){} public void drawPath(Path path,Paint p){} }''',
'android/graphics/Color.java': 'package android.graphics;public class Color {public static int rgb(int a,int b,int c){return 1;}}',
'android/graphics/Paint.java':'''package android.graphics;public class Paint {public static final int ANTI_ALIAS_FLAG=1;public enum Style{STROKE}public enum Cap{ROUND}public enum Join{ROUND}
public Paint(int f){} public void setStyle(Style s){}public void setStrokeCap(Cap c){}public void setStrokeJoin(Join j){}public void setStrokeWidth(float w){}public void setColor(int v){}public void setAlpha(int a){} }''',
'android/graphics/Path.java': 'package android.graphics;public class Path {public void reset(){} public void moveTo(float a,float b){}public void lineTo(float a,float b){} }',
'android/graphics/PathMeasure.java': 'package android.graphics;public class PathMeasure {public void setPath(Path p,boolean closed){}public float getLength(){return 14;}public boolean getSegment(float a,float b,Path p,boolean move){return true;}public boolean nextContour(){return true;}}',
'android/graphics/RectF.java': 'package android.graphics;public class RectF {public void set(float a,float b,float c,float d){} }',
'android/view/View.java':'''package android.view;import android.content.Context;import android.graphics.Canvas;
public class View {public View(Context c){} public void setContentDescription(CharSequence s){} public int getWidth(){return 22;}public int getHeight(){return 22;}public boolean isAttachedToWindow(){return false;}
public void invalidate(){} protected void onAttachedToWindow(){}protected void onDetachedFromWindow(){}protected void onDraw(Canvas c){}public void draw(Canvas c){onDraw(c);}}''',
'android/view/animation/LinearInterpolator.java': 'package android.view.animation;public class LinearInterpolator {}',
'com/xingyu/music/ui/Ui.java':'package com.xingyu.music.ui;import android.content.Context;public class Ui{public static int dp(Context c,float x){return Math.round(x);}}',
'com/xingyu/music/ui/SpringMotion.java':'package com.xingyu.music.ui;public class SpringMotion{public static boolean isReducedMotion(){return false;}}',
}
with tempfile.TemporaryDirectory(prefix='v104-fmv-contract-') as directory:
 d=Path(directory); files=[]
 for rel,code in stubs.items():
  path=d/rel;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(code);files.append(str(path))
 command=['javac','-encoding','UTF-8','--release','17','-d',str(d),*files,str(src/'AgentStatusMorphView.java')]
 a=subprocess.run(command,text=True,capture_output=True,timeout=30)
 assert a.returncode==0,a.stderr
 check=d/'CheckMorph.java'
 check.write_text('''import com.xingyu.music.ui.AgentStatusMorphView;import android.content.Context;import android.graphics.Canvas;
public class CheckMorph {
 public static void main(String[] args)throws Exception {
  AgentStatusMorphView yes=new AgentStatusMorphView(new Context());yes.draw(new Canvas());yes.finish(true);yes.draw(new Canvas());
  java.lang.reflect.Field field=AgentStatusMorphView.class.getDeclaredField("state");field.setAccessible(true);
  if (!field.get(yes).toString().equals("SUCCESS"))throw new AssertionError("success failed");
  yes.finish(false);if (!field.get(yes).toString().equals("SUCCESS"))throw new AssertionError("duplicate mutated terminal state");
  AgentStatusMorphView no=new AgentStatusMorphView(new Context());no.finish(false);no.draw(new Canvas());
  if (!field.get(no).toString().equals("FAILURE"))throw new AssertionError("failure state");
  System.out.println("PASS native FMV-STATUS-001 javac, draw, success/failure, idempotency");
 }}''')
 a=subprocess.run(['javac','-encoding','UTF-8','--release','17','-cp',str(d),'-d',str(d),str(check)],text=True,capture_output=True,timeout=25)
 assert a.returncode==0,a.stderr
 a=subprocess.run(['java','-cp',str(d),'CheckMorph'],text=True,capture_output=True,timeout=12)
 assert a.returncode==0,a.stderr
 print(a.stdout.strip())
 print('PASS no chevron in time summary or tool rows; cascade disclosure retained')
