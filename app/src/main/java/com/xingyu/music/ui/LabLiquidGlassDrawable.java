package com.xingyu.music.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.Log;
import android.view.View;

/**
 * Android-native optical experiment. Same-frame star/page display lists -> padded cropped
 * GPU layer -> AGSL refraction -> normal Android children. The PC shader's rounded SDF,
 * channel-separated samples, and Lume's Snell-style edge profile are adapted to pixel space.
 * This is not a direct WebGL renderer port. No screen readback, bitmap polling, or recursive capture.
 */
public final class LabLiquidGlassDrawable extends Drawable {
    public static final String[] KEYS = {"thickness","index","travel","dispersion","highlight","tint","rimWidth","fresnel","angle","opposite","hue","saturation","softness","darkEdge","glint","frostRadius"};
    public static final String[] LABELS = {"玻璃厚度","折射率","折射距离","RGB 色散","高光强度","染色浓度","白边宽度","菲涅尔反射","光照角度","对侧高光","玻璃色相","染色饱和度","微柔化","暗边强度","细边反光","背景雾化 / 清晰度"};
    public static final float[] DEFAULT = {20f,1.40f,28f,7f,.32f,.08f,2.4f,.065f,237f,.55f,225f,.24f,.18f,.30f,.17f,0f};
    public static final float[] MIN = {3f,1.0f,0f,0f,0f,0f,.3f,0f,0f,0f,0f,0f,0f,0f,0f,0f};
    public static final float[] MAX = {30f,2.2f,45f,10f,.9f,.7f,12f,.35f,360f,1f,360f,1f,1f,.85f,.7f,24f};
    public static final String[] UNIT = {" dp",""," dp","","",""," dp","","°","","°","","","",""," dp"};
    // Keep Lab2's optical defaults, but start Lab3 with a distinctly thinner highlight.
    private static final String PREFS = "lab_glass_optics_v3";
    public enum Surface {
        NAVIGATION(""), MINI_PLAYER("mini."), RECOMMENDATIONS("recommendations.");

        private final String prefix;
        Surface(String prefix) { this.prefix = prefix; }
    }

    public static void initializeSurfaces(Context context) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.contains("separate_surfaces")) return;
        android.content.SharedPreferences.Editor edit = prefs.edit();
        for (Surface surface : Surface.values()) {
            for (int i = 0; i < KEYS.length; i++) {
                String key = surface.prefix + KEYS[i];
                if (!prefs.contains(key)) edit.putFloat(key, prefs.getFloat(KEYS[i], DEFAULT[i]));
            }
        }
        edit.putBoolean("separate_surfaces", true).apply();
    }

    public static float option(Context c, int i) {
        return option(c, Surface.NAVIGATION, i);
    }
    public static float option(Context c, Surface surface, int i) {
        float v=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getFloat(surface.prefix + KEYS[i],DEFAULT[i]);
        return Math.max(MIN[i],Math.min(MAX[i],v));
    }
    public static void setOption(Context c,int i,float v) {
        setOption(c, Surface.NAVIGATION, i, v);
    }
    public static void setOption(Context c, Surface surface, int i, float v) {
        c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit()
            .putFloat(surface.prefix + KEYS[i],Math.max(MIN[i],Math.min(MAX[i],v))).apply();
    }
    public static void reset(Context c) { c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().clear().apply(); }

    public static final String[] PRESET_NAMES={"清透液态","经典厚边","轻雾玻璃","磨砂晶体","雾面亚克力","烟晶玻璃","冰蓝晶体","夜窗玻璃"};
    public static final String[] PRESET_NOTES={"现有清透折射，薄高光","Lab 2 风格，较宽光边","轻微柔化背景文字","中度雾化，保留光学边缘","强雾化与更高染色","深色染色，低反光","冷蓝色调与晶体光边","背景轻雾，细亮上沿，保留场景的冷暖"};
    // These are parameter presets of the same renderer, not independent material engines.
    public static void applyPreset(Context c,int preset) {
        applyPreset(c, Surface.NAVIGATION, preset);
    }
    public static void applyPreset(Context c,Surface surface,int preset) {
        float[] v=presetValues(preset);
        android.content.SharedPreferences.Editor e=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit();
        for(int i=0;i<KEYS.length;i++)e.putFloat(surface.prefix + KEYS[i],v[i]);
        e.apply();
    }
    public static float[] presetValues(int preset) {
        float[] v=DEFAULT.clone();
        switch(preset) {
            case 1:v[4]=.52f;v[6]=12f;v[7]=.14f;v[14]=.24f;break;
            case 2:v[15]=5f;v[5]=.12f;break;
            case 3:v[15]=12f;v[5]=.19f;v[3]=3f;v[4]=.28f;break;
            case 4:v[15]=22f;v[5]=.48f;v[3]=1.5f;v[4]=.16f;v[6]=1.8f;v[7]=.035f;break;
            case 5:v[15]=4f;v[5]=.37f;v[11]=.08f;v[4]=.20f;v[7]=.04f;break;
            case 6:v[15]=3f;v[10]=202f;v[11]=.68f;v[5]=.24f;v[4]=.42f;v[6]=3.2f;break;
            case 7:
                // Night Window: transmit the scene's own warm/cool hues; not a blue surface fill.
                v[0]=13f;v[1]=1.36f;v[2]=8f;v[3]=1.5f;
                v[4]=.29f;v[5]=.065f;v[6]=1.15f;v[7]=.029f;
                v[8]=270f;v[9]=.19f;v[10]=211f;v[11]=.10f;
                v[12]=.22f;v[13]=.28f;v[14]=.18f;v[15]=7f;
                break;
        }
        return v;
    }

    /** The fixed light-mist panel material shared with Check for Updates. */
    public static Drawable lightMistPanel(View owner, StarfieldView stars, View radioWall,
                                          LabBackdropFrame page, LabBackdropFrame player, View dim) {
        if (Build.VERSION.SDK_INT < 33)
            return Ui.transientGlass(24f, owner.getContext());
        if (Ui.isReducedTransparency())
            return Ui.functionalGlass(24f, owner.getContext());
        return new LabLiquidGlassDrawable(owner, 24f, stars, radioWall, page, player, dim, presetValues(2));
    }

    /** Clear, neutral optical material for compact playback-mode feedback. */
    public static Drawable clearModeToast(View owner, StarfieldView stars, View radioWall,
                                          LabBackdropFrame page, LabBackdropFrame player) {
        if (Build.VERSION.SDK_INT < 33 || Ui.isReducedTransparency())
            return Ui.functionalGlass(18f, owner.getContext());
        float[] clear = presetValues(0);
        clear[0] = 10f; // compact 48dp capsule: thin optical rim and modest displacement
        clear[2] = 8f;
        clear[3] = 1f;
        clear[5] = .04f;
        clear[11] = 0f;
        return new LabLiquidGlassDrawable(owner, 18f, stars, radioWall, page, player, null, clear);
    }

    // Pixel coordinates in a padded local render node. The straight sides have nonzero
    // normals too, unlike the unmodified PC shader; stars refract along the entire rim.
    private static final String AGSL = """
        uniform shader backdrop;
        uniform float2 size;
        uniform float padding;
        uniform float radius;
        uniform float thickness;
        uniform float ior;
        uniform float travel;
        uniform float dispersion;
        uniform float highlight;
        uniform float tint;
        uniform float density;
        uniform float lightMode;
        uniform float rimWidth;
        uniform float fresnelPower;
        uniform float angle;
        uniform float opposite;
        uniform float3 dyeColor;
        uniform float softness;
        uniform float darkEdge;
        uniform float glintPower;

        float sdf(float2 p) {
            float2 q=abs(p)-(size*.5-radius);
            return length(max(q,float2(0.0)))+min(max(q.x,q.y),0.0)-radius;
        }
        float2 normalAt(float2 p) {
            float2 q=abs(p)-(size*.5-radius);
            float2 outer=max(q,float2(0.0));
            float len=length(outer);
            if(len>0.001) return sign(p)*outer/len;
            if(q.x>q.y) return float2(p.x>=0.0?1.0:-1.0,0.0);
            return float2(0.0,p.y>=0.0?1.0:-1.0);
        }
        half4 main(float2 xy) {
            float2 local=xy-float2(padding);
            float2 p=local-size*.5;
            float dist=sdf(p);
            float mask=1.0-smoothstep(-.7,.7,dist);
            if(mask<=0.0) return half4(0.0);
            float inside=max(-dist,0.0);
            float2 n=normalAt(p);
            float t=clamp(1.0-inside/max(thickness,1.0),0.0,1.0);
            // Lume's curved-edge incidence and refraction law; clamp near grazing angle.
            float ti=asin(min(.985,t*t));
            float tt=asin(clamp(sin(ti)/max(ior,1.0),0.0,.985));
            float edge=min(1.8,max(0.0,tan(ti-tt)));
            float2 bend=-n*edge*travel;
            float fringe=.02*dispersion;
            float2 l=xy+bend;
            float3 scene=float3(backdrop.eval(l).rgb);
            scene.r=float(backdrop.eval(xy+bend*(1.0+fringe)).r);
            scene.b=float(backdrop.eval(xy+bend*(1.0-fringe)).b);
            // Small optical softening only, preserving clear stars in the center.
            float3 soft=float3(backdrop.eval(l+float2(.65*density,0.0)).rgb
                +backdrop.eval(l-float2(.65*density,0.0)).rgb)*.5;
            scene=mix(scene,soft,softness);
            scene=mix(scene,dyeColor,tint);
            // Optics thickness controls refraction only. White rim width is independent.
            float rim=1.0-smoothstep(0.0,max(.5,rimWidth),inside);
            float directional=dot(n,float2(cos(angle),sin(angle)));
            float glare=pow(max(0.0,directional),1.7)+opposite*pow(max(0.0,-directional),3.0);
            float fresnel=pow(rim,3.5)*fresnelPower;
            float broad=pow(rim,1.6)*highlight*glare;
            float glint=(1.0-smoothstep(.15*density,.65*density,inside))*glintPower*glare;
            float shade=(1.0-smoothstep(.4*density,2.5*density,inside))*darkEdge*max(0.0,-directional);
            scene*=1.0-shade;
            float3 reflected=mix(float3(.94,.97,1.0),float3(.72,.77,.86),lightMode*.5);
            scene=mix(scene,reflected,clamp(broad+fresnel+glint,0.0,.87));
            return half4(half3(clamp(scene,0.0,1.0)*mask),half(mask));
        }
        """;

    private final View owner;
    private final StarfieldView stars;
    private final View radioWall;
    private final LabBackdropFrame page;
    private LabBackdropFrame fullPlayer;
    private final View dimLayer;
    private final float[] localPreset;
    private final Surface surface;
    private final float radiusDp;
    private final int[] ownerXY=new int[2],sourceXY=new int[2];
    private final float[] current=new float[KEYS.length],last=new float[KEYS.length];
    private RenderNode lens;
    private RuntimeShader shader;
    private int lastW=-1,lastH=-1,lastPad=-1;
    private boolean lastLight,failed;
    private int alpha=255;

    public LabLiquidGlassDrawable(View owner,float radiusDp,StarfieldView stars,View radioWall,LabBackdropFrame page) {
        this(owner,radiusDp,stars,radioWall,page,null,null,null);
    }
    public LabLiquidGlassDrawable(View owner,float radiusDp,StarfieldView stars,View radioWall,
                                  LabBackdropFrame page,Surface surface) {
        this(owner,radiusDp,stars,radioWall,page,null,null,null,surface);
    }
    /** A sheet owns its preset; it never writes to the global glass preference store. */
    public LabLiquidGlassDrawable(View owner,float radiusDp,StarfieldView stars,View radioWall,LabBackdropFrame page,
                                  LabBackdropFrame fullPlayer,View dimLayer,float[] localPreset) {
        this(owner,radiusDp,stars,radioWall,page,fullPlayer,dimLayer,localPreset,Surface.NAVIGATION);
    }
    private LabLiquidGlassDrawable(View owner,float radiusDp,StarfieldView stars,View radioWall,LabBackdropFrame page,
                                   LabBackdropFrame fullPlayer,View dimLayer,float[] localPreset,Surface surface) {
        this.owner=owner;this.radiusDp=radiusDp;this.stars=stars;this.radioWall=radioWall;this.page=page;
        this.fullPlayer=fullPlayer;this.dimLayer=dimLayer;
        this.localPreset=localPreset==null?null:localPreset.clone();
        this.surface=surface;
    }
    /** Used only for a root-layer lens whose backdrop changes with the player hero. */
    public void setPlayerBackdrop(LabBackdropFrame player) {
        if (fullPlayer == player) return;
        fullPlayer = player;
        invalidateSelf();
    }

    @Override public void draw(Canvas canvas) {
        Rect b=getBounds();
        if (Build.VERSION.SDK_INT<33 || !canvas.isHardwareAccelerated() || failed
                || AppearanceSystem.reduceTransparency() || b.width()<=0 || b.height()<=0) {
            fallback(canvas,b); return;
        }
        try {
            if (lens==null) { lens=new RenderNode("Lab optical crop"); shader=new RuntimeShader(AGSL); }
            float d=owner.getResources().getDisplayMetrics().density;
            for(int i=0;i<KEYS.length;i++) current[i]=localPreset==null?option(owner.getContext(),surface,i):localPreset[i];
            // Pad for all refracted samples, including those just outside the physical shape.
            // Extra padding for the pre-refraction blur kernel; avoid edge smearing.
            int pad=(int)Math.ceil((current[2]*1.8f*(1f+.02f*current[3])+3f+current[15]*2.5f)*d);
            int w=b.width(),h=b.height();
            int rw=w+2*pad,rh=h+2*pad;
            lens.setPosition(0,0,rw,rh);
            owner.getLocationInWindow(ownerXY);
            Canvas rec=lens.beginRecording(rw,rh);
            try {
                rec.drawColor(Ui.BG);
                rec.translate(pad-ownerXY[0]-b.left,pad-ownerXY[1]-b.top);
                drawSource(rec,stars,0);
                drawSource(rec,radioWall,1);
                drawSource(rec,page,2);
                // The full player is a sibling of the modal, not its ancestor. Capture only
                // the player content, never the modal or its children.
                if(fullPlayer!=null&&fullPlayer.isShown()&&fullPlayer.getAlpha()>0f)
                    drawSource(rec,fullPlayer,3);
                if(dimLayer!=null && dimLayer.getBackground() instanceof android.graphics.drawable.ColorDrawable) {
                    int color=((android.graphics.drawable.ColorDrawable)dimLayer.getBackground()).getColor();
                    int opacity=Math.round(android.graphics.Color.alpha(color)*dimLayer.getAlpha());
                    rec.drawColor((color&0x00ffffff)|(opacity<<24));
                }
            } finally { lens.endRecording(); }

            boolean light=Ui.isLightAppearance();
            if(lastW!=w||lastH!=h||lastPad!=pad||lastLight!=light||!java.util.Arrays.equals(current,last)) {
                shader.setFloatUniform("size",(float)w,(float)h);
                shader.setFloatUniform("padding",(float)pad);
                shader.setFloatUniform("radius",Math.min(radiusDp*d,Math.min(w,h)*.5f));
                shader.setFloatUniform("thickness",Math.min(current[0]*d,h*.48f));
                shader.setFloatUniform("ior",current[1]);
                shader.setFloatUniform("travel",current[2]*d);
                shader.setFloatUniform("dispersion",current[3]);
                shader.setFloatUniform("highlight",current[4]);
                shader.setFloatUniform("tint",current[5]);
                shader.setFloatUniform("density",d);
                shader.setFloatUniform("lightMode",light?1f:0f);
                shader.setFloatUniform("rimWidth",current[6]*d);
                shader.setFloatUniform("fresnelPower",current[7]);
                shader.setFloatUniform("angle",(float)Math.toRadians(current[8]));
                shader.setFloatUniform("opposite",current[9]);
                int dye=android.graphics.Color.HSVToColor(new float[]{current[10],current[11],light?.94f:.16f});
                shader.setFloatUniform("dyeColor",android.graphics.Color.red(dye)/255f,android.graphics.Color.green(dye)/255f,android.graphics.Color.blue(dye)/255f);
                shader.setFloatUniform("softness",current[12]);
                shader.setFloatUniform("darkEdge",current[13]);
                shader.setFloatUniform("glintPower",current[14]);
                RenderEffect optical=RenderEffect.createRuntimeShaderEffect(shader,"backdrop");
                // Blur only the captured scene BEFORE applying lens geometry, chromatic
                // dispersion and specular rim. Native foreground children stay sharp.
                float fog=current[15]*d;
                if(fog>.05f) {
                    RenderEffect frost=RenderEffect.createBlurEffect(fog,fog,android.graphics.Shader.TileMode.CLAMP);
                    lens.setRenderEffect(RenderEffect.createChainEffect(optical,frost));
                } else lens.setRenderEffect(optical);
                System.arraycopy(current,0,last,0,KEYS.length);
                lastW=w;lastH=h;lastPad=pad;lastLight=light;
            }
            int save=canvas.save();
            canvas.clipRect(b);
            canvas.translate(b.left-pad,b.top-pad);
            canvas.drawRenderNode(lens);
            canvas.restoreToCount(save);
            // Refresh only visible surfaces; no background service, no screen capture.
            if(owner.isShown() && owner.getWindowVisibility()==View.VISIBLE && owner.hasWindowFocus())
                owner.postInvalidateDelayed(SpringMotion.isReducedMotion()?66L:32L);
        } catch(RuntimeException | LinkageError ex) {
            failed=true;
            Log.w("LabLiquidGlass","Native lens unavailable; using accessible fallback",ex);
            fallback(canvas,b);
        }
    }
    private void drawSource(Canvas c,View v,int kind) {
        if(v==null||v.getVisibility()!=View.VISIBLE||v.getAlpha()<=0f) return;
        v.getLocationInWindow(sourceXY);
        int s=c.save();
        c.translate(sourceXY[0],sourceXY[1]);
        c.clipRect(0,0,v.getWidth(),v.getHeight());
        if(v.getAlpha()<.999f) c.saveLayerAlpha(0,0,v.getWidth(),v.getHeight(),Math.round(255*v.getAlpha()));
        if(kind==0) ((StarfieldView)v).drawLabCapturedFrame(c);
        else if(kind==2) ((LabBackdropFrame)v).drawCaptured(c);
        else if(kind==3) {
            if(v.getBackground()!=null)v.getBackground().draw(c);
            ((LabBackdropFrame)v).drawCaptured(c);
        } else if(v.getBackground()!=null) v.getBackground().draw(c);
        c.restoreToCount(s);
    }
    private void fallback(Canvas c,Rect b) {
        Drawable x=Ui.functionalGlass(radiusDp,owner.getContext());
        x.setBounds(b);x.setAlpha(alpha);x.draw(c);
    }
    @Override public void setAlpha(int alpha) { this.alpha=alpha;invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter colorFilter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public void getOutline(android.graphics.Outline outline) {
        Rect b=getBounds();
        if(!b.isEmpty()) outline.setRoundRect(b,Math.min(radiusDp*owner.getResources().getDisplayMetrics().density,Math.min(b.width(),b.height())*.5f));
    }
}
