import com.xingyu.music.ambient.AmbientPalette;
public final class AmbientPaletteTest {
    public static void main(String[] args){
        int[] a=AmbientPalette.fromPixels(new int[]{0xffff2600,0xffcf3300,0xffe92010,0xfff07a39},3).colors;
        int[] b=AmbientPalette.fromPixels(new int[]{0xff075fff,0xff144bca,0xff006bca,0xff26b0f4},3).colors;
        if(((a[0]>>16)&255)<(a[0]&255)||((b[0]>>16)&255)>(b[0]&255))throw new AssertionError("cover extraction must distinguish red and blue");
        if(AmbientPalette.mix(0xff000000,0xffffffff,0)!=0xff000000||AmbientPalette.mix(0xff000000,0xffffffff,1)!=0xffffffff)throw new AssertionError("terminal exactness");
        if(AmbientPalette.fromPixels(null,38).colors.length!=3)throw new AssertionError("fallback");
        System.out.println("AMBIENT_PALETTE_PASS");
    }
}
