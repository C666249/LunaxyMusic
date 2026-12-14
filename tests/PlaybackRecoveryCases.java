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
    static final List<String> variants=new ArrayList<>();
    static long fakeClock, retryWait;
    static int constructed;
    static long initWait, songWait;
    static final List<String> checked=new ArrayList<>();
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
    boolean isReady(){return !initFailed && !"cold-all".equals(mode) && !(("warm".equals(mode)||"slow-init".equals(mode)) && id.equals("juhe"));}
    String capabilitySummary(){return "";}
    boolean supportsPlatform(SourceVariant v) throws Exception {return supportsPlatform(v.source);}
    boolean supportsPlatform(String platform) throws Exception {
        return supportsPlatform(platform,14_000L);
    }
    boolean supportsPlatform(String platform,long waitMs)throws Exception{
        checked.add(id);
        if("cold-all".equals(mode))throw new java.util.concurrent.TimeoutException("script still loading");
        if(id.equals("juhe") && "slow-init".equals(mode)){
            initWait=waitMs;
            if(waitMs<14_000L)throw new java.util.concurrent.TimeoutException("starting");
        }
        if(initFailed) throw new Exception(initError());
        return true;
    }
    boolean supportsRoute(String p,String q){return true;}
    RuntimeResult musicUrl(SourceVariant v, Song song, String q) throws Exception {
        return musicUrl(v,song,q,34_000L);
    }
    RuntimeResult musicUrl(SourceVariant v, Song song, String q,long waitMs) throws Exception {
        calls.add(id+"|"+v.source+"|"+q);
        variants.add(id+"|"+v.key()+"|"+q);
        if ("check-budget".equals(mode)) songWait=waitMs;
        if("slow-stream".equals(mode) && id.equals("huibq")){
            songWait=waitMs;
            if(waitMs<25_000L)throw new java.util.concurrent.TimeoutException("stream wait");
        }
        int code=200;
        if(mode.startsWith("revisit-")){
            if(!id.equals("qdy"))throw new Exception("音质不支持");
            int n=Collections.frequency(variants,id+"|"+v.key()+"|"+q);
            code=mode.equals("revisit-404")?404:410;
            if(v.sourceId.equals("first")&&n>1){
                retryWait=waitMs;
                if(!mode.equals("revisit-dead"))code=206;
                if(mode.equals("revisit-late"))fakeClock=20_500_000_000L;
                if(mode.equals("revisit-inconclusive"))code=500;
            }else if(v.sourceId.equals("other")){
                if(mode.equals("revisit-success"))code=200;
                if(mode.equals("revisit-denied"))code=403;
                if(mode.equals("revisit-auth"))code=401;
                if(mode.equals("revisit-rate"))code=429;
                if(mode.equals("revisit-clock"))fakeClock=15_000_000_000L;
                if(mode.equals("revisit-expired"))fakeClock=19_999_000_000L;
                if(mode.equals("revisit-forbidden"))throw new Exception("HTTP 403 Forbidden");
            }
        }
        if(q.equals("320k")) switch(mode){
            case "diverse": case "backup-id":
                if(!id.equals("qdy"))throw new Exception("音质不支持");
                boolean match = mode.equals("diverse") ? v.sourceId.equals("other")
                        : v.sourceId.equals("second");
                code=match ? 200 : 410;
                break;
            case "invalid": throw new Exception("invalid musicUrl result");
            case "unsupported": throw new Exception("UNSUPPORTED wy/320k");
            case "404": case "410":
                if(!id.equals("qdy"))throw new Exception("音质不支持");
                code=Integer.parseInt(mode);
                break;
            case "stack": throw new Exception("Error: bad url\n   at parseResult (<anonymous>:429:18)");
            case "rate": throw new Exception("HTTP 429 Too Many Requests");
            case "forbidden": throw new Exception("HTTP 403 Forbidden");
            case "network": throw new Exception("UnknownHostException: unable to resolve host");
            case "blocked": throw new Exception("block ip");
            case "probe401": case "probe403":
                if(!id.equals("qdy"))throw new Exception("HTTP 403 Forbidden");
                code=Integer.parseInt(mode.substring(5));
                break;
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
        LxSourceRuntime.checked.clear();
        LxSourceRuntime.fakeClock=LxSourceRuntime.retryWait=0;
        LxSourceRuntime.variants.clear();
        LxSourceRuntime.initWait=LxSourceRuntime.songWait=0;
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

    static SourceVariant exact(String source,String id,String artist,long duration,boolean hq) throws Exception {
        var raw = new org.json.JSONObject().put("name","测试音轨").put("artist",artist).put("durationMs",duration);
        return new SourceVariant(source,id,true,hq,raw);
    }

    static void explore(String mode,boolean lowerFirst)throws Exception {
        LxSourceRuntime.mode=mode;
        Context c=new Context();
        Song song=new Song(ONE.title,ONE.artist,"","",ONE.durationMs,List.of(
                exact("wy","first",ONE.artist,ONE.durationMs,!lowerFirst),
                exact("wy","second",ONE.artist,ONE.durationMs,true),
                exact("wy","third",ONE.artist,ONE.durationMs,true),
                exact("kg","different-artist","其他歌手",ONE.durationMs,true),
                exact("tx","different-recording",ONE.artist,ONE.durationMs+30_000L,true),
                exact("kw","other",ONE.artist,ONE.durationMs,true)));
        new TrackRouteStore(c).markReady(song.key(),"wy","320k","qdy","QDY");
        Set<String> excluded=new HashSet<>();
        for (String source:SOURCES) if(!source.equals("qdy"))
            for(String cat:CATS)excluded.add(source+"|"+cat+"|320k");
        var result=new SourceCoordinator(c).resolve(song,new PlaybackTrace(),excluded);
        List<String> expected=new ArrayList<>();
        expected.add(lowerFirst?"qdy|wy:second|320k":"qdy|wy:first|320k");
        expected.add("qdy|kw:other|320k");
        if(mode.equals("backup-id"))expected.add("qdy|wy:second|320k");
        require(LxSourceRuntime.variants.equals(expected),"expected "+expected+" actual "+LxSourceRuntime.variants);
        require(result.variant.sourceId.equals(mode.equals("backup-id")?"second":"other"),
                "recording identity lost "+result.variant.key());
    }

    static void revisit(String kind,boolean expectedSuccess) throws Exception {
        Context c=new Context();
        List<SourceVariant> variants=new ArrayList<>();
        variants.add(exact("wy","first",ONE.artist,ONE.durationMs,true));
        if (kind.equals("order")){
            variants.add(exact("wy","second",ONE.artist,ONE.durationMs,true));
            variants.add(exact("wy","third",ONE.artist,ONE.durationMs,true));
            variants.add(exact("kg","spare",ONE.artist,ONE.durationMs,true));
        }
        variants.add(exact(kind.equals("backup")?"wy":"kw","other",ONE.artist,ONE.durationMs,true));
        Song song=new Song(ONE.title,ONE.artist,"","",ONE.durationMs,variants);
        new TrackRouteStore(c).markReady(song.key(),"wy","320k","qdy","QDY");
        Set<String> excluded=new HashSet<>();
        for(String id:SOURCES) if(!id.equals("qdy"))
            for(String cat:CATS)excluded.add(id+"|"+cat+"|320k");
        LxSourceRuntime.mode="revisit-"+kind;
        PlaybackTrace trace=new PlaybackTrace();
        AudioProviderHub hub=new AudioProviderHub(c,()->LxSourceRuntime.fakeClock);
        try {
            var result=hub.resolveMatrix(song,"320k",excluded,new HashSet<>(),trace);
            require(expectedSuccess,"stale answer won "+kind);
            require(result.variant.sourceId.equals(kind.equals("success")?"other":"first"),"wrong ID");
        } catch(ResolverFailure e) { require(!expectedSuccess,"missed recovery "+kind); }
        var expected=new ArrayList<>(List.of("qdy|wy:first|320k"));
        if(kind.equals("order"))expected.add("qdy|kg:spare|320k");
        expected.add(kind.equals("backup")?"qdy|wy:other|320k":"qdy|kw:other|320k");
        if(kind.equals("order"))expected.addAll(List.of("qdy|wy:second|320k","qdy|wy:third|320k"));
        if(List.of("404","410","clock","dead","late","order","inconclusive","backup").contains(kind))expected.add("qdy|wy:first|320k");
        require(LxSourceRuntime.variants.equals(expected),"expected "+expected+" got "+LxSourceRuntime.variants);
        if(expected.size()>=3) require(trace.text().contains("matrix-revisit"),"deferred operation not traceable");
        if(kind.equals("clock"))require(LxSourceRuntime.retryWait>0 && LxSourceRuntime.retryWait<=5000L,"over two-lane deadline");
        if(kind.equals("rate"))require(new SourceHealthStore(c).cooling("qdy","wy","320k"),"global cooldown lost");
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
        run("404/410 advances to alternate route without recreating runtime",()->{
            for(String code:List.of("404","410")){
                calls.clear();
                checkLower(code);
                require(Collections.frequency(calls,"qdy|wy|320k")==1,"same dead URL requested twice");
            }
        });
        run("already initialized LX outranks cold default on a new track",()->{
            LxSourceRuntime.mode="warm";
            Song s=new Song("tx","3","测试","歌手","","",120000);
            var r=new SourceCoordinator(new Context()).resolve(s,new PlaybackTrace(),Set.of());
            require("qdy".equals(r.providerId)&&LxSourceRuntime.checked.equals(List.of("qdy")),
                    "waiting on a cold script ahead of initialized route");
        });
        run("prior exact READY still stronger than a small initialization bonus",()->{
            LxSourceRuntime.mode="warm";
            Context c=new Context();
            Song s=new Song("tx","3","测试","歌手","","",120000);
            new TrackRouteStore(c).markReady(s.key(),"tx","320k","juhe","Juhe");
            var r=new SourceCoordinator(c).resolve(s,new PlaybackTrace(),Set.of());
            require(r.providerId.equals("juhe"),"lost actual READY affinity");
        });
        run("bounded startup defers the pending script without a global outage",()->{
            LxSourceRuntime.mode="slow-init";
            Context c=new Context();
            Song s=new Song("tx","3","测试","歌手","","",120000);
            new TrackRouteStore(c).markReady(s.key(),"tx","320k","juhe","Juhe");
            var r=new SourceCoordinator(c).resolve(s,new PlaybackTrace(),Set.of());
            require(LxSourceRuntime.initWait>0&&LxSourceRuntime.initWait<=4_000L,"unbounded initialization");
            require(r.providerId.equals("qdy")&&calls.size()==1,"no progress after slow initialization");
            var health=new SourceHealthStore(c);
            require(!health.cooling("juhe","tx","320k")&&health.fail("juhe","tx","320k")==0,"premature failure recorded");
        });
        run("bounded slow URL wait moves on while download scope keeps old budget",()->{
            LxSourceRuntime.mode="slow-stream";
            Context c=new Context();
            new TrackRouteStore(c).markReady(ONE.key(),"wy","320k","huibq","Huibq");
            var r=resolve(new SourceCoordinator(c));
            require(LxSourceRuntime.songWait>0&&LxSourceRuntime.songWait<=8_000L,"unbounded direct route");
            require(r.providerId.equals("qdy")&&calls.size()==2,"no continuation from slow route");
            var health=new SourceHealthStore(c);
            require(!health.cooling("huibq","wy","320k")&&health.fail("huibq","wy","320k")==0,
                    "local limit should not blacklist a slow route");
            var regular=new LxAudioProvider(c,new ResolverProvider("huibq","Huibq","","",102,false));
            regular.resolve(ONE.variant("wy"),ONE,"320k",new PlaybackTrace());
            require(LxSourceRuntime.songWait==34_000L,"download budget changed");
        });
        run("aggregate wait bounded without discarding fast candidate",()->{
            LxSourceRuntime.mode="check-budget";
            var r=resolve(new SourceCoordinator(new Context()));
            require(r.providerId.equals("qdy")&&LxSourceRuntime.songWait>0L&&LxSourceRuntime.songWait<=15_000L,"aggregate budget missing");
        });
        run("all scripts cold: defer without poisoning health and reuse after warming",()->{
            LxSourceRuntime.mode="cold-all";
            Context c=new Context(); SourceCoordinator sc=new SourceCoordinator(c);
            PlaybackTrace tr=new PlaybackTrace();
            try { sc.resolve(ONE,tr,Set.of()); throw new AssertionError("cold resolver was treated as playable"); }
            catch(ResolverFailure expected) { require(expected.getMessage().contains("等待"),"budget pause reported as outage"); }
            require(calls.isEmpty()&&tr.text().contains("matrix-defer"),"cold route should not request audio");
            SourceHealthStore health=new SourceHealthStore(c);
            for(String id:SOURCES) for(String q:List.of("320k","128k"))
                require(!health.cooling(id,"wy",q)&&health.fail(id,"wy",q)==0,"cold startup poisoned provider "+id);
            int previous=LxSourceRuntime.constructed;
            LxSourceRuntime.mode="ok";
            var result=resolve(sc);
            require(calls.size()==1&&result.quality.equals("320k")&&LxSourceRuntime.constructed==previous,
                    "subsequent play should reuse warmed runtimes immediately");
        });
        run("one supported ID per platform before duplicates; honor prior READY and exact gate",()->explore("diverse",false));
        run("a second exact ID can still win after alternate catalog misses",()->explore("backup-id",false));
        run("unsupported ID does not spend its platform's turn",()->explore("diverse",true));
        run("track URL miss does not teach a two-week global outage",()->{
            for(String code:List.of("404","410")){
                Context c=new Context();
                SourceCoordinator sc=new SourceCoordinator(c);
                SourceHealthStore h=new SourceHealthStore(c);
                LxSourceRuntime.mode=code;
                require(resolve(sc).quality.equals("128k"),"lower quality recovery failed");
                require(h.fail("qdy","wy","320k")==1 && h.lastFailAt("qdy","wy","320k")>0,
                        "candidate miss disappeared from diagnostics");
                require(h.peekLearningScore("qdy","wy","320k")==0f,"one missing track demoted other songs");
                LxSourceRuntime.mode="ok";
                var next=new SourceCoordinator(c).resolve(TWO,new PlaybackTrace(),Set.of());
                require(next.providerId.equals("qdy")&&next.quality.equals("320k"),"new track lost route");
            }
        });
        for(String kind:List.of("404","410","success","clock","expired","late","dead","denied","rate","forbidden","auth","order","inconclusive","backup"))
            run("deferred HTTP refresh: "+kind,()->revisit(kind,List.of("404","410","success","clock","order","backup").contains(kind)));
        for(int code:List.of(401,403,429,404,410))for(boolean cached:List.of(true,false))
            run("production Media3 failure "+code+" cached="+cached,()->{
                Context c=new Context();
                new PlayerFailureHost(c).verify(c,code,cached);
            });
        for(int code:List.of(401,403,429))run("Range probe sticky access denial "+code,()->{
            Context c=new Context();
            var h=new SourceHealthStore(c);
            LxSourceRuntime.mode="probe"+code;
            var sc=new SourceCoordinator(c);
            rejected(sc,ONE);
            require(h.cooling("qdy","wy","128k"),"probed restriction not retained");
            require(h.cooling("qdy","kw","128k")==(code==429),"incorrect Range probe scope");
            calls.clear();
            LxSourceRuntime.mode="ok";
            try { sc.resolve(TWO,new PlaybackTrace(),Set.of()); } catch(ResolverFailure ignored) {}
            require(calls.stream().noneMatch(z->z.startsWith("qdy|wy|")),"restricted provider reused");
        });
        System.out.println("Playback routing: "+(total-failures)+"/"+total);
        if(failures>0)throw new AssertionError("Failures: "+failures);
    }
}
