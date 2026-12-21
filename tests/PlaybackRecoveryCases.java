package com.xingyu.music.data;

import android.content.Context;
import com.xingyu.music.model.Song;
import com.xingyu.music.model.SourceVariant;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Only the LX engine, transport, directory search and Android storage are substitutes.
 * All routing, status classification, quality fallback, pin & cache reads are production. */
// Simulated catalog transport only: production enrichment, matching and storage.
class CatalogFixture {
    static final List<String> seen=Collections.synchronizedList(new ArrayList<>());
    static String active;
    static String response;
    static List<Song> hits;
    static List<Song> search(String service,String query,int limit) throws java.io.IOException {
        seen.add(service+":"+limit);
        if(!service.equals(active)) return List.of();
        if(response.equals("denial")) throw new java.io.IOException("HTTP 403 private-url-test-marker");
        if(!(response.equals("focused")?"测试音轨":"测试音轨 测试艺术家").equals(query)) throw new IllegalArgumentException("query drift");
        return hits.subList(0, Math.min(limit,hits.size()));
    }
}
class KuwoMusicApi {List<Song> search(String q,int n) throws java.io.IOException {return CatalogFixture.search("kw",q,n);}}
class KugouMusicApi {List<Song> search(String q,int n) throws java.io.IOException {return CatalogFixture.search("kg",q,n);}}
class NeteaseApi {List<Song> search(String q,int n) throws java.io.IOException {return CatalogFixture.search("wy",q,n);}}

class ResolverHttpDiagnostics {
    static int huibqHttpCodeSince(long ts){return 0;}
}

class LxSourceRuntime {
    static String mode;
    static final List<String> calls=new ArrayList<>();
    static final List<String> variants=new ArrayList<>();
    static long fakeClock, retryWait;
    static java.util.concurrent.CountDownLatch entered,interrupted,release;
    static List<String> requested;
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
        if(mode.startsWith("superseded-")){
            requested.add(v.sourceId);
            if(v.sourceId.equals("1") && requested.size()==1){
                entered.countDown();
                try{release.await(4,java.util.concurrent.TimeUnit.SECONDS);}
                catch(InterruptedException ignored){
                    interrupted.countDown();
                    release.await(4,java.util.concurrent.TimeUnit.SECONDS);
                }
                if(mode.equals("superseded-block"))throw new Exception("UnknownHostException: stale request");
            }
        }
        int code=200;
        if(mode.startsWith("notice-")){
            if(!id.equals("qdy"))throw new Exception("音质不支持");
            String detail=mode.substring(7);
            if(detail.equals("stack"))throw new Exception("Error: bad address at parser.js:429:1");
            if(detail.equals("blocked"))throw new Exception("block ip");
            code=detail.equals("mixed")?(v.source.equals("kw")?410:403):Integer.parseInt(detail.replace("probe",""));
        }
        if(mode.startsWith("distinct-")) {
            if(!id.equals("qdy"))throw new AssertionError("another provider requested");
            String kind=mode.substring(9);
            int n=Collections.frequency(variants,id+"|"+v.key()+"|"+q);
            switch(v.sourceId) {
               case "head":
                   if(n==1){code=410;fakeClock=6_500_000_000L;}
                   else{
                       retryWait=waitMs;
                       code=kind.equals("retry")||kind.equals("excluded")||kind.equals("wrong")||kind.equals("thin")?206:410;
                       fakeClock=19_300_000_000L;
                   }
                   break;
               case "other": code=404;fakeClock=12_900_000_000L;break;
               case "first-pass":code=kind.equals("fresh")?206:404;break;
               case "sibling":
                   if(waitMs<1_000L)throw new java.util.concurrent.TimeoutException("sibling starved");
                   code=switch(kind){case "401","403","429" -> Integer.parseInt(kind); case "retry" -> 404; default -> 206;};
                   fakeClock=16_350_000_000L;break;
               default:throw new AssertionError("unexpected alternate "+v.key());
            }
        }
        if(mode.startsWith("handoff-")) {
            if(!id.equals("qdy"))throw new Exception("音质不支持");
            if(v.sourceId.equals("missing") && q.equals("320k"))
                code=mode.endsWith("204")?204:mode.endsWith("205")?205:mode.equals("handoff-404")?404:410;
            else code=206;
        }
        if(mode.startsWith("slot-")){
            if(!id.equals("qdy"))throw new Exception("音质不支持");
            int n=Collections.frequency(variants,id+"|"+v.key()+"|"+q);
            switch(v.sourceId){
                case "anchor":
                    if(n==1)code=mode.equals("slot-missing")?404:410;
                    else {
                        retryWait=waitMs;
                        if(mode.equals("slot-slow"))throw new java.util.concurrent.TimeoutException("late refresh");
                        code=mode.equals("slot-gone")?410:206;
                    }
                    break;
                case "other":
                    fakeClock=8_000_000_000L;
                    if(mode.equals("slot-guard"))fakeClock=19_900_000_000L;
                    code=mode.matches("slot-(401|403|429)")?Integer.parseInt(mode.substring(5)):404;
                    break;
                case "spare": code=mode.equals("slot-spare")?200:404; break;
                case "second":
                    if(mode.equals("slot-order")||mode.equals("slot-priority")){
                        fakeClock=20_100_000_000L;
                        throw new java.util.concurrent.TimeoutException("remaining wait");
                    }
                    code=206;break;
                default: throw new AssertionError("unexpected variant: "+v.key());
            }
        }
        if(mode.startsWith("residual-")){
            if(!id.equals("qdy"))throw new AssertionError("unexpected provider");
            if(v.source.equals("wy")){
                if(q.equals("320k"))fakeClock=switch(mode){case "residual-full"->2_000_000_000L;case "residual-boundary"->5_000_000_000L;case "residual-near"->13_900_000_000L;default->18_700_000_000L;};
                code=404;
            } else if(q.equals("320k")){
                if(mode.equals("residual-401"))code=401;
                else if(mode.equals("residual-403"))code=403;
                else if(mode.equals("residual-429"))code=429;
                else {
                    songWait=waitMs;
                    if(!mode.equals("residual-early"))fakeClock+=waitMs*1_000_000L;
                    throw new java.util.concurrent.TimeoutException("URL wait limit");
                }
            } else code=206;
        }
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
            case "slow-header":
                if(!id.equals("qdy"))throw new Exception("音质不支持");
                code=999;break;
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
        CatalogFixture.seen.clear();CatalogFixture.active=CatalogFixture.response="";CatalogFixture.hits=List.of();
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
        require(calls.isEmpty()&&CatalogFixture.seen.isEmpty(),"network before proven cache");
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

    static SourceCoordinator.Resolution resolveImported(Context c,Song s) throws Exception {
        SourceCoordinator sc = new SourceCoordinator(c);
        try {return sc.resolve(s,new PlaybackTrace(),Set.of());} finally {sc.destroy();}
    }

    static Song hit(String source,String id,long delta,String rawArtist) throws Exception {
        long ms=ONE.durationMs+delta;
        return new Song(ONE.title,ONE.artist,"","",ms,List.of(exact(source,id,rawArtist,ms,true)));
    }

    static void catalogDiscovery(String source,String mode) throws Exception {
        Song anchor = new Song("tx","origin",ONE.title,ONE.artist,"","",ONE.durationMs);
        Context c=new Context();
        TrackVariantStore store=new TrackVariantStore(c);
        TrackVariantEnricher enricher=new TrackVariantEnricher(store);
        try{
            List<Song> found=new ArrayList<>();
            if(mode.equals("deep"))for(int i=0;i<16;i++)found.add(hit(source,"long"+i,30_000L,ONE.artist));
            if(mode.equals("raw"))found.add(hit(source,"wrong",0,"other artist"));
            if(mode.equals("rank"))found.add(hit(source,"far",11_000L,ONE.artist));
            if(mode.equals("foreign"))found.add(hit(source.equals("wy")?"kw":"wy","foreign",0,ONE.artist));
            if(mode.equals("pair"))found.add(hit(source,"A",0,ONE.artist));
            if(!mode.equals("empty")){
                found.add(hit(source,"A",0,ONE.artist));
                if(mode.equals("pair") || mode.equals("rank")){
                    found.add(hit(source,"B",3_000L,ONE.artist));
                    found.add(hit(source,"C",3_000L,ONE.artist));
                }
            }
            if(mode.equals("borderline"))found.add(hit(source,"low-confidence-backup",11_000L,ONE.artist));
            if(mode.equals("version")){
                var variant=new SourceVariant(source,"not-studio",true,true,
                        new org.json.JSONObject().put("name",ONE.title+" Live").put("artist",ONE.artist).put("durationMs",ONE.durationMs));
                found.add(0,new Song(ONE.title+" Live",ONE.artist,"","",ONE.durationMs,List.of(variant)));
            }
            CatalogFixture.active=source;CatalogFixture.response=mode;CatalogFixture.hits=found;
            PlaybackTrace trace = new PlaybackTrace();
            Song out=ExactTrackMatcher.sanitizeVariants(enricher.enrichIfNeeded(anchor,trace));
            List<String> keys=new ArrayList<>();
            for(SourceVariant v:out.variants())keys.add(v.key());
            List<String> expected=new ArrayList<>(List.of("tx:origin"));
            if(!mode.equals("empty") && !mode.equals("denial"))expected.add(source+":A");
            if(mode.equals("pair") || mode.equals("rank"))expected.add(source+":B");
            require(expected.equals(keys),"unsafe or missing native IDs "+keys);
            require(anchor.key().equals(out.key()),"anchor changed");
            require(CatalogFixture.seen.size()==3&&new HashSet<>(CatalogFixture.seen).size()==3,"duplicate metadata request");
            require(CatalogFixture.seen.stream().allMatch(v->Integer.parseInt(v.split(":")[1])<=20),"metadata scan exceeded app page size");
            if(mode.equals("denial"))require(trace.text().contains("目录查询失败")
                    && !trace.text().contains("private-url-test-marker"),"metadata denial trace unsafe");
            require(!store.shouldEnrich(anchor),"ignored eight-hour sidecar gate");
            require(ExactTrackMatcher.sanitizeVariants(store.enrich(anchor)).variants().size()==expected.size(),"identity persistence");
        }finally{enricher.destroy();}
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

    // Reproduce a route with a fresh successful playback, a 410 for the new
    // song, then multiple distinct valid IDs on another platform. Only ordering
    // and the budget change; all checks run on the production route scheduler.
    static void refreshSlot(String kind) throws Exception {
        Context c=new Context();
        List<SourceVariant> variants=new ArrayList<>();
        variants.add(exact("kw","anchor",ONE.artist,ONE.durationMs,true));
        variants.add(exact("wy","other",ONE.artist,ONE.durationMs,true));
        variants.add(exact("wy","second",ONE.artist,ONE.durationMs,true));
        variants.add(exact("wy","third",ONE.artist,ONE.durationMs,true));
        boolean three=List.of("order","spare").contains(kind);
        if(three)variants.add(exact("kg","spare",ONE.artist,ONE.durationMs,true));
        Song song=new Song(ONE.title,ONE.artist,"","",ONE.durationMs,variants);
        new TrackRouteStore(c).markReady(song.key(),"kw","320k","qdy","QDY");
        var health=new SourceHealthStore(c);
        if(!kind.equals("cold"))health.playbackSuccess("qdy","kw","320k",600);
        if(kind.equals("ancient")||kind.equals("future")){
            long old=kind.equals("ancient")?1L:System.currentTimeMillis()+60*60*1000L;
            c.getSharedPreferences("source_health_v8",0).edit().putLong("qdy|kw|320k.lastOk",old).apply();
        }
        Set<String> excluded=new HashSet<>();
        for(String id:SOURCES) if(!id.equals("qdy"))
            for(String cat:CATS)excluded.add(id+"|"+cat+"|320k");
        LxSourceRuntime.mode="slot-"+kind;
        var expected=new ArrayList<>(List.of("qdy|kw:anchor|320k","qdy|wy:other|320k"));
        if(three)expected.add("qdy|kg:spare|320k");
        if(List.of("order","priority","slow","gone").contains(kind))expected.add("qdy|kw:anchor|320k");
        boolean blocked=List.of("401","403","429","guard").contains(kind);
        if(List.of("cold","ancient","future","missing","slow","gone").contains(kind))expected.add("qdy|wy:second|320k");
        AudioProviderHub hub=new AudioProviderHub(c,()->LxSourceRuntime.fakeClock);
        try{
            var candidate=hub.resolveMatrix(song,"320k",excluded,new HashSet<>(),new PlaybackTrace());
            require(!blocked,"unverified or restricted candidate selected");
            require(expected.get(expected.size()-1).equals("qdy|"+candidate.variant.key()+"|320k"),"incorrect native id");
        }catch(ResolverFailure failure){require(blocked,"missed active record "+kind);}
        require(expected.equals(LxSourceRuntime.variants),"expected "+expected+" got "+LxSourceRuntime.variants);
        if(LxSourceRuntime.retryWait!=0)require(LxSourceRuntime.retryWait<=7000,"refresh consumed the whole budget");
    }

    static void residualWait(String kind) throws Exception {
        Context c=new Context();
        List<SourceVariant> variants=List.of(
            exact("wy","first",ONE.artist,ONE.durationMs,true),exact("kw","other",ONE.artist,ONE.durationMs,true));
        Song song=new Song(ONE.title,ONE.artist,"","",ONE.durationMs,variants);
        Set<String> excluded=new HashSet<>();
        for(String id:SOURCES)if(!id.equals("qdy"))for(String cat:CATS)for(String q:List.of("320k","128k"))
            excluded.add(id+"|"+cat+"|"+q);
        LxSourceRuntime.mode="residual-"+kind;
        var carry=new HashSet<String>();
        var hub=new AudioProviderHub(c,()->LxSourceRuntime.fakeClock);
        var trace=new PlaybackTrace();
        try{hub.resolveMatrix(song,"320k",excluded,carry,trace);throw new AssertionError("unexpected high candidate");}
        catch(ResolverFailure denied){/* lower attempt independently audited */}
        boolean retry=!Set.of("401","403","429").contains(kind);
        if(kind.equals("short")||kind.equals("near"))
            require(LxSourceRuntime.songWait==(kind.equals("short")?1300L:6100L),"budget not applied");
        if(kind.equals("full"))require(LxSourceRuntime.songWait==15_000L,"full wait missing");
        try{
            var candidate=hub.resolveMatrix(song,"128k",excluded,carry,trace);
            require(retry && "kw".equals(candidate.variant.source),"retried blocked route");
        }catch(ResolverFailure fail){require(!retry,"upper-tier deadline starved first chance at 128k");}
        require(Collections.frequency(calls,"qdy|kw|128k")== (retry?1:0),"wrong lower decision "+carry);
        if(retry) {
            var health=new SourceHealthStore(c);
            require(!health.cooling("qdy","kw","128k"),"timeout must not create a cooldown");
        }
    }

    static void overlappingSignals(String kind) throws Exception {
        Context c=new Context();
        var h1=new SourceHealthStore(c);
        var h2=new SourceHealthStore(c);
        int tier=kind.charAt(0)-'0';
        String route="qdy", platform="kw", quality="320k";
        switch(tier){
            case 1: h1.routeCooldown(route,platform,quality,"route",90_000L);break;
            case 2: h1.platformFailure(route,platform,"HTTP 403",300_000L);break;
            case 3: h1.globalFailure(route,"HTTP 429",1_200_000L);break;
            default: throw new AssertionError("invalid case");
        }
        long before=h1.cooldownRemaining(route,platform,quality);
        if(kind.endsWith("late")) h2.playbackSuccess(route,platform,quality,280L);
        else if(tier==3) h2.globalFailure(route,"Network",8000L);
        else if(tier==2) h2.platformFailure(route,platform,"Timeout",9000L);
        else if(kind.endsWith("record")) h2.routeFailure(route,platform,quality,"Other",20000L);
        else h2.routeCooldown(route,platform,quality,"shorter",8000L);
        require(h1.cooldownRemaining(route,platform,quality)>=before-3000L,"weakened active block "+kind);
        require(h2.cooling(route,platform,"128k")== (tier>=2),"wrong sibling quality");
        require(h2.cooling(route,"wy","128k")== (tier==3),"wrong sibling platform");
        require(!h2.cooling("flower",platform,quality),"unrelated provider blocked");
        if(kind.endsWith("late"))require(h2.ok(route,platform,quality)==1,"real READY observation lost");
    }

    // Like the clean-start trace: 6.5 s gone URL, 6.4 s alternative,
    // then only one more full slot. Try a *different exact ID* on that
    // recently proven platform before the optional stale-URL re-resolve.
    static void distinctFirst(String kind)throws Exception{
        Context context=new Context();
        LxSourceRuntime.mode="distinct-"+kind;
        boolean wrong=kind.equals("wrong");
        boolean blocked=List.of("401","403","429").contains(kind);
        boolean retry=List.of("retry","excluded","wrong","thin").contains(kind);
        Song target=ExactTrackMatcher.sanitizeVariants(new Song(ONE.title,ONE.artist,"","",ONE.durationMs,List.of(
                exact("kw","head",ONE.artist,ONE.durationMs,true),
                exact("kw","sibling",wrong?"其他艺人":ONE.artist,ONE.durationMs,!kind.equals("thin")),
                exact("wy","other",ONE.artist,ONE.durationMs,true),
                exact("kg","first-pass",ONE.artist,ONE.durationMs,true))));
        var h=new SourceHealthStore(context);
        h.playbackSuccess("qdy","kw","320k",600);
        Set<String> excluded=new HashSet<>();
        for(String id:SOURCES) if(!id.equals("qdy"))
            for(String cat:CATS)excluded.add(id+"|"+cat+"|320k");
        if(kind.equals("excluded"))excluded.add("qdy|kw|320k#sibling");
        var hub=new AudioProviderHub(context,()->LxSourceRuntime.fakeClock);
        try{
            var candidate=hub.resolveMatrix(target,"320k",excluded,new HashSet<>(),new PlaybackTrace());
            require(!blocked,"allowed denied ID");
            String expected=retry?"head":kind.equals("fresh")?"first-pass":"sibling";
            require(candidate.variant.sourceId.equals(expected),"wrong order "+candidate.variant.sourceId);
        }catch(ResolverFailure e){require(blocked,"missed sibling "+e);}
        finally{hub.destroy();}
        var order=new ArrayList<>(List.of("qdy|kw:head|320k","qdy|wy:other|320k","qdy|kg:first-pass|320k"));
        if(!List.of("excluded","wrong","thin","fresh").contains(kind))order.add("qdy|kw:sibling|320k");
        if(retry)order.add("qdy|kw:head|320k");
        require(LxSourceRuntime.variants.equals(order),"wrong sequence "+LxSourceRuntime.variants);
        if(kind.equals("retry"))require(LxSourceRuntime.retryWait>0&&LxSourceRuntime.retryWait<=3650L,"over-budget refresh");
        if(blocked)require(h.cooling("qdy","kw","128k"),"no access cooldown");
    }

    public static void main(String[] args){
        for(String kind:List.of("container","duration","transport","wrong-artist","http-401","http-403","http-429","http-410"))
            run("content rejection scope: "+kind,()->{Context c=new Context();new PlayerFailureHost(c).verifySibling(c,kind);});
        for(String service:List.of("wy","kg","kw"))
            for(String mode:List.of("deep","raw","pair","rank","foreign","empty","borderline","version","denial"))
                run("catalog "+service+" "+mode,()->catalogDiscovery(service,mode));

        for(String value:List.of("404","410","probe401","probe403","probe429","mixed","stack","blocked"))
            run("honest song failure: "+value,()->new SwitchHost().verifiedFailures(value));
        for(String kind:List.of("sibling","fresh","retry","401","403","429","excluded","wrong","thin"))
            run("distinct ID before a 410 refresh: "+kind,()->distinctFirst(kind));
        for(String value:List.of("late-full","late-short","superseded","zero","immediate-full","immediate-short"))
            run("renderer duration: "+value,()->new ReadyProofHost().verify(value));
        run("declared probe type is bounded and does not echo header values", ()->{
            require(AudioProviderHub.declaredType("Audio/MP3; identifier=secret").equals("audio"),"audio");
            require(AudioProviderHub.declaredType("text/html; charset=UTF-8").equals("html"),"html");
            require(AudioProviderHub.declaredType("application/json").equals("json"),"json");
            require(AudioProviderHub.declaredType("application/octet-stream").equals("binary"),"bytes");
            require(AudioProviderHub.declaredType("x/secret").equals("other"),"leaked header");
            require(AudioProviderHub.declaredType(null).equals("unknown"),"missing header");
        });
        for(String kind:List.of("1-late","2-late","3-late","1-short","1-record","2-short","3-short"))
            run("active cooldown: "+kind,()->overlappingSignals(kind));
        for(String kind:List.of("404","410","204","205","lower","cache","fallback","reset"))
            run("selection handoff: "+kind,()->new SwitchHost().rendererHandoff(kind));
        for(String mode: List.of("short","near","early","full","boundary","401","403","429"))
            run("residual wait: "+mode,()->residualWait(mode));
        for(String kind:List.of("block","pause","resume"))
            run("normal selection / no stale work: "+kind,()->new SwitchHost().verify(kind));
        run("first valid bind, not READY until player confirms",()->{
            Context c=new Context();
            SourceCoordinator sc=new SourceCoordinator(c);
            var r=resolve(sc);
            require(!r.fromCache && r.quality.equals("320k") && calls.size()==1,"first high quality");
            require(new PlaybackUrlStore(c).get("wy","1","320k")==null,"unconfirmed candidate cached");
            sc.markPlaybackSuccess(r,300);
            require(resolve(sc).fromCache&&calls.size()==1,"confirmed cache not reused");
        });
        run("slow response before headers does not capture renderer",()->checkLower("slow-header"));
        run("artist credit matching is whole-token, not substring",()->{
            require(ExactTrackMatcher.sameCredit("G.E.M.邓紫棋","邓紫棋"),"bilingual credit");
            require(ExactTrackMatcher.sameCredit("BAND","Band"),"case");
            require(!ExactTrackMatcher.sameCredit("G.E.M.邓紫棋 / 合唱者","邓紫棋"),"duet");
            require(!ExactTrackMatcher.sameCredit("模仿者邓紫棋","邓紫棋"),"substring");
            require(!ExactTrackMatcher.sameCredit("未知歌手","未知歌手"),"placeholder");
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
        for(String scenario:List.of("fresh","expired","future","denied","other-quality")){
            run("cold start prioritizes only fresh same-route confirmed playback: "+scenario,()->{
                Context c=new Context();
                Song s=new Song("tx","3","测试","歌手","","",120000);
                SourceHealthStore health=new SourceHealthStore(c);
                health.playbackSuccess("qdy","tx",scenario.equals("other-quality")?"128k":"320k",18000L);
                var prefs=c.getSharedPreferences("source_health_v8",Context.MODE_PRIVATE);
                prefs.edit().putFloat("qdy|tx|320k.learnScore",0f).apply();
                if(scenario.equals("future")||scenario.equals("expired"))
                    prefs.edit().putLong("qdy|tx|320k.lastOk",System.currentTimeMillis()+
                            (scenario.equals("future")?60_000L:-660_000L)).apply();
                if(scenario.equals("denied"))health.platformFailure("qdy","tx","HTTP 403",60_000L);
                var r=resolveImported(c,s);
                require(r.providerId.equals(scenario.equals("fresh")?"qdy":"juhe"),
                        "wrong cold-start priority "+r.providerId);
                if(scenario.equals("denied"))require(calls.stream().noneMatch(x->x.startsWith("qdy|tx|")),
                        "persisted READY bypassed access fence");
            });
        }
        run("stale wrong-artist overlay does not hide fresh same-recording catalog candidate",()->{
            Song anchor=new Song("tx","original",ONE.title,ONE.artist,"","",ONE.durationMs);
            Context c=new Context();
            TrackVariantStore store=new TrackVariantStore(c);
            List<SourceVariant> v=new ArrayList<>(anchor.variants());
            v.add(hit("kw","known-kw",0,anchor.artist).variant("kw"));
            v.add(hit("wy","known-wy",0,anchor.artist).variant("wy"));
            v.add(hit("kg","bad-kg",0,"different singer").variant("kg"));
            store.remember(new Song(anchor.title,anchor.artist,anchor.album,anchor.coverUrl,anchor.durationMs,v));
            require(store.enrich(anchor).variant("kg")!=null,"stale-data fixture did not load");
            CatalogFixture.active="kg";CatalogFixture.hits=List.of(hit("kg","right-kg",0,anchor.artist));
            TrackVariantEnricher e=new TrackVariantEnricher(store);
            try {
                Song actual=e.enrichIfNeeded(anchor,new PlaybackTrace());
                require(actual.variant("kg")!=null && "right-kg".equals(actual.variant("kg").sourceId),
                        "selected stale or missed exact id");
                require(CatalogFixture.seen.equals(List.of("kg:20")),"unexpected metadata calls "+CatalogFixture.seen);
            } finally {e.destroy();}
        });
        run("same title and singer cannot pool album-only alternate versions",()->{
            Song studio=new Song("tx","a",ONE.title,ONE.artist,"首张专辑","",210000);
            Song concert=new Song("wy","b",ONE.title,ONE.artist,"线上演唱会LIVE全纪录","",209000);
            Song remake=new Song("kw","c",ONE.title,ONE.artist,"2021 全新录音专辑","",211000);
            Song named=new Song("kg","d",ONE.title,ONE.artist,"首张专辑（"+ONE.artist+"版）","",210000);
            for(Song alt:List.of(concert,remake,named)){
                require(!ExactTrackMatcher.isExact(studio,alt),"edition leaked");
                require(!ExactTrackMatcher.identityKey(studio).equals(ExactTrackMatcher.identityKey(alt)),"shared overlay");
            }
            var list=SearchRanker.mergeAndRank(ONE.title+" "+ONE.artist,
                    Map.of("wy",List.of(concert),"kw",List.of(remake),"tx",List.of(studio),"kg",List.of(named)),10);
            require(list.size()==4 && list.get(0)==studio,"edition suppressed original");
            require(!ExactTrackMatcher.alternateRelease(new Song("tx","x",ONE.title,ONE.artist,"2021 录音室专辑","",210000)),"studio mistaken for remake");
        });
        run("title index finds strongly verified sibling without changing identity",()->{
            Song anchor=new Song("tx","original",ONE.title,ONE.artist,"Album","",ONE.durationMs)
                    .withVariant(hit("kw","known",0,ONE.artist));
            CatalogFixture.active="kw";CatalogFixture.response="focused";
            CatalogFixture.hits=List.of(hit("kw","wrong",0,"different"),hit("kw","known",0,ONE.artist),
                    hit("kw","second",0,ONE.artist),hit("kw","third",0,ONE.artist));
            var enricher=new TrackVariantEnricher(new TrackVariantStore(new Context()));
            try {
                Song result=enricher.enrichIfNeeded(anchor,new PlaybackTrace());
                require(result.variants().size()==3 && result.variants().get(2).sourceId.equals("second")
                        && result.key().equals(anchor.key()),"unsafe sibling merge");
                require(Collections.frequency(CatalogFixture.seen,"kw:20")==1,"duplicate title lookup");
            } finally {enricher.destroy();CatalogFixture.response=""; }
        });
        run("well described single-platform tracks can discover exact metadata without substituting recording",()->{
            var store=new TrackVariantStore(new Context());
            var enricher=new TrackVariantEnricher(store);
            try {
                List<Song> unsafe=List.of(
                        new Song("wy","thin",ONE.title,ONE.artist,"","",ONE.durationMs),
                        new Song("wy","alternate",ONE.title,ONE.artist,"线上演唱会LIVE全纪录","",ONE.durationMs),
                        new Song("wy","already",ONE.title,ONE.artist,"Album","",ONE.durationMs)
                                .withVariant(hit("kw","existing",0,ONE.artist)));
                for(Song s:unsafe)require(!enricher.shouldDiscoverForPlayback(s),"unnecessary metadata expansion "+s.sourceId);
                Song anchor=new Song("wy","original",ONE.title,ONE.artist,"Album","",ONE.durationMs);
                require(enricher.shouldDiscoverForPlayback(anchor),"single-platform original not eligible");
                CatalogFixture.active="kw";CatalogFixture.response="focused";
                CatalogFixture.hits=List.of(hit("kw","wrong-artist",0,"different singer"),
                        hit("kw","wrong-duration",30_000L,ONE.artist),hit("kw","same-recording",0,ONE.artist));
                var result=ExactTrackMatcher.sanitizeVariants(enricher.enrichIfNeeded(anchor,new PlaybackTrace()));
                require(result.key().equals(anchor.key()) && "original".equals(result.sourceId)
                        && result.variants().size()==2 && result.variant("kw").sourceId.equals("same-recording"),
                        "metadata discovery changed recording or used unverified metadata");
                require(Collections.frequency(CatalogFixture.seen,"kw:20")==1
                        && Collections.frequency(CatalogFixture.seen,"kg:20")==1 && CatalogFixture.seen.size()==2,
                        "single-platform metadata requests exceeded bounded catalogs");
                require(!enricher.shouldDiscoverForPlayback(anchor),"sidecar limit not respected");
            }finally{enricher.destroy();}
        });
        run("hash-only catalog cache keys are isolated and persistent",()->{
            String h="0123456789ABCDEF0123456789ABCDEF";
            var raw=new org.json.JSONObject().put("hash",h).put("audioId","0");
            var a=new SourceVariant("kg","0",true,true,raw);
            var b=new SourceVariant("kg","0",true,true,raw.put("hash",h.replace('A','F')));
            require(!a.key().equals(b.key())&&!a.sourceId.equals("0")&&a.key().equals(
                    SourceVariant.fromJson(a.toJson()).key()),"kg alias");
            require(new SourceVariant("kg","527",true,true,raw).sourceId.equals("527"),"native id replaced");
        });
        run("cancelled-before-start catalog discovery does not use its 8h slot",()->{
            Context c=new Context();
            Song s=new Song("tx","3","测试","歌手","","",120000);
            TrackVariantStore store=new TrackVariantStore(c);
            TrackVariantEnricher e=new TrackVariantEnricher(store);
            try{
                Thread.currentThread().interrupt();
                e.enrichIfNeeded(s,new PlaybackTrace());
                require(Thread.currentThread().isInterrupted(),"interrupt consumed");
                require(CatalogFixture.seen.isEmpty() && store.shouldEnrich(s),
                        "pre-cancelled request used discovery budget");
            } finally {Thread.interrupted();e.destroy();}
        });
        run("already initialized LX outranks cold default on a new track",()->{
            LxSourceRuntime.mode="warm";
            Song s=new Song("tx","3","测试","歌手","","",120000);
            var r=resolveImported(new Context(),s);
            require("qdy".equals(r.providerId)&&LxSourceRuntime.checked.equals(List.of("qdy")),
                    "waiting on a cold script ahead of initialized route");
        });
        run("prior exact READY still stronger than a small initialization bonus",()->{
            LxSourceRuntime.mode="warm";
            Context c=new Context();
            Song s=new Song("tx","3","测试","歌手","","",120000);
            new TrackRouteStore(c).markReady(s.key(),"tx","320k","juhe","Juhe");
            var r=resolveImported(c,s);
            require(r.providerId.equals("juhe"),"lost actual READY affinity");
        });
        run("bounded startup defers the pending script without a global outage",()->{
            LxSourceRuntime.mode="slow-init";
            Context c=new Context();
            Song s=new Song("tx","3","测试","歌手","","",120000);
            new TrackRouteStore(c).markReady(s.key(),"tx","320k","juhe","Juhe");
            var r=resolveImported(c,s);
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
        for(String mode:List.of("priority","order","spare","cold","ancient","future","missing","slow","gone","guard","401","403","429"))
            run("deferred refresh slot: "+mode,()->refreshSlot(mode));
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
