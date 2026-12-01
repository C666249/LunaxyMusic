from pathlib import Path
import tempfile, subprocess, shutil
root=Path(__file__).resolve().parents[1]/'app/src/main/java/com/xingyu/music/agent'
with tempfile.TemporaryDirectory() as td:
 t=Path(td)
 def put(path,source):
  target=t/path;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(source)
 put('android/annotation/SuppressLint.java','package android.annotation; public @interface SuppressLint {String[] value();}')
 put('android/os/SystemClock.java','package android.os; public final class SystemClock { public static long elapsedRealtime(){ return System.currentTimeMillis();}}')
 put('android/media/AudioFormat.java','package android.media; public class AudioFormat {public static final int CHANNEL_IN_MONO=16; public static final int ENCODING_PCM_16BIT=2;}')
 put('android/media/MediaRecorder.java','package android.media; public class MediaRecorder {public static class AudioSource { public static final int MIC=1; public static final int VOICE_RECOGNITION=6; }}')
 put('android/media/AudioRecord.java','''package android.media;
 public class AudioRecord {
  public static final int STATE_INITIALIZED=1, RECORDSTATE_RECORDING=3;
  public AudioRecord(int src,int sr,int channel,int enc,int buf){}
  public static int getMinBufferSize(int a,int b,int c){return 512;}
  public int getState(){return STATE_INITIALIZED;}
  public int getRecordingState(){return RECORDSTATE_RECORDING;}
  public void startRecording(){}
  public int read(short[] dest,int off,int len){return -1;}
  public void stop(){}
  public void release(){}
 }
 ''')
 for name in ['PersonalWakeListener.java','PersonalWakeFeatureExtractor.java']:
  (t/'com/xingyu/music/agent').mkdir(parents=True,exist_ok=True)
  shutil.copy(root/name,t/'com/xingyu/music/agent'/name)
 put('com/xingyu/music/agent/PersonalWakeVadRuntimeTest.java','''package com.xingyu.music.agent;
 public final class PersonalWakeVadRuntimeTest {
  static short[] frame(double amplitude, int j){
    short[] f = new short[320];
    for(int i=0;i<320;i++) {
      double tm=(j*320+i)/16000d;
      f[i] = (short)Math.round(amplitude * (Math.sin(2*Math.PI*380*tm)+.45*Math.sin(2*Math.PI*790*tm)) * 32767 / 1.45);
    }
    return f;
  }
  static short[] run(double amp, int speechFrames){
    PersonalWakeListener.SpeechSegmenter vad = new PersonalWakeListener.SpeechSegmenter();
    short[] utterance=null;
    for (int j=0;j<50;j++) {
      short[] out=vad.accept(frame(j>=8&&j<8+speechFrames?amp:0,j),320);
      if(out!=null)utterance=out;
    }
    return utterance;
  }
  public static void main(String[] args){
    short[] phrase = run(.31, 14); // 280ms, previously V137 frequently rejected short wake phrases
    if(phrase==null || phrase.length<4000)throw new AssertionError("Short phrase missing");
    float[] a=PersonalWakeFeatureExtractor.extract(phrase,phrase.length);
    if(a.length<PersonalWakeFeatureExtractor.FEATURE_DIM*5)throw new AssertionError("No MFCC template");
    short[] quiet=run(0, 14);
    if(quiet!=null)throw new AssertionError("Silence incorrectly accepted");
    short[] faint=run(.018,14);
    if(faint==null)throw new AssertionError("Normal quiet utterance missed");
    float score=PersonalWakeListener.templateSimilarity(a,a);
    if(score<.99f)throw new AssertionError("Template does not match itself: "+score);
    System.out.println("PASS: 280ms utterance + quiet voice + silence rejection + MFCC matching, cosine="+score);
  }
 }
 ''')
 sources=[str(p) for p in t.rglob('*.java')]
 p=subprocess.run(['javac','-encoding','UTF-8','-d',str(t/'classes'),*sources],capture_output=True,text=True)
 print('javac rc',p.returncode,p.stderr[:3500]);
 if p.returncode:raise SystemExit(1)
 p=subprocess.run(['java','-cp',str(t/'classes'),'com.xingyu.music.agent.PersonalWakeVadRuntimeTest'],capture_output=True,text=True)
 print('runtime rc',p.returncode,p.stdout,p.stderr[:3500]);
 if p.returncode:raise SystemExit(1)
