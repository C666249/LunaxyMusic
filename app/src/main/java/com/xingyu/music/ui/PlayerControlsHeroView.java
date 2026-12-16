package com.xingyu.music.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;

/** A single, non-interactive render layer. The native controls retain their layout and actions. */
public final class PlayerControlsHeroView extends View {
    private final Pair title, artist, button;
    private final IconView miniGlyph, detailGlyph;
    private final float miniGlyphSize, detailGlyphSize;
    private final TextPaint paint = new TextPaint();
    private float progress;

    public PlayerControlsHeroView(Context context, View root,
                                 TextView miniTitle, TextView detailTitle,
                                 TextView miniArtist, TextView detailArtist,
                                 View miniPlay, View detailPlay, IconView miniGlyph, IconView detailGlyph) {
        super(context);
        int[] origin = new int[2];
        root.getLocationOnScreen(origin);
        title = Pair.make(miniTitle, detailTitle, origin, true);
        artist = Pair.make(miniArtist, detailArtist, origin, true);
        button = Pair.make(miniPlay, detailPlay, origin, false);
        this.miniGlyph = miniGlyph;
        this.detailGlyph = detailGlyph;
        miniGlyphSize = Math.min(miniGlyph.getWidth(), miniGlyph.getHeight());
        detailGlyphSize = Math.min(detailGlyph.getWidth(), detailGlyph.getHeight());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setElevation(Ui.dp(context, 29));
    }

    public boolean owns(View view) {
        return (title != null && title.has(view)) || (artist != null && artist.has(view))
                || (button != null && button.has(view));
    }

    public int elementCount() { return (title == null ? 0 : 1) + (artist == null ? 0 : 1) + (button == null ? 0 : 1); }
    public float flightProgress() { return progress; }
    public float flightY(int element) {
        Pair pair = element == 0 ? title : element == 1 ? artist : button;
        return pair == null ? Float.NaN : lerp(pair.from.y, pair.to.y, progress);
    }

    public void setFlightProgress(float p) {
        progress = Math.max(0f, Math.min(1f, p));
        suppressEndpoints();
        invalidate();
    }

    public void suppressEndpoints() {
        if (title != null) title.suppress();
        if (artist != null) artist.suppress();
        if (button != null) button.suppress();
    }

    public void restoreEndpoints() {
        if (title != null) title.restore();
        if (artist != null) artist.restore();
        if (button != null) button.restore();
    }

    @Override protected void onDraw(Canvas canvas) {
        float p = progress;
        drawLabel(canvas, title, p, false);
        drawLabel(canvas, artist, p, true);
        if (button == null) return;
        Edge a = button.from, b = button.to;
        float x = lerp(a.x,b.x,p), y = lerp(a.y,b.y,p);
        float w = lerp(a.w,b.w,p), h = lerp(a.h,b.h,p);
        drawSurface(canvas, a, x,y,w,h,1f-p);
        drawSurface(canvas, b, x,y,w,h,p);
        detailGlyph.drawHeroPlayback(canvas, x+w*.5f,y+h*.5f,
                lerp(miniGlyphSize,detailGlyphSize,p), color(miniGlyph.heroColor(),detailGlyph.heroColor(),p));
    }

    private void drawLabel(Canvas canvas, Pair pair, float p, boolean appendAlbum) {
        if (pair == null) return;
        Edge a = pair.from, b = pair.to;
        if (p <= 0f || p >= 1f) {
            Edge endpoint = p <= 0f ? a : b;
            int save = canvas.save();
            canvas.translate(endpoint.x, endpoint.y);
            endpoint.view.draw(canvas);
            canvas.restoreToCount(save);
            return;
        }
        TextView source = (TextView)a.view, target = (TextView)b.view;
        String primary = source.getText().toString();
        String full = target.getText().toString();
        if (primary.isEmpty()) primary = full;
        String extra = appendAlbum && full.startsWith(primary) ? full.substring(primary.length()) : "";
        paint.set(source.getPaint());
        paint.setTextSize(lerp(source.getTextSize(), target.getTextSize(),p));
        int color = color(source.getCurrentTextColor(),target.getCurrentTextColor(),p);
        paint.setColor(color);
        float available = lerp(a.lineWidth,b.lineWidth,p);
        float x = lerp(a.x+a.lineLeft,b.x+b.lineLeft,p);
        float y = lerp(a.y+a.baseline,b.y+b.baseline,p);
        CharSequence label = TextUtils.ellipsize(primary,paint,available,TextUtils.TruncateAt.END);
        int save = canvas.save();
        canvas.clipRect(x, y + paint.ascent() - 2f, x + available, y + paint.descent() + 2f);
        canvas.drawText(label,0,label.length(),x,y,paint);
        if (!extra.isEmpty() && label.length() == primary.length() && p > .42f) {
            float offset = paint.measureText(primary);
            paint.setAlpha(Math.round(Color.alpha(color)*Math.min(1f,(p-.42f)/.42f)));
            CharSequence suffix = TextUtils.ellipsize(extra,paint,Math.max(0f,available-offset),TextUtils.TruncateAt.END);
            canvas.drawText(suffix,0,suffix.length(),x+offset,y,paint);
        }
        canvas.restoreToCount(save);
    }

    private static void drawSurface(Canvas canvas, Edge edge, float x,float y,float w,float h,float alpha) {
        Drawable d = edge.view.getBackground();
        if (d == null || alpha <= 0f) return;
        int save = canvas.save();
        canvas.translate(x,y); canvas.scale(w/edge.w,h/edge.h);
        if (alpha >= 1f) d.draw(canvas);
        else {
            int layer = canvas.saveLayerAlpha(0,0,edge.w,edge.h,Math.round(255f*alpha));
            d.draw(canvas);
            canvas.restoreToCount(layer);
        }
        canvas.restoreToCount(save);
    }

    private static float lerp(float a,float b,float p) { return a+(b-a)*p; }
    private static int color(int a,int b,float p) {
        return Color.argb(Math.round(lerp(Color.alpha(a),Color.alpha(b),p)),
                Math.round(lerp(Color.red(a),Color.red(b),p)), Math.round(lerp(Color.green(a),Color.green(b),p)),
                Math.round(lerp(Color.blue(a),Color.blue(b),p)));
    }

    private static final class Pair {
        final Edge from,to;
        private Pair(Edge a,Edge b) { from=a;to=b; }
        boolean has(View v) { return from.view==v || to.view==v; }
        void suppress() { from.view.setAlpha(0f); to.view.setAlpha(0f); }
        void restore() { from.view.setAlpha(from.alpha); to.view.setAlpha(to.alpha); }
        static Pair make(View a,View b,int[] origin,boolean text) {
            Edge start = Edge.read(a,origin,text), end = Edge.read(b,origin,text);
            return start == null || end == null ? null : new Pair(start,end);
        }
    }
    private static final class Edge {
        View view;
        float x,y,w,h,baseline,lineLeft,lineWidth,alpha;
        static Edge read(View v,int[] origin,boolean text) {
            Rect visible = new Rect();
            if (v == null || v.getWidth() <= 0 || v.getHeight() <= 0 || !v.getGlobalVisibleRect(visible)
                    || visible.height() < v.getHeight()*.88f) return null;
            int[] pos = new int[2];
            v.getLocationOnScreen(pos);
            Edge edge = new Edge();
            edge.view=v; edge.x=pos[0]-origin[0]; edge.y=pos[1]-origin[1];
            edge.w=v.getWidth();edge.h=v.getHeight();edge.alpha=v.getAlpha();
            if(text) {
                TextView t=(TextView)v;
                Layout layout=t.getLayout();
                if(layout==null || layout.getLineCount()==0 || layout.getParagraphDirection(0)!=1) return null;
                edge.baseline=t.getBaseline();
                edge.lineLeft=t.getCompoundPaddingLeft()+layout.getLineLeft(0)-t.getScrollX();
                edge.lineWidth=Math.max(1f,layout.getWidth());
            }
            return edge;
        }
    }
}
