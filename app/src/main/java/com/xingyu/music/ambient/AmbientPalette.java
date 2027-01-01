package com.xingyu.music.ambient;

/** Platform-independent palette math: weighted hue buckets, deliberately bounded luminance. */
public final class AmbientPalette {
    public final int[] colors;
    public AmbientPalette(int[] colors) { this.colors=colors.clone(); }
    public static AmbientPalette fromPixels(int[] pixels, int seed) {
        if(pixels==null||pixels.length==0) {
            float h=(seed&0xffff)%360;
            return new AmbientPalette(new int[]{hsv(h,.55f,.55f),hsv(h+36,.68f,.66f),hsv(h+183,.42f,.49f)});
        }
        float[] weights=new float[12], sat=new float[12], val=new float[12];
        for(int rgb:pixels){
            if((rgb>>>24)<64)continue;
            float r=(rgb>>16&255)/255f,g=(rgb>>8&255)/255f,b=(rgb&255)/255f;
            float hi=Math.max(r,Math.max(g,b)),lo=Math.min(r,Math.min(g,b)),d=hi-lo;
            if(hi<.12f||d<.07f)continue;
            float h=hi==r?(g-b)/d:hi==g?2+(b-r)/d:4+(r-g)/d;
            h=(h*60+360)%360;
            int k=Math.min(11,(int)(h/30)); float s=d/hi, w=(.2f+s)*(.4f+hi);
            weights[k]+=w; sat[k]+=w*s; val[k]+=w*hi;
        }
        int a=0; for(int i=1;i<12;i++)if(weights[i]>weights[a])a=i;
        if(weights[a]==0)return fromPixels(null,seed);
        int b=-1;
        for(int i=0;i<12;i++){int dist=Math.min(Math.abs(i-a),12-Math.abs(i-a));if(dist<2)continue;if(b<0||weights[i]>weights[b])b=i;}
        float h=a*30+15, s=clamp(sat[a]/weights[a],.24f,.78f);
        float v=clamp(val[a]/weights[a],.36f,.74f);
        float h2=b>=0&&weights[b]>weights[a]*.12f?b*30+15:h+36;
        return new AmbientPalette(new int[]{hsv(h,s,v),hsv(h2,Math.min(.8f,s+.08f),Math.min(.82f,v+.1f)),hsv(h-28,s*.8f,Math.max(.3f,v*.75f))});
    }
    public static int mix(int a,int b,float t){t=clamp(t,0,1);return 0xff000000|Math.round((a>>16&255)*(1-t)+(b>>16&255)*t)<<16|Math.round((a>>8&255)*(1-t)+(b>>8&255)*t)<<8|Math.round((a&255)*(1-t)+(b&255)*t);}
    private static float clamp(float n,float low,float high){return Math.max(low,Math.min(high,n));}
    private static int hsv(float h,float s,float v){
        h=(h%360+360)%360;float c=v*s,x=c*(1-Math.abs((h/60)%2-1)),m=v-c,r=0,g=0,b=0;
        switch((int)(h/60)){case 0:r=c;g=x;break;case 1:r=x;g=c;break;case 2:g=c;b=x;break;case 3:g=x;b=c;break;case 4:r=x;b=c;break;default:r=c;b=x;}
        return 0xff000000|Math.round((r+m)*255)<<16|Math.round((g+m)*255)<<8|Math.round((b+m)*255);
    }
}
