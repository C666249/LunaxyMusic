package com.xingyu.music.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RenderNode;
import android.os.Build;
import android.widget.FrameLayout;

/** Records the existing page display list once, then reuses it in both the page and lens.
 * Never draws a glass surface into its own backdrop. */
public final class LabBackdropFrame extends FrameLayout {
    private RenderNode captured;
    private boolean recordingEnabled=true;
    public LabBackdropFrame(Context context) { super(context); }
    public void setRecordingEnabled(boolean enabled) {
        if(recordingEnabled==enabled)return;
        recordingEnabled=enabled;
        if(!enabled && captured!=null){captured.discardDisplayList();captured=null;}
        invalidate();
    }
    @Override protected void dispatchDraw(Canvas canvas) {
        if (!recordingEnabled || Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated()
                || getWidth() <= 0 || getHeight() <= 0) {
            super.dispatchDraw(canvas);
            return;
        }
        if (captured == null) captured = new RenderNode("Lab page backdrop");
        captured.setPosition(0, 0, getWidth(), getHeight());
        Canvas recording = captured.beginRecording(getWidth(), getHeight());
        try { super.dispatchDraw(recording); }
        finally { captured.endRecording(); }
        canvas.drawRenderNode(captured);
    }
    public boolean drawCaptured(Canvas canvas) {
        if (Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated()
                || captured == null || !captured.hasDisplayList()) return false;
        canvas.drawRenderNode(captured);
        return true;
    }
}
