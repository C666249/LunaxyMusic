from pathlib import Path
import subprocess,tempfile,sys
root=Path(__file__).resolve().parents[1]
source=root/'app/src/main/java/com/xingyu/music/ui/AgentToolTimelineRow.java'
stubs={
'android/content/Context.java':'package android.content; public class Context{}',
'android/graphics/Color.java':'package android.graphics; public class Color{public static int rgb(int r,int g,int b){return 0;}}',
'android/graphics/Typeface.java':'package android.graphics; public class Typeface{public static final int NORMAL=0;public static Typeface create(String s,int i){return new Typeface();}}',
'android/os/SystemClock.java':'package android.os; public class SystemClock{public static long elapsedRealtime(){return 1000L;}}',
'android/animation/Animator.java':'package android.animation; public class Animator{}',
'android/animation/AnimatorListenerAdapter.java':'package android.animation;public class AnimatorListenerAdapter{public void onAnimationCancel(Animator a){}public void onAnimationEnd(Animator a){}}',
'android/animation/ValueAnimator.java':'package android.animation;public class ValueAnimator extends Animator{int val=0;public static ValueAnimator ofInt(int a,int b){ValueAnimator t=new ValueAnimator();t.val=b;return t;}public void cancel(){}public void setDuration(long a){}public void setInterpolator(Object a){}public void addUpdateListener(AnimatorUpdateListener a){}public void addListener(AnimatorListenerAdapter a){}public Object getAnimatedValue(){return val;}public void start(){}public interface AnimatorUpdateListener{void onAnimationUpdate(ValueAnimator a);}}',
'android/view/animation/Interpolator.java':'package android.view.animation; public interface Interpolator{}',
'android/view/animation/PathInterpolator.java':'package android.view.animation; public class PathInterpolator implements Interpolator{public PathInterpolator(float a,float b,float c,float d){}}',
'android/view/Gravity.java':'package android.view;public class Gravity{public static final int CENTER=1,CENTER_VERTICAL=2;}',
'android/view/View.java':'''package android.view;import android.content.Context;import android.graphics.drawable.Drawable;public class View{public static final int VISIBLE=0,GONE=8;Context c;public View(Context c){this.c=c;}public Context getContext(){return c;}public void setPadding(int a,int b,int c,int d){}public void setBackground(Drawable a){}public void setBackgroundColor(int c){}public void setVisibility(int a){}public int getVisibility(){return VISIBLE;}public void setAlpha(float a){}public void setTranslationY(float a){}public ViewPropertyAnimator animate(){return new ViewPropertyAnimator();}public void setOnClickListener(OnClickListener a){}public void setClickable(boolean a){}public void setContentDescription(CharSequence c){}public ViewGroup.LayoutParams getLayoutParams(){return new ViewGroup.LayoutParams(-1,-2);}public void setLayoutParams(ViewGroup.LayoutParams p){}public int getHeight(){return 0;}public int getWidth(){return 320;}public void requestLayout(){}public void measure(int x,int y){}public int getMeasuredHeight(){return 56;}public interface OnClickListener{void onClick(View v);}public static class MeasureSpec{public static final int EXACTLY=1, UNSPECIFIED=2;public static int makeMeasureSpec(int a,int b){return a;}}}''',
'android/view/ViewPropertyAnimator.java':'package android.view; public class ViewPropertyAnimator {public ViewPropertyAnimator cancel(){return this;}public ViewPropertyAnimator alpha(float v){return this;}public ViewPropertyAnimator translationY(float v){return this;}public ViewPropertyAnimator rotation(float v){return this;}public ViewPropertyAnimator setStartDelay(long a){return this;}public ViewPropertyAnimator setDuration(long a){return this;}public ViewPropertyAnimator setInterpolator(Object a){return this;}public void start(){}}',
'android/view/ViewGroup.java':'package android.view;import android.content.Context;public class ViewGroup extends View{public ViewGroup(Context c){super(c);}public void addView(View c,LayoutParams p){}public static class LayoutParams{public static final int WRAP_CONTENT=-2;public int width,height;public LayoutParams(int w,int h){width=w;height=h;}}}',
'android/graphics/drawable/Drawable.java':'package android.graphics.drawable;public class Drawable{}',
'android/widget/LinearLayout.java':'package android.widget;import android.content.Context;import android.view.ViewGroup;public class LinearLayout extends ViewGroup{public static final int VERTICAL=1;public LinearLayout(Context c){super(c);}public void setOrientation(int o){}public void setGravity(int g){}public static class LayoutParams extends ViewGroup.LayoutParams{public int leftMargin,topMargin,bottomMargin,rightMargin;public LayoutParams(int a,int b){super(a,b);}public LayoutParams(int a,int b,float c){super(a,b);}}}',
'android/widget/TextView.java':'package android.widget;import android.content.Context;public class TextView extends android.view.View{CharSequence value="";public TextView(Context c){super(c);}public void setText(CharSequence a){value=a;}public CharSequence getText(){return value;}public void setTextColor(int a){}public void setSingleLine(boolean a){}public void setEllipsize(android.text.TextUtils.TruncateAt a){}public void setGravity(int a){}public void setTypeface(android.graphics.Typeface t){}public void setTextIsSelectable(boolean a){}public void setLineSpacing(float a,float b){}}',
'android/text/TextUtils.java':'package android.text; public class TextUtils{public enum TruncateAt{END}}',
'com/xingyu/music/ui/Ui.java':'package com.xingyu.music.ui;import android.content.Context;import android.widget.TextView;import android.widget.LinearLayout;public class Ui{public static final int CYAN=1,TEXT=2,TEXT_2=3;public static int dp(Context c,float v){return (int)v;}public static TextView text(Context c,String s,float size,int col,boolean bold){TextView t=new TextView(c);t.setText(s);return t;}public static LinearLayout row(Context c){return new LinearLayout(c);}public static LinearLayout column(Context c){return new LinearLayout(c);}public static LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w,h);}public static android.graphics.drawable.Drawable contentSurface(float r,Context c){return new android.graphics.drawable.Drawable();}}',
'com/xingyu/music/ui/AgentStatusMorphView.java':'package com.xingyu.music.ui;import android.content.Context;public class AgentStatusMorphView extends android.view.View{public AgentStatusMorphView(Context c){super(c);}public void finish(boolean success){} }',
'com/xingyu/music/ui/SpringMotion.java':'package com.xingyu.music.ui;public class SpringMotion{public static boolean isReducedMotion(){return false;}}',
}
with tempfile.TemporaryDirectory(prefix='v103-tool-ui-') as d:
    paths=[]
    for rel,content in stubs.items():
        p=Path(d)/rel;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content);paths.append(str(p))
    r=subprocess.run(['javac','-encoding','UTF-8','--release','17','-d',d,*paths,str(source)],capture_output=True,text=True,timeout=45)
    if r.returncode: raise AssertionError(r.stderr)
    check=Path(d)/'CheckTimeline.java'
    check.write_text(r'''import android.content.Context; import com.xingyu.music.ui.AgentToolTimelineRow;
    public class CheckTimeline { public static void main(String[] args) throws Exception {
      AgentToolTimelineRow row=new AgentToolTimelineRow(new Context(),"search_music_catalog","搜索音乐","{\"api_key\":\"topsecret\",\"query\":\"冻结\"}");
      java.lang.reflect.Field field=AgentToolTimelineRow.class.getDeclaredField("args");field.setAccessible(true);
      if (((String)field.get(row)).contains("topsecret")) throw new AssertionError("secret leaked");
      row.finish(true,"{\"access_token\":\"hidden123\",\"success\":true}");
      row.setExpanded(true); row.setExpanded(false);
      if(!row.isFinished())throw new AssertionError("not finished");
      System.out.println("PASS V103 timeline runtime: credential redaction, finish, nested toggle");
    }}''',encoding='utf-8')
    compile_test=subprocess.run(['javac','-encoding','UTF-8','--release','17','-cp',d,'-d',d,str(check)],capture_output=True,text=True,timeout=30)
    if compile_test.returncode: raise AssertionError(compile_test.stderr)
    output=subprocess.run(['java','-cp',d,'CheckTimeline'],capture_output=True,text=True,timeout=12)
    if output.returncode: raise AssertionError(output.stderr)
    print('PASS actual AgentToolTimelineRow javac contract checks (Android stand-ins)')
    print(output.stdout.strip())
