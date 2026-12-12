package com.xingyu.music.agent;

import android.view.MotionEvent;

/** Activity-level two-finger downward swipe, adapted from Nexa's native recognizer. */
public final class AgentTwoFingerWake {
    private long firstAt;
    private float firstX,firstY,ax,ay,bx,by;
    private int a=-1,b=-1;
    private boolean rejected;
    public void reset(){a=b=-1;rejected=false;firstAt=0;}
    public void invalidate(){rejected=true;}
    public static boolean matches(float dxA,float dyA,float dxB,float dyB){
        float dy=Math.min(dyA,dyB),drift=Math.max(Math.abs(dxA),Math.abs(dxB));
        return dy>=52f && dy>drift*1.25f && Math.abs(dyA-dyB)<=44f && Math.abs(dxA-dxB)<=40f;
    }
    public boolean observe(MotionEvent e,float density){
        float d=Math.max(.1f,density);
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                reset();firstAt=e.getEventTime();firstX=e.getX();firstY=e.getY();break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if(rejected||e.getPointerCount()!=2||e.getEventTime()-firstAt>350L||Math.hypot(e.getX(0)-firstX,e.getY(0)-firstY)>24*d){invalidate();break;}
                a=e.getPointerId(0);b=e.getPointerId(1);ax=e.getX(0);ay=e.getY(0);bx=e.getX(1);by=e.getY(1);
                if(Math.hypot(ax-bx,ay-by)<24*d)invalidate();break;
            case MotionEvent.ACTION_MOVE:
                if(rejected)break;
                if(a<0||b<0){if(Math.hypot(e.getX()-firstX,e.getY()-firstY)>24*d)invalidate();break;}
                if(e.getPointerCount()!=2){invalidate();break;}
                int ia=e.findPointerIndex(a),ib=e.findPointerIndex(b);
                if(ia<0||ib<0){invalidate();break;}
                float dxA=(e.getX(ia)-ax)/d,dyA=(e.getY(ia)-ay)/d,dxB=(e.getX(ib)-bx)/d,dyB=(e.getY(ib)-by)/d;
                float drift=Math.max(Math.abs(dxA),Math.abs(dxB));
                if((drift>24&&drift>Math.max(dyA,dyB))||Math.min(dyA,dyB)<-18||Math.abs(dxA-dxB)>40||Math.abs(dyA-dyB)>48){invalidate();break;}
                if(matches(dxA,dyA,dxB,dyB)){invalidate();return true;}break;
            case MotionEvent.ACTION_POINTER_UP:case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:invalidate();break;
        }
        return false;
    }
}
