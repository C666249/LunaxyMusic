package com.xingyu.music.ui;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Native 24-unit port of Nexa 149 traceIconPaths, selected by actual tool id. */
final class AgentSemanticGlyph extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    AgentSemanticGlyph(Context c,String tool){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(1.65f);ink.setStrokeCap(Paint.Cap.ROUND);ink.setStrokeJoin(Paint.Join.ROUND);ink.setColor(Ui.TEXT_2);
        String t=tool==null?"":tool;
        if(t.startsWith("search")||t.equals("web_search")||t.equals("find_similar_songs")){path.addCircle(10,10,8,Path.Direction.CW);line(16,16,21,21);}
        else if(t.contains("favorites")){path.moveTo(12,20);path.cubicTo(1,13,1,6,6,5);path.cubicTo(9,4,11,6,12,8);path.cubicTo(13,6,15,4,18,5);path.cubicTo(23,6,23,13,12,20);}
        else if(t.contains("delete")||t.contains("remove")||t.startsWith("forget")){line(3,6,21,6);line(9,6,9,3,15,3,15,6);line(6,6,7,21,17,21,18,6);line(10,10,10,17);line(14,10,14,17);}
        else if(t.startsWith("undo")){path.moveTo(3,10);path.lineTo(13,10);path.cubicTo(21,10,21,22,13,22);line(3,10,8,5);line(3,10,8,15);}
        else if(t.contains("timer")){path.moveTo(18,8);path.cubicTo(18,0,6,0,6,8);path.cubicTo(6,15,3,15,3,17);path.lineTo(21,17);path.cubicTo(21,15,18,15,18,8);line(10,21,14,21);}
        else if(t.startsWith("get_taste")||t.contains("analysis")||t.contains("recommend")){line(3,3,3,21,21,21);line(6,15,11,10,15,13,20,6);}
        else if(t.startsWith("create")||t.startsWith("add")||t.startsWith("build")||t.startsWith("remember")){line(13,3,5,3,5,21,19,21,19,9,13,3,13,9,19,9);line(8,15,16,15);line(12,11,12,19);}
        else if(t.startsWith("get")||t.startsWith("list")||t.startsWith("audit")){path.moveTo(12,6);path.cubicTo(9,3,6,3,2,4);line(2,4,2,19);path.moveTo(2,19);path.cubicTo(6,18,9,18,12,21);path.cubicTo(15,18,18,18,22,19);line(22,19,22,4);path.moveTo(22,4);path.cubicTo(18,3,15,3,12,6);line(12,6,12,21);}
        else if(t.startsWith("edit")||t.startsWith("rename")||t.startsWith("reorder")||t.startsWith("update")||t.startsWith("set")){line(12,4,5,4,5,20,20,20,20,13);line(10,14,11,10,19,2,23,6,15,14,10,14);}
        else if(t.startsWith("play")){line(8,4,20,12,8,20,8,4);}
        else {line(4,4,20,4,20,20,4,20,4,4);line(6,9,9,12,6,15);line(12,15,17,15);}
    }
    private void line(float... xy){path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);}
    @Override protected void onDraw(Canvas c){super.onDraw(c);float size=Math.min(getWidth(),getHeight());c.save();c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/24f,size/24f);c.drawPath(path,ink);c.restore();}
}
