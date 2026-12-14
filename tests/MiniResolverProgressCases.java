package com.xingyu.music.data;

import com.xingyu.music.model.PlaybackResolverProgress;
import com.xingyu.music.model.PlaybackResolverProgress.Phase;
import java.util.ArrayList;
import java.util.List;

/** Production stage reducer and observer, independent of animations and live providers. */
public final class MiniResolverProgressCases {
    private static int cases;
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static PlaybackResolverProgress online(long at) {
        var p=new PlaybackResolverProgress();
        p.reset(at);p.lookup(at,false);return p;
    }
    private static void prove(PlaybackResolverProgress p,String media) {
        long sel=p.state().selection();
        check(!p.sample(sel,media,true,true,true,0,1300),"first frame reported a check");
        check(!p.sample(sel,media,true,true,true,0,1500),"stationary player reported success");
        check(!p.sample(sel,media,true,true,true,95,1590),"less than the required advance");
        check(p.sample(sel,media,true,true,true,226,1726),"real movement was not observed");
        check(p.state().phase()==Phase.PLAYED,"wrong terminal state");
        check(!p.sample(sel,media,true,true,true,325,1826),"success replayed");
    }

    public static void main(String[] args) {
        var idle=new PlaybackResolverProgress();
        check(idle.state().phase()==Phase.IDLE,"local / no lookup");
        check(!idle.sample(0,"local",true,true,true,600,2000),"offline faked online result");
        cases++;

        var p=online(1000L);long sel=p.state().selection();
        check(p.state().phase()==Phase.FINDING,"look up stage");
        check(p.route(sel,Phase.SWITCHING,1060),"actual next route");
        check(p.route(sel,Phase.VERIFYING,1100),"actual probe");
        check(!p.sample(sel,"unprepared",true,true,true,200,1300),"probe or URL faked real player");
        p.prepare(sel,"media-a",1250);
        check(!p.sample(sel,"old-media",true,true,true,2000,1290),"wrong player item");
        check(!p.sample(sel,"media-a",false,true,true,100,1290),"buffering counted");
        check(!p.sample(sel,"media-a",true,true,false,200,1290),"unverified route counted");
        prove(p,"media-a");
        cases++;

        p=online(1000L);sel=p.state().selection();p.prepare(sel,"first",1200);
        p.sample(sel,"first",true,true,true,50,1300);
        p.invalidatePlayhead();
        check(!p.sample(sel,"first",true,true,true,41_000,1340),"seek counted as natural advance");
        check(!p.sample(sel,"first",true,true,true,55_000,1360),"unannounced discontinuity counted");
        check(p.sample(sel,"first",true,true,true,55_180,1540),"play did not recover after seek");
        cases++;

        p=online(1000L);sel=p.state().selection();p.prepare(sel,"first",1100);
        p.sample(sel,"first",true,true,true,109,1200);
        p.sample(sel,"first",true,false,true,109,1330);
        check(!p.sample(sel,"first",true,true,true,329,1510),"old pre-pause proof accepted");
        check(p.sample(sel,"first",true,true,true,524,1706),"post-pause progress lost");
        cases++;

        p=online(1000L);sel=p.state().selection();p.prepare(sel,"slow",1100);
        p.sample(sel,"slow",true,true,true,100,1250);
        p.lookup(1300,true);
        check(p.state().phase()==Phase.SWITCHING&&p.state().startedAtMs()==1000,"fallback flickered as new track");
        p.prepare(sel,"next-route",1390);
        check(!p.sample(sel,"slow",true,true,true,500,1650),"old fallback candidate proved new route");
        check(!p.sample(sel,"next-route",true,true,true,100,1690),"no baseline after fallback");
        check(p.sample(sel,"next-route",true,true,true,269,1859),"next route not observed");
        cases++;

        p=online(1000L);sel=p.state().selection();p.prepare(sel,"obsolete",1125);
        p.reset(1200);p.lookup(1201,false);long next=p.state().selection();
        check(next!=sel,"selection token repeated");
        p.prepare(next,"actual",1290);
        check(!p.route(sel,Phase.SWITCHING,1380),"obsolete route reached new selection");
        p.fail(sel,1380);
        check(!p.sample(sel,"obsolete",true,true,true,6_000,1380),"old play allowed");
        check(p.state().phase()==Phase.VERIFYING,"stale failure replaced current selection");
        p.fail(next,1400);
        check(p.state().phase()==Phase.FAILED,"terminal failure lost");
        check(!p.sample(next,"actual",true,true,true,1000,2150),"terminal failure became success");
        cases++;

        var emitted=new ArrayList<ResolutionAttempt.RouteStage>();
        var attempt=new ResolutionAttempt((src,event)->emitted.add(event));
        attempt.routeRequested("providerA|kw|320#aa");
        attempt.checkingCandidate();attempt.checkingCandidate();attempt.routeRequested("providerA|kw|320#aa");
        attempt.routeRequested("providerA|wy|320#bb");
        attempt.checkingCandidate();
        attempt.cancel();
        attempt.routeRequested("providerB|tx|320#cc");
        attempt.checkingCandidate();
        check(emitted.equals(List.of(ResolutionAttempt.RouteStage.VERIFYING,ResolutionAttempt.RouteStage.SWITCHING,
                ResolutionAttempt.RouteStage.VERIFYING)), "duplicates, wrong route switching, or cancelled events");
        cases++;

        check(PlaybackResolverProgress.REVEAL_DELAY_MS>=280&&PlaybackResolverProgress.FAILURE_HOLD_MS>
                PlaybackResolverProgress.SUCCESS_HOLD_MS,"mini timing contract");
        cases++;
        System.out.println("Mini-player progress core: "+cases+"/"+cases+" verified scenarios");
    }
}
