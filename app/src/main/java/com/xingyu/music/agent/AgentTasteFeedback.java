package com.xingyu.music.agent;

import android.content.Context;
import android.content.SharedPreferences;
import com.xingyu.music.data.MusicStyleEvidence;
import com.xingyu.music.model.Song;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Explicit local feedback, separate from library mutations, inferred listening
 * behaviour and model memory. No model tool accepts or creates these rules.
 * One-shot rules belong to the open conversation, not a process-wide singleton.
 */
public final class AgentTasteFeedback {
    public enum Action { MORE, HIDE_TRACK, MUTE }
    public enum Scope { NEXT, NIGHT, ALWAYS }
    public record Item(String title, String artist, String style) {
        public String basis(){return style.isEmpty()?"歌手 "+artist:style+" 分类";}
        private String identity(){return clean(title)+"\n"+clean(artist);}
    }
    public record Rule(String id, Item seed, Action action, Scope scope, long end) {
        public String label(){
            return switch(action) {
                case MORE -> "优先"+seed.basis()+(seed.style.isEmpty()?"":" · "+seed.artist);
                case HIDE_TRACK -> "少推《"+seed.title+"》 · "+seed.artist;
                case MUTE -> "避开"+seed.basis();
            };
        }
        private String target() {
            return action==Action.MUTE&&!seed.style.isEmpty()?"style:"+seed.style:
                    action==Action.MUTE?"artist:"+clean(seed.artist):"song:"+seed.identity();
        }
    }
    /** Empty items + filtered=true is intentional: the user can lift a mute
     * without having to obtain another recommendation first. */
    public record Offer(List<Item> items, boolean filtered) {}

    private static final String KEY="active_rules_v1";
    private static final int MAX_RULES=48;
    private final SharedPreferences prefs;
    private final Clock clock;
    private final List<Rule> once=new ArrayList<>();
    AgentTasteFeedback(Context context){this(context,Clock.systemDefaultZone());}
    AgentTasteFeedback(Context context,Clock clock){
        this.clock=clock;
        prefs=context.getSharedPreferences("lunaxy_agent_feedback_v162",Context.MODE_PRIVATE);
    }

    private static String clean(String s) {
        return Normalizer.normalize(s,Normalizer.Form.NFKC).trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);
    }
    private static boolean usable(Item s){
        return s!=null&&s.title!=null&&s.artist!=null&&s.style!=null&&s.title.length()<=256&&s.artist.length()<=256
                &&!s.title.trim().isEmpty()&&!s.artist.trim().isEmpty()&&!"未知歌曲".equals(s.title)&&!"未知歌手".equals(s.artist)
                &&s.style.equals(MusicStyleEvidence.exactTag(s.style))
                &&!(s.title+s.artist).matches("(?s).*\\p{Cntrl}.*");
    }
    private long nextDawn(){
        ZonedDateTime now=ZonedDateTime.now(clock),dawn=now.with(LocalTime.of(6,0));
        return (now.isBefore(dawn)?dawn:dawn.plusDays(1)).toInstant().toEpochMilli();
    }
    private List<Rule> load() throws Exception {
        JSONArray stored=new JSONArray(prefs.getString(KEY,"[]"));
        List<Rule> all=new ArrayList<>(once);
        for(int i=0;i<stored.length();i++){
            JSONObject row=stored.getJSONObject(i);
            Item seed=new Item(row.getString("title"),row.getString("artist"),row.getString("style"));
            Rule r=new Rule(row.getString("id"),seed,Action.valueOf(row.getString("action")),
                    Scope.valueOf(row.getString("scope")),row.getLong("end"));
            if(!usable(seed)||r.scope==Scope.NEXT||r.id.isEmpty())throw new IllegalStateException("推荐偏好存储异常");
            if(r.scope==Scope.ALWAYS||r.end>clock.millis())all.add(r);
        }
        return all;
    }

    /** Call from the serial editor; re-check the current version on every edit. */
    public synchronized List<Rule> rules() throws Exception {return Collections.unmodifiableList(load());}
    public synchronized Rule add(Item item, Action action, Scope scope) throws Exception {
        return edit(null,item,action,scope);
    }
    public synchronized Rule change(Rule old, Scope scope) throws Exception {
        return edit(old,old.seed,old.action,scope);
    }
    public synchronized void remove(Rule old) throws Exception {edit(old,null,null,null);}
    private Rule edit(Rule old,Item item,Action action,Scope scope) throws Exception {
        List<Rule> next=load();
        if(old!=null&&!next.remove(old))throw new IllegalStateException("偏好已更新或过期，请重新查看");
        Rule fresh=null;
        if(item!=null) {
            if(!usable(item)||action==null||scope==null)throw new IllegalArgumentException("缺少可核对的歌曲");
            Rule replacement=new Rule(UUID.randomUUID().toString(),item,action,scope,scope==Scope.NIGHT?nextDawn():0);
            // An ephemeral request must never silently replace a saved rule.
            // Hard exclusions win over boosts in different scopes.
            next.removeIf(r->r.scope==scope&&r.target().equals(replacement.target()));
            next.add(0,replacement); fresh=replacement;
        }
        if(next.size()>MAX_RULES)throw new IllegalStateException("请先移除不再需要的偏好");
        if(old!=null&&old.scope!=Scope.NEXT||fresh!=null&&fresh.scope!=Scope.NEXT) {
            JSONArray rows=new JSONArray();
            for(Rule r:next)if(r.scope!=Scope.NEXT){
                rows.put(new JSONObject().put("id",r.id).put("title",r.seed.title).put("artist",r.seed.artist)
                        .put("style",r.seed.style).put("action",r.action.name()).put("scope",r.scope.name()).put("end",r.end));
            }
            String value=rows.toString(),prior=prefs.getString(KEY,"[]");
            if(!prefs.edit().putString(KEY,value).commit()||!value.equals(prefs.getString(KEY,""))){
                // Android can publish a failed commit to memory before returning false.
                prefs.edit().putString(KEY,prior).commit();
                throw new IllegalStateException("本机保存未核验，请稍后重试");
            }
        }
        once.clear();
        for(Rule r:next)if(r.scope==Scope.NEXT)once.add(r);
        return fresh;
    }
    synchronized void leaveSession(){once.clear();}
    synchronized Pass begin() throws Exception {return new Pass(load());}

    /** One read snapshot for primary, category and fallback reads in a goal.
     * Never let a late result consume a rule edited since dispatch. */
    final class Pass {
        private final List<Rule> rules;
        private boolean observed,filtered;
        private final java.util.Set<String> blockedStyles=new java.util.HashSet<>();
        private final java.util.Map<String,Item> items=new java.util.LinkedHashMap<>();
        Pass(List<Rule> rules){this.rules=rules;}

        int pool(int limit){return rules.isEmpty()?limit:Math.min(20,limit+6);}
        String hint(){
            for(Rule r:rules)if(r.action==Action.MORE&&!r.seed.style.isEmpty()&&!muted(r.seed.style))return r.seed.style;
            return "";
        }
        boolean muted(String style){
            String tag=MusicStyleEvidence.exactTag(style);
            if(!tag.isEmpty())for(Rule r:rules)if(r.action==Action.MUTE&&r.seed.style.equals(tag))return true;
            return false;
        }
        void blockedCategory(String style){filtered=true;blockedStyles.add(MusicStyleEvidence.exactTag(style));}
        boolean filtered(){return filtered;}

        /** Never promote a search keyword, song title or inferred listening habit to a genre tag. */
        private Item seed(String title,String artist,String album,String requested){
            String tag=MusicStyleEvidence.exactTag(requested);
            return new Item(title,artist,tag.isEmpty()?MusicStyleEvidence.exactTag(album):tag);
        }
        private int score(Item candidate) {
            int best=0;
            for(Rule r:rules){
                boolean sameArtist=clean(candidate.artist).equals(clean(r.seed.artist));
                boolean sameTrack=sameArtist&&clean(candidate.title).equals(clean(r.seed.title));
                boolean sameStyle=!r.seed.style.isEmpty()&&candidate.style.equals(r.seed.style);
                if(r.action==Action.HIDE_TRACK&&sameTrack)return -1;
                if(r.action==Action.MUTE&&(sameTrack||sameStyle||r.seed.style.isEmpty()&&sameArtist))return -1;
                if(r.action==Action.MORE){
                    // The seed itself isn't "more". Prefer a different recording,
                    // with the same artist first, then a verified matching category.
                    if(sameTrack){
                        if(r.scope==Scope.NEXT)return -1;
                        continue; // A lasting boost must not permanently suppress its own seed.
                    }
                    if(sameArtist||sameStyle)best=Math.max(best,(r.scope==Scope.NEXT?4:0)+(sameArtist?2:1));
                }
            }
            return best;
        }
        List<Song> rank(List<Song> source,String style,int limit) {
            if(source==null||source.isEmpty())return Collections.emptyList();
            List<Song> kept=new ArrayList<>();
            java.util.Map<Song,Integer> scores=new java.util.IdentityHashMap<>();
            for(Song song:source)if(song!=null){
                observed=true;
                int rank=rules.isEmpty()?0:score(seed(song.title,song.artist,song.album,style));
                if(rank<0){filtered=true;continue;}
                kept.add(song);scores.put(song,rank);
            }
            if(!rules.isEmpty())kept.sort((a,b)->Integer.compare(scores.get(b),scores.get(a)));
            return kept.subList(0,Math.min(kept.size(),limit));
        }

        /** A candidate on a card can only come from a verified registry row.
         * Hidden search results and free-form assistant text are not seeds. */
        void remember(JSONArray rows,String style){
            if(rows==null)return;
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                if(row==null)continue;
                String ref=row.optString("song_ref","");
                Item item=seed(row.optString("title",""),row.optString("artist",""),row.optString("album",""),style);
                if(!ref.isEmpty()&&!row.optString("key","").isEmpty()&&usable(item))items.put(ref,item);
            }
        }
        void fallback(JSONObject result, String style) throws Exception {
            JSONArray rows=result.optJSONArray("tracks");
            if(rows==null||!result.optBoolean("verified")||!result.optBoolean("success"))return;
            JSONArray out=new JSONArray();
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);
                observed=true;
                Item item=seed(row.optString("title",""),row.optString("artist",""),row.optString("album",""),"");
                if(muted(style)||score(item)<0){filtered=true;continue;}
                out.put(row);
            }
            result.put("tracks",out);remember(out,"");
        }
        Offer finish(JSONArray displayed) {
            if(!observed&&!filtered)return null;
            synchronized(AgentTasteFeedback.this){
                // An empty/unavailable catalog isn't a recommendation. A category blocked
                // before requesting rows spends only its own explicit one-shot mute.
                if(observed)once.removeAll(rules);
                else once.removeIf(r->r.action==Action.MUTE&&blockedStyles.contains(r.seed.style)&&rules.contains(r));
            }
            List<Item> shown=new ArrayList<>();
            if(displayed!=null)for(int i=0;i<displayed.length();i++){
                JSONObject row=displayed.optJSONObject(i);
                if(row==null)return null;
                Item item=items.get(row.optString("song_ref",""));
                if(item==null||!item.title.equals(row.optString("title"))||!item.artist.equals(row.optString("artist")))return null;
                shown.add(item);
            }
            return shown.isEmpty()&&!filtered?null:new Offer(Collections.unmodifiableList(shown),filtered);
        }
    }
}
