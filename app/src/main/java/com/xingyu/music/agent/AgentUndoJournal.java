package com.xingyu.music.agent;

import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * One reversible native edit + durable bounded action history, not a playback session backup.
 * Before/after digests cover track identity, recording, order and playlist generation. Only
 * removed Song objects need serialization. Neither model-supplied IDs nor prose are undo data.
 */
final class AgentUndoJournal {
    private static final String LAST = "music_edit_v152", PENDING = "music_edit_inflight_v152";
    private final AgentEnvironment env;
    private final AgentLocalState local;
    private static final Object WRITE_LOCK = new Object();

    AgentUndoJournal(AgentEnvironment env, AgentLocalState local) { this.env=env; this.local=local; }

    /** One existing queue API call per delta. Inverse replay never calls playQueue or playAt. */
    private static final class Delta {
        final String op;
        final int from, to;
        final Song song;
        Delta(String op,int from,int to,Song song){this.op=op;this.from=from;this.to=to;this.song=song;}
        void apply(AgentEnvironment env) {
            switch (op) {
                case "move" -> env.agentQueueMove(from,to);
                case "remove" -> env.agentQueueRemove(from);
                case "insert" -> env.agentQueueInsertAt(Collections.singletonList(song),to);
                default -> throw new IllegalArgumentException("无效队列操作");
            }
        }
        JSONObject inverse() throws Exception {
            JSONObject out=new JSONObject();
            return switch(op) {
                case "move" -> out.put("op","move").put("from",to).put("to",from);
                case "remove" -> out.put("op","insert").put("to",from).put("song",song.toJson());
                case "insert" -> out.put("op","remove").put("from",to);
                default -> throw new IllegalArgumentException("无效队列操作");
            };
        }
    }

    static final class Plan {
        final String tool;
        final ImportedPlaylist list;
        final List<Song> before, after;
        final List<Delta> queueDeltas = new ArrayList<>();
        final int initialIndex;
        String targetName, undoOf="";
        List<Song> selected=Collections.emptyList();
        JSONObject receipt = new JSONObject();
        int active,requiredPlayMode=-1;
        String confirmationKey="";
        java.util.function.BooleanSupplier currentChoice;
        final String id=UUID.randomUUID().toString();
        Plan(String name,List<Song> songs,int cursor,ImportedPlaylist playlist) {
            tool=name; list=playlist; initialIndex=active=cursor;
            before=new ArrayList<>(songs); after=new ArrayList<>(songs);
            targetName=list==null?"":list.name;
        }
        void remove(int index) {
            require(index>=0 && index<after.size(),"歌曲序号无效");
            require(index!=active,"不能移除正在播放的歌曲，请先切歌");
            queueDeltas.add(new Delta("remove",index,-1,after.remove(index)));
            if(index<active)active--;
        }
        void insert(int to,Song song) {
            require(to>=0&&to<=after.size()&&song!=null,"插入位置或歌曲无效");
            require(!after.isEmpty(),"队列为空，插入会自动播放，请先明确开始播放");
            require(indexOf(after,song.key())<0,"队列已有该歌曲");
            queueDeltas.add(new Delta("insert",-1,to,song));
            after.add(to,song); if(to<=active)active++;
        }
        void move(int from,int to) {
            require(from>=0&&to>=0&&from<after.size()&&to<after.size(),"移动位置超出当前队列");
            if(from==to)return;
            queueDeltas.add(new Delta("move",from,to,null));
            after.add(to,after.remove(from));
            if(active==from) active=to;
            else if(from<active && to>=active)active--;
            else if(from>active && to<=active)active++;
        }
        /** Slot is relative to the old snapshot; upcoming is relative to the resulting queue.
         * Locate an invariant next neighbour, then insert in reverse before that neighbour.
         * Moving an existing item earlier in the queue must not shift the requested Nth slot. */
        void place(List<Song> items,int slot,int upcoming) {
            require(!before.isEmpty()&&initialIndex>=0&&initialIndex<before.size(),"队列为空或未找到当前歌曲，请先明确开始播放");
            require(!items.isEmpty(),"没有可插入歌曲");
            Set<String> selectedKeys=new HashSet<>();
            for(Song song:items){
                require(selectedKeys.add(song.key()),"目标歌曲重复，请确认");
                require(indexOf(before,song.key())!=initialIndex,"不能把正在播放的歌曲加到待播位置");
            }
            List<Integer> keep=new ArrayList<>();
            int afterSlot=0;
            for(int i=0;i<before.size();i++)if(!selectedKeys.contains(before.get(i).key())){
                keep.add(i);
                if(i<slot)afterSlot++;
            }
            if(upcoming>0)afterSlot=AgentQueuePlacement.upcoming(upcoming,keep.indexOf(initialIndex),keep.size());
            int at = afterSlot==keep.size()?before.size():keep.get(afterSlot);
            for(int i=items.size()-1;i>=0;i--) {
                Song song=items.get(i);
                int from=indexOf(after,song.key());
                if(from<0) insert(at,song);
                else { if(from<at)at--; move(from,at); }
            }
            selected=items;
        }
        String digest(boolean target) throws Exception {
            return fingerprint(list,target?targetName:(list==null?"":list.name), target?after:before);
        }
        JSONObject expected() throws Exception {
            JSONObject expected=new JSONObject().put("kind",list==null?"queue":"playlist").put("id",id)
                    .put("playlist_id",list==null?"":list.id).put("target",digest(true)).put("before",digest(false));
            // For a pending relative placement, equal file/queue order alone cannot attest
            // to its position relative to the live cursor after a restart or manual skip.
            if(list==null&&requiredPlayMode>=0)expected.put("relative_cursor",active).put("relative_mode",requiredPlayMode);
            return expected;
        }
        JSONObject journal() throws Exception {
            JSONObject record=expected().put("action",tool).put("at",System.currentTimeMillis());
            if(!undoOf.isEmpty())return record.put("undo_of",undoOf);
            JSONArray inverse=new JSONArray();
            if(list==null){
                for(int i=queueDeltas.size()-1;i>=0;i--)inverse.put(queueDeltas.get(i).inverse());
            } else {
                record.put("original_name",list.name);
                if(list.name.equals(targetName)){
                    Map<String,Integer> positions=new HashMap<>();
                    for(int i=0;i<after.size();i++)positions.put(after.get(i).key(),i);
                    for(Song old:before) {
                        Integer slot=positions.get(old.key());
                        if(slot==null) inverse.put(old.toJson()); else inverse.put(slot.intValue());
                    }
                }
            }
            return record.put("inverse",inverse);
        }
    }

    static void require(boolean ok,String message) {
        if(!ok)throw new IllegalArgumentException(message);
    }

    static int indexOf(List<Song> songs,String key) {
        int found=-1;
        for(int i=0;i<songs.size();i++)if(songs.get(i).key().equals(key)){
            require(found<0,"同一首歌出现多次，请指定准确序号");
            found=i;
        }
        return found;
    }
    private static String fingerprint(ImportedPlaylist list,String name,List<Song> tracks) throws Exception {
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        if(list!=null)md.update(new JSONArray().put(list.id).put(name).put(list.source).put(list.importedAt)
                .toString().getBytes(StandardCharsets.UTF_8));
        for(Song song:tracks){
            md.update((byte)0);
            md.update(song.toJson().toString().getBytes(StandardCharsets.UTF_8));
        }
        StringBuilder hex=new StringBuilder(64);
        for(byte b:md.digest())hex.append(Integer.toHexString(256+(b&255)),1,3);
        return hex.toString();
    }
    private ImportedPlaylist playlist(String id) {
        for(ImportedPlaylist p:env.agentPlaylists())if(p!=null&&id.equals(p.id))return p;
        throw new IllegalArgumentException("歌单已变化或已被删除");
    }
    private static boolean same(List<Song> actual,List<Song> expected) {
        if(actual==null||actual.size()!=expected.size())return false;
        for(int i=0;i<actual.size();i++){
            Song a=actual.get(i),b=expected.get(i);
            if(a!=b&&(a==null||!a.toJson().toString().equals(b.toJson().toString())))return false;
        }
        return true;
    }
    private boolean matches(Plan p,boolean target) {
        List<Song> tracks=target?p.after:p.before;
        if(p.list==null) {
            JSONObject state=env.agentPlaybackState();
            return same(env.agentQueueSnapshot(),tracks)
                    &&(p.requiredPlayMode<0||state.optInt("play_mode",0)==p.requiredPlayMode)
                    &&state.optInt("queue_index",-1)==(target?p.active:p.initialIndex);
        }
        ImportedPlaylist current=playlist(p.list.id);
        return current.importedAt==p.list.importedAt&&current.source.equals(p.list.source)
            && current.name.equals(target?p.targetName:p.list.name)&&same(current.songs,tracks);
    }
    private void dispatch(Plan p) {
        if(p.list==null){
            for(Delta step:p.queueDeltas) step.apply(env);
        } else if(!p.targetName.equals(p.list.name)){
            env.agentRenamePlaylist(p.list.id,p.targetName);
        } else if("add_songs_to_playlist".equals(p.tool)){
            env.agentAddSongsToPlaylist(p.list.id,p.selected);
        } else if("remove_songs_from_playlist".equals(p.tool)){
            List<String> keys=new ArrayList<>();
            for(Song song:p.selected)keys.add(song.key());
            env.agentRemoveSongsFromPlaylist(p.list.id,keys);
        } else env.agentSetPlaylistOrder(p.list.id,p.after);
    }
    private void seal(JSONObject record) throws Exception {
        if(record.has("undo_of"))local.clear(LAST);
        else local.save(LAST,record.put("verified",true));
        local.clear(PENDING);
        local.clear("queue_undo");
    }
    /** Durably prepare before scheduling; compare, change and read back in one UI dispatch. */
    JSONObject commit(Plan p) throws Exception {
        synchronized(WRITE_LOCK) {
            JSONObject record=p.journal();
            if(!p.undoOf.isEmpty())require(p.undoOf.equals(last().optString("id")),"撤销目标已改变");
            boolean changed=!record.getString("before").equals(record.getString("target"));
            if(changed)local.save(PENDING,record);
            final boolean[] stale={false}, checked={false};
            try{
                env.agentRunMusicEdit(()->{
                    if(!matches(p,false)||(p.currentChoice!=null&&!p.currentChoice.getAsBoolean())){ stale[0]=true; return; }
                    if(changed)dispatch(p);
                    checked[0]=matches(p,true);
                });
                if(stale[0]){
                    if(changed)local.clear(PENDING);
                    return declined("队列或歌单已变化，未写入；请重新读取后确认");
                }
                if(!checked[0])return unknown("已发送操作，但实际顺序或对象与目标不符；请核对");
                if(changed)seal(record);
                return p.receipt.put("success",true).put("verified",true).put("changed",changed)
                        .put("edit_id",p.id).put("object_id",record.optString("playlist_id",""));
            }catch(Exception error){
                return unknown("操作尚未核验，请先对账："+error.getMessage());
            }
        }
    }
    static JSONObject declined(String reason) throws Exception {
        return new JSONObject().put("success",false).put("status","not_executed").put("error",reason);
    }
    private static JSONObject unknown(String reason) throws Exception {
        return new JSONObject().put("success",false).put("status","unconfirmed").put("error",reason);
    }
    private String liveFingerprint(JSONObject data) throws Exception {
        if("queue".equals(data.optString("kind")))return fingerprint(null,"",env.agentQueueSnapshot());
        if(!"playlist".equals(data.optString("kind")))return "";
        ImportedPlaylist p=playlist(data.getString("playlist_id"));
        return fingerprint(p,p.name,p.songs);
    }
    boolean reconciled(JSONObject expected) {
        synchronized(WRITE_LOCK){
            try{
                if(expected==null||expected.optString("target").isEmpty()
                        ||!expected.getString("target").equals(liveFingerprint(expected)))return false;
                if(expected.has("relative_cursor")){
                    JSONObject live=env.agentPlaybackState();
                    if(live.optInt("queue_index",-1)!=expected.optInt("relative_cursor",-2)
                            ||live.optInt("play_mode",0)!=expected.optInt("relative_mode",-1))return false;
                }
                JSONObject pending=local.object(PENDING);
                if(pending.has("id")&&pending.optString("id").equals(expected.getString("id"))
                        &&pending.optString("target").equals(expected.optString("target")))seal(pending);
                return true;
            }catch(Exception error){return false;}
        }
    }

    /** Migrate only the uniquely reconstructible V151 pure additions, and only on undo. */
    private JSONObject last() throws Exception {
        JSONObject last=local.object(LAST);
        if(last.has("id"))return last;
        JSONObject legacy=local.object("queue_undo");
        JSONArray old=legacy.optJSONArray("before"),added=legacy.optJSONArray("after");
        if(old==null||added==null||added.length()<=old.length())return last;
        List<Song> now=env.agentQueueSnapshot();
        if(now.size()!=added.length())return last;
        List<Song> restored=new ArrayList<>();
        JSONArray inverse=new JSONArray();
        for(int i=now.size()-1;i>=0;i--){
            Song song=now.get(i);
            if(!song.key().equals(added.optString(i))||indexOf(now,song.key())!=i)return last;
            if(old.length()>restored.size() && song.key().equals(old.optString(old.length()-1-restored.size())))restored.add(0,song);
            else inverse.put(new JSONObject().put("op","remove").put("from",i));
        }
        if(restored.size()!=old.length())return last;
        return new JSONObject().put("id","v151-"+legacy.optLong("at")).put("kind","queue")
            .put("action",legacy.optString("action")).put("target",fingerprint(null,"",now))
            .put("before",fingerprint(null,"",restored)).put("inverse",inverse).put("verified",true);
    }
    Plan undo() throws Exception {
        synchronized(WRITE_LOCK){
            require(!local.object(PENDING).has("id"),"上次操作尚未核验，请先继续原任务对账");
            JSONObject last=last();
            require(last.optBoolean("verified",false),"没有可安全撤销的编辑");
            boolean queue="queue".equals(last.optString("kind"));
            ImportedPlaylist list=queue?null:playlist(last.getString("playlist_id"));
            List<Song> current=queue?env.agentQueueSnapshot():list.songs;
            int cursor=queue?env.agentPlaybackState().optInt("queue_index",-1):-1;
            require(!queue || cursor>=0&&cursor<current.size(),"无法核对当前歌曲");
            Plan p=new Plan("undo_last_music_action",current,cursor,list);
            p.undoOf=last.getString("id");
            require(last.getString("target").equals(p.digest(false)),"对象或歌曲顺序已改变，拒绝覆盖后续修改");
            JSONArray inverse=last.getJSONArray("inverse");
            if(queue){
                for(int i=0;i<inverse.length();i++){
                    JSONObject step=inverse.getJSONObject(i);
                    switch(step.getString("op")){
                        case "remove" -> p.remove(step.getInt("from"));
                        case "move" -> p.move(step.getInt("from"),step.getInt("to"));
                        case "insert" -> p.insert(step.getInt("to"),Song.fromJson(step.getJSONObject("song")));
                        default -> throw new IllegalArgumentException("无法安全撤销该记录");
                    }
                }
            } else {
                p.targetName=last.getString("original_name");
                if(p.targetName.equals(list.name)){
                    p.after.clear();
                    for(int i=0;i<inverse.length();i++){
                        JSONObject song=inverse.optJSONObject(i);
                        p.after.add(song==null?current.get(inverse.getInt(i)):Song.fromJson(song));
                    }
                }
            }
            require(last.getString("before").equals(p.digest(true)),"无法还原原始对象，拒绝写入");
            p.receipt.put("action","undo").put("undo_of",p.undoOf).put("undone_tool",last.getString("action"))
                .put("removed_count",Math.max(0,p.before.size()-p.after.size()));
            return p;
        }
    }
    JSONObject history() throws Exception {
        JSONObject out=new JSONObject().put("success",true).put("actions",local.array("actions"));
        try{
            Plan plan=undo();
            return out.put("undo_available",true).put("last_action",plan.receipt.optString("undone_tool"));
        } catch(Exception e){
            return out.put("undo_available",false).put("note",e.getMessage());
        }
    }
}
