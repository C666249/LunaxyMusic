package com.xingyu.music.ambient;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Three soft, continuously drifting cover-colour fields. No particle layer, bitmap blur or network. */
public final class AmbientBackdrop extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix=new Matrix();
    private final RadialGradient[] blobs=new RadialGradient[3];
    private int[] current=new int[]{0xff355f58,0xff353256,0xff2b4c63}, start=current.clone(), target=current.clone();
    private long changed=0, phaseOrigin=SystemClock.uptimeMillis();
    private float strength=.26f;
    private boolean active, reduced;
    public AmbientBackdrop(Context context){super(context);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);setClickable(false);}
    public void setActive(boolean active){this.active=active;reduced=!ValueAnimator.areAnimatorsEnabled();invalidate();}
    public void setStrength(float value){strength=.26f+.74f*Math.max(0,Math.min(1,value));invalidate();}
    public void setPalette(AmbientPalette palette){syncColors(SystemClock.uptimeMillis());start=current.clone();target=palette.colors.clone();changed=SystemClock.uptimeMillis();invalidate();}
    private void syncColors(long now){
        float t=reduced?1:Math.min(1,(now-changed)/950f);t=t*t*(3-2*t);
        for(int i=0;i<3;i++){int c=AmbientPalette.mix(start[i],target[i],t);if(blobs[i]==null||current[i]!=c){
            current[i]=c;int center=(c&0xffffff)|0xe6000000,edge=c&0xffffff;
            blobs[i]=new RadialGradient(0,0,1,new int[]{center,(c&0xffffff)|0x78000000,edge},new float[]{0,.48f,1},Shader.TileMode.CLAMP);
        }}
    }
    @Override protected void onDraw(Canvas canvas){
        long now=SystemClock.uptimeMillis();syncColors(now);
        float w=getWidth(),h=getHeight();if(w==0||h==0)return;
        canvas.drawColor(AmbientPalette.mix(0xff101111,current[0],strength*.22f));
        float t=reduced?0:(now-phaseOrigin)/1000f;
        for(int i=0;i<3;i++){
            float x=(float)(w*(.5+.34*Math.sin(t*(.16+i*.031)+i*2.2)));
            float y=(float)(h*(.24+.42*Math.cos(t*(.12+i*.023)+i*2.6)));
            float r=Math.max(w,h)*(.60f+i*.12f);
            matrix.reset();matrix.setScale(r,r*.78f);matrix.postTranslate(x,y);
            blobs[i].setLocalMatrix(matrix);p.setShader(blobs[i]);p.setAlpha(Math.round(255*strength));canvas.drawRect(0,0,w,h,p);
        }
        p.setShader(null);p.setAlpha(255);
        p.setShader(new LinearGradient(0,0,0,h,new int[]{0x1c000000,0x09000000,0x7e000000},new float[]{0,.38f,1},Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,w,h,p);p.setShader(null);
        if(active&&!reduced&&isShown())postInvalidateDelayed(33);
    }
}
