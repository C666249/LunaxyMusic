package com.xingyu.music.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import com.xingyu.music.MainActivity;
import com.xingyu.music.data.QQMusicApi;
import com.xingyu.music.data.NeteaseApi;
import com.xingyu.music.data.PlaybackUrlStore;
import com.xingyu.music.download.OfflineStore;
import com.xingyu.music.model.Song;
import com.xingyu.music.playback.PlaybackService;
import java.io.File;
import java.io.FileOutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/** Cloud emulator QA. Generated PCM is the decoder control; online cases are
 * observations of the unmodified stable app, not an availability guarantee. */
public final class PlaybackEvidenceInstrumentation extends Instrumentation {
    private MainActivity main;
    private PlaybackService player;
    private final StringBuilder report = new StringBuilder();
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    @Override public void onStart() {
        Bundle out = new Bundle();
        try {
            Context c = getTargetContext();
            if (!("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE))
                    || (c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) throw new AssertionError("isolated debug emulator required");
            c.getSharedPreferences("lunaxy_onboarding", Context.MODE_PRIVATE).edit().putBoolean("first_run_guide_v1_done",true).commit();
            ActivityMonitor monitor = addMonitor(MainActivity.class.getName(), null, false);
            c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            main = (MainActivity) waitForMonitorWithTimeout(monitor, 45_000L);
            if (main == null) throw new AssertionError("startup");
            Field field = MainActivity.class.getDeclaredField("playback");
            field.setAccessible(true);
            long deadline = SystemClock.elapsedRealtime()+30_000L;
            while (player == null && SystemClock.elapsedRealtime() < deadline) {
                runOnMainSync(() -> { try { player = (PlaybackService) field.get(main); } catch (Exception e) { throw new AssertionError(e); } });
                SystemClock.sleep(200);
            }
            if (player == null) throw new AssertionError("PlaybackService not connected");
            Song control = new Song("local","qa-tone", "QA 440 Hz PCM", "QA synthetic", "", "", 12000);
            File wav = makeTone(c);
            new OfflineStore(c).putLocalCopy(control,wav,"audio/wav");
            if (!observe(control,12_000L)) throw new AssertionError("Generated audio did not reach READY and advance");
            note("offline_control=PLAYING_AND_ADVANCING");
            verifyCachedLowRate(c,wav);
            probe("夏天的风","火羊瞌睡了");
            probe("平凡之路","朴树");
            out.putString("stream","\n"+report);
            finish(Activity.RESULT_OK,out);
        } catch (Throwable t) {
            note("HARNESS_ERROR "+Log.getStackTraceString(t));
            out.putString("stream","\n"+report);
            finish(Activity.RESULT_CANCELED,out);
        }
    }
    private void verifyCachedLowRate(Context c, File wav) throws Exception {
        byte[] audio=Files.readAllBytes(wav.toPath());
        AtomicInteger gets=new AtomicInteger();
        try(ServerSocket listener=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"))){
            Thread server=new Thread(()->{
                while(!listener.isClosed()) try(Socket request=listener.accept()){
                    request.setSoTimeout(2500);
                    BufferedReader in=new BufferedReader(new InputStreamReader(request.getInputStream(), StandardCharsets.US_ASCII));
                    String first=in.readLine();
                    if(first==null)continue;
                    for(String line;(line=in.readLine())!=null&&!line.isEmpty();) { }
                    if(first.startsWith("GET "))gets.incrementAndGet();
                    var bytes=request.getOutputStream();
                    bytes.write(("HTTP/1.1 200 OK\r\nContent-Type: audio/wav\r\nContent-Length: "+audio.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    if(first.startsWith("GET "))bytes.write(audio);
                    bytes.flush();
                }catch(Exception ignored){ }
            },"qa-loopback-wave");
            server.setDaemon(true);server.start();
            Song s=new Song("wy","qa-valid-128","QA HTTP 128k cache","QA synthetic","","",12000L);
            new PlaybackUrlStore(c).put("wy",s.sourceId,"128k","http://127.0.0.1:"+listener.getLocalPort()+"/tone.wav","qdy","QA loopback");
            if(!observe(s,12_000L)||gets.get()<1)throw new AssertionError("Known exact lower-quality route did not play over HTTP");
            String trace=player.diagnostics();
            if(!trace.contains("ready-cache")||!trace.contains("playback-ok")||trace.contains(" · score="))
                throw new AssertionError("Cache playback must not wait on a fresh provider");
            note("cache_control=HTTP_GET_READY_AND_ADVANCING");
        }
    }

    private void probe(String title,String artist) throws Exception {
        List<Song> matches = new ArrayList<>();
        for (String provider : List.of("QQ","NetEase")) {
            try {
                List<Song> found = provider.equals("QQ") ? new QQMusicApi().search(title+" "+artist, 10)
                        : new NeteaseApi().search(title+" "+artist,10);
                note("catalog "+provider+" "+title+" results="+found.size());
                for (Song s : found) if (title.equals(s.title) && s.artist.contains(artist)) {matches.add(s);break;}
            } catch (Exception e) { note("catalog_error "+provider+" "+clean(e.getClass().getSimpleName()+": "+e.getMessage())); }
        }
        if (matches.isEmpty()) { note("online_result "+title+" EXACT_CATALOG_MATCH_NOT_FOUND"); return; }
        for (Song s : matches) {
            boolean heard = observe(s,48_000L);
            note("online_result "+title+" "+s.source+" "+(heard?"PLAYING_AND_ADVANCING":"NOT_VERIFIED"));
            if (heard) break;
        }
    }
    private boolean observe(Song song,long timeout) throws Exception {
        runOnMainSync(() -> player.playQueue(List.of(song),0));
        long deadline = SystemClock.elapsedRealtime()+timeout, first = -1;
        JSONObject actual = null;
        boolean result = false;
        while (SystemClock.elapsedRealtime()<deadline) {
            actual = main.agentPlaybackState();
            JSONObject active=actual.optJSONObject("song");
            if (active!=null && song.key().equals(active.optString("key"))) {
                if(actual.optBoolean("playing")) {
                    long at=actual.optLong("position_ms");
                    if(first<0)first=at;
                    if(at-first>=900L){result=true;break;}
                }
                if(actual.has("error"))break;
            }
            SystemClock.sleep(220);
        }
        note("PLAYBACK_STATE "+song.title+" "+actual);
        note("PLAYBACK_TRACE "+song.title+"\n"+clean(player.diagnostics()));
        return result;
    }
    private File makeTone(Context c) throws Exception {
        int samples=16_000*12,bytes=samples*2;
        ByteBuffer b=ByteBuffer.allocate(44+bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{'R','I','F','F'}).putInt(bytes+36).put(new byte[]{'W','A','V','E','f','m','t',' '});
        b.putInt(16).putShort((short)1).putShort((short)1).putInt(16000).putInt(32000).putShort((short)2).putShort((short)16);
        b.put(new byte[]{'d','a','t','a'}).putInt(bytes);
        for(int i=0;i<samples;i++)b.putShort((short)(3400*Math.sin(i*2*Math.PI*440/16000)));
        File f=new File(c.getFilesDir(),"qa-generated-440hz.wav");
        try(FileOutputStream out=new FileOutputStream(f)){out.write(b.array());}
        return f;
    }
    private static String clean(String s) {return s==null?"":s.replaceAll("https?://[^\\s]+","[url redacted]");}
    private void note(String s) { report.append(s).append('\n'); Log.i("LunaxyPlayQA",s); }
}
