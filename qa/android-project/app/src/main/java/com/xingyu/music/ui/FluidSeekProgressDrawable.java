package com.xingyu.music.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/**
 * V131: V129 native SeekBar, V129 round thumb + V129 hairline unplayed track.
 * Only the progress fill is upgraded to B Light Sweep at the chosen 0.7x speed.
 */
public final class FluidSeekProgressDrawable extends Drawable implements Runnable {
    private final float density;
    private final LightSweepPainter sweep;
    private PlaybackHighlightState state;
    private boolean rendering;
    private int externalAlpha=255;

    public FluidSeekProgressDrawable(float density) {
        this.density=Math.max(.75f,density);
        sweep=new LightSweepPainter(density);
    }
    public void bindState(PlaybackHighlightState next) {
        state=next;
        invalidateSelf();
        scheduleIfNeeded();
    }
    public void refreshState() { invalidateSelf(); scheduleIfNeeded(); }
    public void setRendering(boolean enabled) {
        if(rendering==enabled)return;
        rendering=enabled;
        if(!enabled)unscheduleSelf(this);
        else { invalidateSelf(); scheduleIfNeeded(); }
    }
    @Override public int getIntrinsicHeight() { return Math.round(4f*density); }
    @Override protected boolean onLevelChange(int level) { invalidateSelf(); return true; }
    @Override public void draw(Canvas canvas) {
        Rect b=getBounds();
        if(b.isEmpty() || getLevel()<=0 || externalAlpha==0)return;
        float width=b.width()*Math.min(1f,Math.max(0f,getLevel()/10000f));
        // Exact V129 play-area geometry; preserve the built-in native thumb.
        float half=Math.min(b.height()*.5f,1.8f*density);
        sweep.draw(canvas,b.left,b.exactCenterY(),width,half*2f,
                state,SystemClock.uptimeMillis(),externalAlpha,true);
    }
    @Override public void run() {
        if(!rendering || !isVisible())return;
        invalidateSelf();scheduleIfNeeded();
    }
    private void scheduleIfNeeded() {
        unscheduleSelf(this);
        if(!rendering || !isVisible() || state==null)return;
        long now=SystemClock.uptimeMillis();
        if(!SpringMotion.isReducedMotion() || state.isTransitioning(now))
            scheduleSelf(this,now+(SpringMotion.isReducedMotion()?80L:32L));
    }
    @Override public boolean setVisible(boolean visible,boolean restart) {
        boolean changed=super.setVisible(visible,restart);
        if(!visible)unscheduleSelf(this);else scheduleIfNeeded();
        return changed;
    }
    @Override public void setAlpha(int value) {
        externalAlpha=Math.max(0,Math.min(255,value));invalidateSelf();
    }
    @Override public void setColorFilter(ColorFilter filter) {invalidateSelf();}
    @Override public int getOpacity() {return PixelFormat.TRANSLUCENT;}
}
