from pathlib import Path
import tempfile,subprocess
p=Path(__file__).resolve().parents[1]/'app/src/main/java/com/xingyu/music/data/LightweightAudioFeatures.java'
with tempfile.TemporaryDirectory() as d:
 t=Path(d)/'Test.java'
 t.write_text('''import com.xingyu.music.data.LightweightAudioFeatures;
public class Test {
  public static void main(String[] a) {
    int sr=8000; short[] silence=new short[sr*10];
    if (LightweightAudioFeatures.analyze(silence,sr).hasReliableTempo())throw new AssertionError("silence gave fake BPM");
    short[] pulses=new short[sr*25];
    for(int i=0;i<pulses.length;i++){
      int phase = i%(sr/2); // 120bpm
      if(phase<sr/35) pulses[i]=(short)(Math.sin(2*Math.PI*210*i/sr)*16000);
    }
    LightweightAudioFeatures.Result r=LightweightAudioFeatures.analyze(pulses,sr);
    if(!(r.rms>.01))throw new AssertionError("RMS missing");
    if(!r.hasReliableTempo() || Math.abs(r.bpm-120)>5)throw new AssertionError("BPM not near 120: "+r.bpm);
    if(LightweightAudioFeatures.analyze(new short[10],sr).hasReliableTempo())throw new AssertionError("tiny sample generated BPM");
    System.out.println("V97 PCM features: silence/short/pulse + provenance PASS; BPM="+r.bpm);
  }
}''')
 args=['javac','-encoding','UTF-8','-d',d,str(p),str(t)];
 r=subprocess.run(args,capture_output=True,text=True)
 print(r.stderr)
 assert r.returncode==0
 r=subprocess.run(['java','-cp',d,'Test'],capture_output=True,text=True)
 print(r.stdout,r.stderr);assert r.returncode==0
