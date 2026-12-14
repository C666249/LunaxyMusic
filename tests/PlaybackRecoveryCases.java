package com.xingyu.music.data;

import android.content.Context;
import com.xingyu.music.model.Song;
import com.xingyu.music.model.SourceVariant;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Only the LX engine, transport, directory search and Android storage are substitutes.
 * All routing, status classification, quality fallback, pin & cache reads are production. */
class TrackVariantEnricher {
    static int searches;
    TrackVariantEnricher(TrackVariantStore store){}
    Song enrichIfNeeded(Song s,PlaybackTrace tr){searches++;return s;}
    void destroy(){}
}

class ResolverHttpDiagnostics {
    static int huibqHttpCodeSince(long ts){return 0;}
}

class LxSourceRuntime {
    static String mode;
    static final List<String> calls=new ArrayList<>();
    static int constructed;
    private final String id;
    private final boolean initFailed;
    static class RuntimeResult {
        final String url,quality;
        RuntimeResult(String url,String q){this.url=url;quality=q;}
    }
    LxSourceRuntime(Context c, ResolverProvider p) {
        id=p.id;
        constructed++;
        initFailed="init".equals(mode);
    }
    String initError(){return initFailed?"初始化失败：网络超时":null;}
    boolean isReady(){return !initFailed;}
    String capabilitySummary(){return "";}
    boolean supportsPlatform(SourceVariant v) throws Exception {return supportsPlatform(v.source);}
    boolean supportsPlatform(String platform) throws Exception {
        if(initFailed) throw new Exception(initError());
        return true;
    }
    boolean supportsRoute(String p,String q){return true;}
    RuntimeResult musicUrl(SourceVariant v, Song song, String q) throws Exception {
        calls.add(id+"|"+v.source+"|"+q);
        int code=200;
        if(q.equals("320k")) switch(mode){
            case "invalid": throw new Exception("invalid musicUrl result");
            case "unsupported": throw new Exception("UNSUPPORTED wy/320k");
            case "404":
                if(!id.equals("qdy"))throw new Exception("音质不支持");
                code=404;
                break;
            case "stack": throw new Exception("Error: bad url\n   at parseResult (<anonymous>:429:18)");
            case "rate": throw new Exception("HTTP 429 Too Many Requests");
            case "forbidden": throw new Exception("HTTP 403 Forbidden");
            case "network": throw new Exception("UnknownHostException: unable to resolve host");
            case "blocked": throw new Exception("block ip");
            case "probe429":
                if(!id.equals("qdy"))throw new Exception("HTTP 403 Forbidden");
                code=429;
                break;
        }
        return new RuntimeResult("https://qa.invalid/"+code,q);
    }
    void destroy(){}
}

public final class PlaybackRecoveryCases {
    static final Song ONE=new Song("wy","1","测试音轨","测试艺术家","","",200000);
    static final Song TWO=new Song("wy","2","另一个音轨","测试艺术家","","",200000);
    static final String[] CATS={"wy","kw","kg","tx"};
    static final String[] SOURCES={"qdy","juhe","lx","flower","huibq","grass","sixyin","ikun"};
    static int failures,total;
    static final List<String> calls=LxSourceRuntime.calls;
    interface Case {void run() throws Exception;}

    static void run(String title, Case test){
        total++;
        LxSourceRuntime.mode="ok";
        LxSourceRuntime.constructed=0;
        TrackVariantEnricher.searches=0;
        calls.clear();
        try {test.run();System.out.println("PASS "+title);}
        catch(Throwable e){failures++;System.out.println("FAIL "+title+" : "+e+" calls="+calls);}
    }
    static void require(boolean ok,String note){if(!ok)throw new AssertionError(note);}
    static SourceCoordinator.Resolution resolve(SourceCoordinator sc)throws Exception{
        return sc.resolve(ONE,new PlaybackTrace(),Set.of());
    }
    static void rejected(SourceCoordinator sc,Song s) throws Exception {
        try {sc.resolve(s,new PlaybackTrace(),Set.of());throw new AssertionError("Unexpected candidate");}
        catch(ResolverFailure expected){/* no viable route */}
    }
    static void checkLower(String kind)throws Exception{
        LxSourceRuntime.mode=kind;
        SourceCoordinator sc=new SourceCoordinator(new Context());
        var result=resolve(sc);
        require("128k".equals(result.quality) && !result.fromCache,"missing fresh 128k");
        require(calls.contains("qdy|wy|128k"),"qdy 128k should remain eligible");
        require(calls.size()<=2*SOURCES.length+1,"unbounded referrals");
    }
    static void checkBlocked(String kind)throws Exception{
        LxSourceRuntime.mode=kind;
        SourceCoordinator sc=new SourceCoordinator(new Context());
        rejected(sc,ONE);
        require(!calls.isEmpty()&&calls.stream().noneMatch(x->x.endsWith("|128k")),"retried restricted route");
    }
    static void cached(String catalog)throws Exception{
        Context c=new Context();
        Song song=new Song(catalog,"1","同一音轨","测试艺术家","","",200000);
        new PlaybackUrlStore(c).put(catalog,"1","128k","https://qa.invalid/200","qdy","QDY");
        SourceCoordinator sc=new SourceCoordinator(c);
        var r=sc.resolve(song,new PlaybackTrace(),Set.of());
        require(r.fromCache&&r.quality.equals("128k"),"proof-backed 128k not selected");
        require(calls.isEmpty()&&TrackVariantEnricher.searches==0,"network before proven cache");
    }
    static void noRetiredPin() throws Exception {
        Context c=new Context();
        Path dir=Files.createTempDirectory("retired-pin-");
        c.files=dir.toFile();
        SourceScriptStore store=new SourceScriptStore(c);
        Path pin=dir.resolve("lx-source-stable-v14/lx.js");
        try{
            // Inert comment fixture only, never execute an old script.
            Files.writeString(pin,"// globalThis.lx "+"test".repeat(40));
            try {store.load(new ResolverProvider("lx","Retired","","",1,false));}
            catch(Exception blocked){return;}
            throw new AssertionError("Retired source loaded from an old pin");
        }finally{
            Files.deleteIfExists(pin);Files.deleteIfExists(pin.getParent());Files.deleteIfExists(dir);
        }
    }

    static void cacheFence(String provider,String mode)throws Exception{
        for(String affinity : List.of(provider, "juhe")){
            Context c=new Context();
            // Cover both preferred and fallback cache paths.
            new TrackRouteStore(c).markReady(ONE.key(),"wy","128k",affinity,affinity);
            new PlaybackUrlStore(c).put("wy","1","128k","https://qa.invalid/200",provider,provider);
            if(mode.equals("cool")){
                new SourceHealthStore(c).globalFailure(provider,"HTTP 429",20*60*1000L);
            }
            if(mode.equals("ancient") || mode.equals("future")){
                var prefs=c.getSharedPreferences("xingyu_playback_urls_v8",0);
                long saved=mode.equals("ancient") ? 1L : System.currentTimeMillis()+60*60*1000L;
                var old=new org.json.JSONObject(prefs.getString("wy:1:128k","")).put("savedAt",saved);
                prefs.edit().putString("wy:1:128k",old.toString()).apply();
            }
            calls.clear();
            var r=resolve(new SourceCoordinator(c));
            require(!r.fromCache && r.quality.equals("320k") && !calls.isEmpty(),
                    "invalid cache displaced fresh 320k: "+r.routeKey+" "+mode+" affinity="+affinity);
            if(mode.equals("cool")) require(calls.stream().noneMatch(s->s.startsWith(provider+"|")),
                    "cooldown ignored on live route");
        }
    }

    public static void main(String[] args){
        run("first valid bind, not READY until player confirms",()->{
            Context c=new Context();
            SourceCoordinator sc=new SourceCoordinator(c);
            var r=resolve(sc);
            require(!r.fromCache && r.quality.equals("320k") && calls.size()==1,"first high quality");
            require(new PlaybackUrlStore(c).get("wy","1","320k")==null,"unconfirmed candidate cached");
            sc.markPlaybackSuccess(r,300);
            require(resolve(sc).fromCache&&calls.size()==1,"confirmed cache not reused");
        });
        run("explicit unsupported quality",()->checkLower("unsupported"));
        run("invalid URL at high quality",()->checkLower("invalid"));
        run("404 at high quality",()->checkLower("404"));
        run("128k READY before network (wy)",()->cached("wy"));
        run("128k READY before enrichment (tx)",()->cached("tx"));
        run("excluded cached route not reused",()->{
            Context c=new Context();
            new PlaybackUrlStore(c).put("wy","1","320k","https://qa.invalid/200","qdy","QDY");
            var r=new SourceCoordinator(c).resolve(ONE,new PlaybackTrace(),Set.of("qdy|wy|320k"));
            require(!r.fromCache&&!r.routeKey.equals("qdy|wy|320k"),"previously rejected route reused");
        });
        run("all high quality routes already rejected by player",()->{
            Set<String> excluded=new HashSet<>();
            for(String id:SOURCES)excluded.add(id+"|wy|320k");
            var r=new SourceCoordinator(new Context()).resolve(ONE,new PlaybackTrace(),excluded);
            require(r.quality.equals("128k")&&calls.size()==1,"did not fall back once");
        });
        run("filter skips do not exhaust budget",()->{
            List<SourceVariant> variants=new ArrayList<>();
            Set<String> excluded=new HashSet<>();
            for(String cat:CATS){
                variants.add(new SourceVariant(cat,cat,true,true));
                for(String id:SOURCES)excluded.add(id+"|"+cat+"|320k");
            }
            excluded.remove("qdy|tx|320k");
            Song s=new Song("测试音轨","测试艺术家","","",200000,variants);
            var r=new AudioProviderHub(new Context()).resolveMatrix(s,"320k",excluded,null,new PlaybackTrace());
            require("qdy|tx|320k".equals(r.routeKey)&&calls.size()==1,"skips starved eligible route");
        });
        run("failed initialization recovers after cooldown",()->{
            LxSourceRuntime.mode="init";
            Context c=new Context();SourceCoordinator sc=new SourceCoordinator(c);
            rejected(sc,ONE);
            int old=LxSourceRuntime.constructed;
            LxSourceRuntime.mode="ok";
            rejected(sc,TWO);
            require(LxSourceRuntime.constructed==old&&calls.isEmpty(),"retried during cooldown");
            // Move the fixture's clock past cooldown without sleeping.
            var prefs=c.getSharedPreferences("source_health_v8",0);
            for(String key:prefs.getAll().keySet())if(key.endsWith(".cooldown"))prefs.edit().putLong(key,1L).apply();
            var result=sc.resolve(TWO,new PlaybackTrace(),Set.of());
            require(result.quality.equals("320k")&&calls.size()==1,"failed runtime not recycled");
        });
        run("JS stack line 429 is not a rate limit",()->{
            checkLower("stack");
            require(ResolverFailure.classify("Error: bad url\n    at run (<anonymous>:429:18)").kind!=ResolverFailure.Kind.RATE_LIMITED,"false 429");
        });
        run("actual 429 applies across songs without lower-rate retry",()->{
            LxSourceRuntime.mode="rate";
            SourceCoordinator sc=new SourceCoordinator(new Context());
            rejected(sc,ONE);
            require(!calls.isEmpty()&&calls.stream().noneMatch(x->x.endsWith("|128k")),"retried 429");
            calls.clear();LxSourceRuntime.mode="ok";rejected(sc,TWO);
            require(calls.isEmpty(),"ignored rate cooldown");
        });
        run("403 stops reattempts on this route",()->checkBlocked("forbidden"));
        run("DNS failure does not trigger another quality",()->checkBlocked("network"));
        run("cancelled resolution is neutral",()->{
            ResolutionAttempt at=new ResolutionAttempt();at.cancel();
            try {new SourceCoordinator(new Context()).resolve(ONE,new PlaybackTrace(),Set.of(),at);}
            catch(InterruptedException expected){require(calls.isEmpty(),"calls after cancellation");return;}
            throw new AssertionError("cancel ignored");
        });
        run("retired script cannot be revived by pin",PlaybackRecoveryCases::noRetiredPin);
        run("IP restriction is not a quality failure",()->checkBlocked("blocked"));
        run("HTTP 429 from the direct Range probe must not be handed to player",()->checkBlocked("probe429"));
        run("Chinese timeout is classified as network",()->require(ResolverFailure.classify("获取播放地址超时").kind==ResolverFailure.Kind.NETWORK,"Chinese timeout"));
        run("Chinese HTTP 429 is classified as rate-limited",()->require(ResolverFailure.classify("HTTP错误: 429").kind==ResolverFailure.Kind.RATE_LIMITED,"Chinese 429"));
        run("bitrate is not a rate limit",()->{
            Context c=new Context();SourceCoordinator sc=new SourceCoordinator(c);
            var r=resolve(sc);sc.markPlaybackFailure(r,"unsupported bitrate",0L);
            require(!new SourceHealthStore(c).cooling(r.providerId,"wy","320k"),"bitrate treated as rate limit");
        });
        run("Retired lx no longer surfaces via its cached 128k URL",()->cacheFence("lx","retired"));
        run("Known HTTP 429 applies before URL cache",()->cacheFence("qdy","cool"));
        run("Ancient 128k does not outrank a valid 320k",()->{cacheFence("qdy","ancient");cacheFence("qdy","future");});
        System.out.println("Playback routing: "+(total-failures)+"/"+total);
        if(failures>0)throw new AssertionError("Failures: "+failures);
    }
}
