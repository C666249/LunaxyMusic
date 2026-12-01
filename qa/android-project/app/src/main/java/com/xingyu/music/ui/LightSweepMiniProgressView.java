package com.xingyu.music.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;

/**
 * V131 mini progress: exact V129 2dp view, original variable-width filled strip
 * and baseline position. Only its pixel colors move with the B Light Sweep.
 * No system SeekBar, no thumb, no background track, no change to layout geometry.
 */
public final class LightSweepMiniProgressView extends View {
    private final LightSweepPainter painter;
    private final float thickness;
    private PlaybackHighlightState highlight;
    private boolean rendering;

    public LightSweepMiniProgressView(Context context) {
        super(context);
        float density=getResources().getDisplayMetrics().density;
        painter=new LightSweepPainter(density);
        thickness=2f*density;
        setWillNotDraw(false);
    }

    public void bindState(PlaybackHighlightState next) {
        if (highlight != next) highlight=next;
        invalidate(); // palette may transition during the next 620ms
    }

    public void setRendering(boolean enabled) {
        if(rendering==enabled) return;
        rendering=enabled;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if(getWidth()<=0 || getHeight()<=0) return;
        final long now=SystemClock.uptimeMillis();
        painter.draw(canvas,0f,getHeight()*.5f,getWidth(),
                Math.min(thickness,getHeight()),highlight,now,255,false);
        if(rendering && highlight!=null && isShown() && isAttachedToWindow() &&
                (!SpringMotion.isReducedMotion() || highlight.isTransitioning(now))) {
            postInvalidateDelayed(SpringMotion.isReducedMotion()?80L:32L);
        }
    }
}
