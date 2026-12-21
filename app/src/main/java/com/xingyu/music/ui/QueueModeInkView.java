package com.xingyu.music.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.xingyu.music.playback.PlaybackService;

/** Icon-only queue control. Its drawn ink changes independently of the playback mode write. */
public final class QueueModeInkView extends View {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path partial = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final Path[][] glyphs = {sequence(),repeat(),shuffle()};
    private int visibleGlyph = 0, desiredGlyph = 0, color;
    private float visibleInk = 1f;
    private ValueAnimator stroke;

    public QueueModeInkView(Context ctx) {
        super(ctx);
        setFocusable(true);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
    }

    public void showMode(int mode, int inkColor, boolean animate) {
        color = inkColor;
        int next = mode == PlaybackService.MODE_REPEAT_ONE ? 1 : mode == PlaybackService.MODE_SHUFFLE ? 2 : 0;
        if (stroke != null) { stroke.cancel(); stroke = null; }
        desiredGlyph=next;
        if (!animate || SpringMotion.isReducedMotion() || !ValueAnimator.areAnimatorsEnabled()) {
            visibleGlyph=next; visibleInk=1f; invalidate(); return;
        }
        int oldGlyph=visibleGlyph;
        float from=visibleInk;
        float collapse=oldGlyph==next?0f:Math.max(.08f, .39f*from);
        stroke=ValueAnimator.ofFloat(0f,1f);
        stroke.setDuration(325L);
        stroke.setInterpolator(new android.view.animation.LinearInterpolator());
        stroke.addUpdateListener(a -> {
            float t=(Float)a.getAnimatedValue();
            if (collapse>0f && t<collapse) {
                float progress=t/collapse;
                visibleGlyph=oldGlyph;
                visibleInk=from*(1f-progress*progress);
            } else {
                float progress=(t-collapse)/(1f-collapse);
                float base=collapse>0f?0f:from;
                visibleGlyph=next;
                visibleInk=base+(1f-base)*(1f-(1f-progress)*(1f-progress));
            }
            invalidate();
        });
        stroke.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (visibleInk<=.002f) return;
        float size=Math.min(Math.min(getWidth(),getHeight()), Ui.dp(getContext(),26));
        canvas.save();
        canvas.translate((getWidth()-size)*.5f,(getHeight()-size)*.5f);
        canvas.scale(size/24f,size/24f);
        ink.setColor(color);
        ink.setAlpha(Math.round(255f*Math.min(1f,visibleInk*1.9f)));
        ink.setStrokeWidth(1.15f+.63f*visibleInk);
        Path[] parts=glyphs[visibleGlyph];
        for(int i=0;i<parts.length;i++){
            float local=Math.max(0f,Math.min(1f,visibleInk*(1f+(parts.length-1)*.11f)-i*.11f));
            if(local==0f)continue;
            if(local>=1f){canvas.drawPath(parts[i],ink);continue;}
            measure.setPath(parts[i],false);partial.rewind();
            if (measure.getSegment(0,measure.getLength()*local,partial,true)) canvas.drawPath(partial,ink);
        }
        canvas.restore();
    }

    @Override protected void onDetachedFromWindow() {
        if(stroke!=null){stroke.cancel();stroke=null;}
        visibleGlyph=desiredGlyph;visibleInk=1f;
        super.onDetachedFromWindow();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Button");
    }

    // Native vector strokes (24 by 24), never a raster asset or character glyph.
    private static Path line(float... xy) {
        Path p=new Path();p.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2)p.lineTo(xy[i],xy[i+1]);
        return p;
    }
    private static Path[] sequence() {
        Path flow=new Path(); flow.moveTo(4,17);flow.lineTo(15.5f,17);flow.cubicTo(18,17,19.5f,15,19.5f,12.5f);flow.lineTo(19.5f,6.7f);
        return new Path[]{line(4,7,13,7),line(4,12,10.5f,12),flow,line(16.6f,9.7f,19.5f,6.7f,22,9.7f)};
    }
    private static Path[] repeat() {
        Path top=new Path();top.moveTo(4,11);top.lineTo(4,9);top.quadTo(4,6,8,6);top.lineTo(19.5f,6);
        Path bottom=new Path();bottom.moveTo(20,13);bottom.lineTo(20,15);bottom.quadTo(20,18,16,18);bottom.lineTo(4.5f,18);
        return new Path[]{top,line(17,3.5f,19.5f,6,17,8.5f),bottom,line(7,20.5f,4.5f,18,7,15.5f),line(10.7f,11.3f,12.2f,10,12.2f,14)};
    }
    private static Path[] shuffle() {
        Path up=new Path();up.moveTo(3.5f,17.5f);up.cubicTo(10,17.5f,12.8f,6.5f,18.6f,6.5f);up.lineTo(20.8f,6.5f);
        Path down=new Path();down.moveTo(3.5f,6.5f);down.cubicTo(6.8f,6.5f,8.2f,8.4f,10,10.6f);
        Path tip=new Path();tip.moveTo(13.3f,14.7f);tip.quadTo(15.5f,17.5f,18.6f,17.5f);tip.lineTo(20.8f,17.5f);
        return new Path[]{up,line(18,3.8f,20.8f,6.5f,18,9.2f),down,tip,line(18,14.8f,20.8f,17.5f,18,20.2f)};
    }
}
