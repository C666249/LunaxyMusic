package com.xingyu.music.agent;

import android.content.Context;
import android.text.Html;

import com.xingyu.music.data.Http;
import com.xingyu.music.data.RecommendationEngine;
import com.xingyu.music.model.ImportedPlaylist;
import com.xingyu.music.model.Song;
import com.xingyu.music.playback.PlaybackService;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Operit-inspired capability registry: explicit schemas in, structured results out. */
public final class AgentToolRegistry {
    private interface Runner { JSONObject run(JSONObject args) throws Exception; }
    private static final class Tool {
        final String name, description;
        final JSONObject parameters;
        final Runner runner;
        Tool(String name, String description, JSONObject parameters, Runner runner) {
            this.name = name; this.description = description; this.parameters = parameters; this.runner = runner;
        }
    }

    private static final int MAX_SONG_REFS = 256;
    // Two catalog lookups in parallel covers the common request without serial 7-second waits.
    private static final java.util.concurrent.ExecutorService PLAYLIST_LOOKUP =
            java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
                Thread thread = new Thread(r, "Lunaxy-PlaylistLookup");
                thread.setDaemon(true);
                return thread;
            });

    private final Context context;
    private final AgentEnvironment env;
    private final LinkedHashMap<String, Tool> tools = new LinkedHashMap<>();
    private final LinkedHashMap<String, Song> songRefs = new LinkedHashMap<>();
    private int nextSongRef = 1;
    private final AgentUndoJournal journal;
    private final ThreadLocal<Prepared> prepared=new ThreadLocal<>();
    private List<String> lastFavoriteRead;
    private List<Song> lastQueueRecordings;
    private int lastReadCursor=-1,lastReadMode;
    private final android.content.SharedPreferences tastePrefs;
    private final AgentLocalState localState;
    final AgentTasteFeedback feedback;
    private AgentTasteFeedback.Pass recommendationPass;
    private AgentTasteFeedback.Pass feedbackPass()throws Exception {
        if(recommendationPass==null)recommendationPass=feedback.begin();
        return recommendationPass;
    }
    AgentTasteFeedback.Offer finishFeedback(JSONArray displayed) {
        AgentTasteFeedback.Pass pass=recommendationPass; recommendationPass=null;
        return pass==null?null:pass.finish(displayed);
    }
    void filterDiscoveryFallback(JSONObject result,String style)throws Exception {
        if(recommendationPass!=null)recommendationPass.fallback(result,style);
    }



    public AgentToolRegistry(Context context, AgentEnvironment env) {
        this.context = context.getApplicationContext();
        this.env = env;
        this.tastePrefs = this.context.getSharedPreferences("lunaxy_agent_taste_memory_v96", Context.MODE_PRIVATE);
        this.localState=new AgentLocalState(this.context);
        this.feedback=new AgentTasteFeedback(this.context);
        this.journal=new AgentUndoJournal(env,localState);
        registerDefaults();
    }

    // The disconnected bridge may expose queued minutes; a pending request
    // is not a running PlaybackService timer. Never certify it after restart.
    long timerRemainingForReview(){
        JSONObject state=env.agentPlaybackState();
        if(!state.optBoolean("connected",false))return -1L;
        return state.has("sleep_timer_remaining_ms")?state.optLong("sleep_timer_remaining_ms",-1L)
                :env.agentSleepTimerRemainingMs();
    }
    String avoidedArtist(){return tastePrefs.getString("avoid_artist","").trim().toLowerCase(Locale.ROOT);}

    /** Scope restricted to a host-bound, incomplete style read. Do not promote
     * playlist membership to a per-recording tag or expose playlist edits. */
    void supplementStyle(JSONObject read,String style,int limit)throws Exception{
        JSONArray rows=read.optJSONArray("tracks");
        if(rows==null||rows.length()>=limit||!read.optBoolean("verified")||!read.optBoolean("success")
                ||!"daily".equals(read.optString("mode"))||!style.equals(read.optString("style_requested")))return;
        appendCategory(read,style,rows);
    }

    /** If the first discovery port throws, a constrained picker can still use
     * the independent category source. Never mark a failed primary as verified
     * or retry a denied operation. Only actual alternative rows count. */
    JSONObject recoverCategory(JSONObject failure,String style)throws Exception{
        if(failure.optBoolean("success")||failure.has("status"))return failure;
        JSONArray rows=new JSONArray();
        JSONObject alternative=new JSONObject().put("primary_unavailable",true)
                .put("mode","daily").put("style_requested",style).put("tracks",rows);
        appendCategory(alternative,style,rows);
        return rows.length()==0?failure:alternative.put("verified",true).put("success",true);
    }
    private void appendCategory(JSONObject read,String style,JSONArray rows)throws Exception{
        String category=com.xingyu.music.data.MusicStyleEvidence.catalogCategory(style);
        if(category.isEmpty()||!currentChoiceGuard().getAsBoolean()||feedbackPass().muted(style))return;
        AgentEnvironment.CategoryTracks extra;
        try{extra=env.agentCategoryRecommendations(style);}
        catch(InterruptedException cancelled){throw cancelled;}
        catch(Exception unavailable){read.put("category_unavailable",true);return;}
        if(extra==null||!category.equals(extra.category())||extra.playlistId()==null
                ||!extra.playlistId().matches("[1-9][0-9]{0,18}")||extra.tracks()==null||!currentChoiceGuard().getAsBoolean())return;
        JSONArray tagged=songsWithRefs(feedbackPass().rank(excludeAvoidedArtist(extra.tracks()),style,20),20);
        feedbackPass().remember(tagged,style);
        for(int i=0;i<tagged.length();i++)rows.put(tagged.getJSONObject(i)
                .put("catalog_category",category).put("source_playlist_id",extra.playlistId()));
    }

    private void registerDefaults() {
        add("get_recent_listens", "读取 Lunaxy 最近播放或真实的近期常听排行。用户说'最近常听/最近最爱/过去7天听最多'时请传 mode=most_played；仅要求最近播放列表时用默认 recent。",
                schema(new String[][]{{"limit","integer","返回数量，1-30；排行榜最多12首"},
                        {"mode","string","recent=最近播放顺序（兼容旧版）；most_played=实际播放行为排行"},
                        {"days","integer","排行统计区间：7 或 30 天，默认7"}}, new String[]{}), args -> {
                    int limit = bounded(args.optInt("limit", 12), 1, 30);
                    String mode = args.optString("mode", "recent");
                    if ("most_played".equalsIgnoreCase(mode)) {
                        JSONObject summary = env.agentListeningAnalysis(args.optInt("days", 7), Math.min(12, limit));
                        return ok().put("source","listening_events").put("mode", "most_played").put("analysis", summary);
                    }
                    return ok().put("source","listening_events").put("mode", "recent").put("tracks", songsWithRefs(env.agentRecent(), limit));
                });

        add("get_taste_profile", "读取 Lunaxy 本地歌手画像、可信曲风线索以及歌曲级近期常听排行。根据真实时长/重播/跳过分析偏好，不能从歌手推断 BPM/律动。maturity 是数据覆盖度。",
                schema(new String[][]{{"days","integer","近期行为分析时间窗：7 或 30 天，默认7"}}, new String[]{}), args -> {
                    RecommendationEngine.PersonalizationInsights in = env.agentInsights();
                    JSONObject data = ok().put("source","behavior_inferred").put("source_label","根据听歌行为推测，非用户明确保存");
                    if (in == null) return data.put("ready", false);
                    JSONArray artists = new JSONArray();
                    for (RecommendationEngine.ArtistInsight a : in.artists) {
                        artists.put(new JSONObject().put("artist", a.name).put("overall", a.overall)
                                .put("last_180d", a.long180).put("last_30d", a.medium30)
                                .put("last_7d", a.short7).put("session", a.session));
                    }
                    JSONArray styles = new JSONArray();
                    for (String genre : in.styleHints) styles.put(genre);
                    return data.put("ready", true).put("listening_analysis", env.agentListeningAnalysis(args.optInt("days", 7), 8))
                            .put("maturity", in.maturity)
                            .put("maturity_meaning", "数据覆盖度；不是推荐准确率")
                            .put("genre_hints", styles).put("tempo_and_groove", "unknown_without_audio_features")
                            .put("learned_tracks", in.learnedTracks).put("recent_events", in.recentEvents)
                            .put("session_completes", in.completes).put("session_skips", in.skips)
                            .put("session_replays", in.replays).put("favorite_adds", in.favoritesAdded)
                            .put("artists", artists);
                });

        add("get_personalized_recommendations", "音乐智能引擎3.0：发现没听过的新歌（收藏/歌单/历史只用于学习，绝不拿旧歌补数量）；支持指定曲风，如R&B、Soul、爵士。曲风需要可靠标签，不虚构音频节奏。若曲库无匹配结果就明确说明，不编造歌曲。",
                schema(new String[][]{{"mode","string","daily=每日新发现；private=私人雷达：当前口味的新歌"},{"limit","integer","数量，1-20"},{"style","string","可选用户指定曲风，例如 R&B、neo soul、jazz"}}, new String[]{"mode"}), args -> {
                    String mode = args.optString("mode", "private").toLowerCase(Locale.ROOT);
                    int limit = bounded(args.optInt("limit", 8), 1, 20);
                    String style = args.optString("style", "").trim();
                    AgentTasteFeedback.Pass pass=feedbackPass();
                    if(style.isEmpty()){
                        style=pass.hint();
                        if(style.isEmpty())style=tastePrefs.getString("preferred_style","");
                        // A temporary mute can suspend a default, never rewrite an explicit genre.
                        if(pass.muted(style))style="";
                    }
                    JSONObject receipt=ok().put("mode",mode).put("novelty_filter","unheard_only")
                            .put("style_requested",style);
                    JSONArray tracks;
                    if(pass.muted(style)){
                        pass.blockedCategory(style);tracks=new JSONArray();receipt.put("feedback_excluded_category",true);
                    }else{
                        List<Song> songs=env.agentRecommendations(mode,pass.pool(limit),style);
                        String evidence="daily".equals(mode)?style:"";
                        tracks=songsWithRefs(pass.rank(excludeAvoidedArtist(songs),evidence,limit),limit);
                        pass.remember(tracks,evidence);
                    }
                    return receipt.put("matched",tracks.length()).put("tracks",tracks);
                });

        add("search_music_catalog", "搜索 Lunaxy 的网易/QQ/酷我/酷狗多源曲库。用于查找可在 App 内播放的歌曲。",
                schema(new String[][]{{"query","string","歌名、歌手、流派或组合关键词"},{"limit","integer","数量，1-15"}}, new String[]{"query"}), args -> {
                    String q = args.optString("query", "").trim();
                    if (q.isEmpty()) return fail("query 不能为空");
                    int limit = bounded(args.optInt("limit", 8), 1, 15);
                    return ok().put("query", q).put("tracks", songsWithRefs(env.agentSearchCatalog(q, limit), limit));
                });

        add("search_by_lyric", "按真实歌词索引反查歌曲。仅输入记得的歌词片段，不要输入完整自然语言问题；网易/QQ索引可用性取决于公开接口。",
                schema(new String[][]{{"snippet","string","歌词片段，2-160字"},{"limit","integer","返回上限1-12"}},new String[]{"snippet"}), args -> {
                    String snippet = args.optString("snippet", "").trim();
                    if (snippet.length() < 2) return fail("请提供至少2个字的歌词片段");
                    int limit = bounded(args.optInt("limit", 6),1,12);
                    List<Song> matches = env.agentSearchByLyric(snippet,limit);
                    return ok().put("snippet",snippet).put("source","netease_qq_lyric_index")
                            .put("note","歌词索引返回候选；不代表已验证完整歌词或已解锁版权")
                            .put("matched",matches == null ? 0 : matches.size())
                            .put("tracks",songsWithRefs(matches,limit));
                });

        add("find_similar_songs", "以一首真实歌曲为种子找更多候选。只保证歌手关联+当前个人推荐画像的近似召回，不编造BPM/律动相似性。",
                schema(new String[][]{{"song_ref","string","优先传之前工具返回的song_ref"},{"query","string","未提供song_ref时填歌名/歌手"},{"style","string","可选希望相似的曲风"},{"limit","integer","最多12首"}},new String[]{}),args -> {
                    Song seed;
                    String ref = args.optString("song_ref", "").trim();
                    synchronized(this) { seed = songRefs.get(ref); }
                    if (seed == null) {
                        String query = args.optString("query", "").trim();
                        if (query.isEmpty()) return fail("需要有效song_ref或query");
                        List<Song> source = env.agentSearchCatalog(query,3);
                        seed = source == null || source.isEmpty() ? null : source.get(0);
                    }
                    if (seed == null) return fail("没有找到种子歌曲");
                    int limit = bounded(args.optInt("limit",6),1,12);
                    AgentTasteFeedback.Pass pass=feedbackPass();
                    String style=args.optString("style","").trim();
                    List<Song> matches;
                    if(pass.muted(style)){pass.blockedCategory(style);matches=java.util.Collections.emptyList();}
                    else matches=pass.rank(excludeAvoidedArtist(env.agentFindSimilarSongs(seed,style,Math.min(12,pass.pool(limit)))),"",limit);
                    JSONArray tracks=songsWithRefs(matches,limit);pass.remember(tracks,"");
                    return ok().put("seed",songWithRef(seed)).put("method","artist_catalog_plus_personal_discovery")
                            .put("audio_similarity","unknown_without_audio_features")
                            .put("matched",tracks.length()).put("tracks",tracks);
                });

        add("play_music", "在 Lunaxy 内搜索并直接播放最匹配的一首歌。只在用户明确要求播放时调用。",
                schema(new String[][]{{"query","string","歌曲与歌手关键词"}}, new String[]{"query"}), args -> {
                    String q = args.optString("query", "").trim();
                    if (q.isEmpty()) return fail("query 不能为空");
                    List<Song> found = env.agentSearchCatalog(q, 6);
                    if (found == null || found.isEmpty()) return fail("没有找到可播放歌曲");
                    Song song = exactPlaybackCandidate(q,found);
                    if(song==null)return fail("没有核对到唯一准确的歌名与歌手，请补充歌手或选择歌曲");
                    env.agentPlaySong(song);
                    JSONObject state=awaitPlayback(song.key(),true,null,"play");
                    if(!state.optBoolean("verified",false))return state;
                    return ok().put("verified",true).put("playing",songWithRef(song)).put("playback",state.optJSONObject("playback"));
                });

        add("get_now_playing", "读取当前播放歌曲、进度与播放状态。",
                schema(new String[][]{}, new String[]{}), args -> {
                    JSONObject state=env.agentPlaybackState();
                    return state.optBoolean("connected",false)?ok().put("playback",state):fail("播放器尚未连接，不能读取播放状态");
                });

        add("playback_control", "控制 Lunaxy 播放器。action 仅支持 play_pause、next、previous、pause、resume。",
                schema(new String[][]{{"action","string","play_pause / next / previous / pause / resume"}}, new String[]{"action"}), args -> {
                    String action = args.optString("action", "").trim();
                    if(!java.util.Arrays.asList("play_pause","next","previous","pause","resume").contains(action))return fail("无效的播放器控制指令");
                    JSONObject before=env.agentPlaybackState();
                    if(!before.optBoolean("connected",false))return fail("播放器尚未连接");
                    boolean wantPlaying=!("pause".equals(action)||"play_pause".equals(action)&&before.optBoolean("playing",false));
                    String target=stateKey(before);
                    if(target.isEmpty())return fail("当前没有可控制的歌曲");
                    env.agentPlaybackAction(action);
                    if("next".equals(action)||"previous".equals(action)){
                        target=stateKey(env.agentPlaybackState());
                        if(target.isEmpty())return fail("未读取到播放器切换后的目标歌曲");
                    }
                    JSONObject state=awaitPlayback(target,wantPlaying,before,action);
                    if(!state.optBoolean("verified",false))return state;
                    JSONObject result=ok().put("verified",true).put("action",action).put("playback",state.optJSONObject("playback"));
                    if(wantPlaying)result.put("playing",state.optJSONObject("playback").optJSONObject("song"));
                    return result;
                });

        add("set_listening_mode", "切换常规/沉浸听歌。normal保持原有多线路耐心检索；immersive加载超过用户设定的5/10/15/20秒（默认10秒）则中性跳过，非音源故障，不影响常规模式。只有用户明确要求时更改。",
                schema(new String[][]{{"mode","string","normal=常规模式；immersive=沉浸模式"}}, new String[]{"mode"}), args -> {
                    String mode = args.optString("mode", "").trim().toLowerCase(Locale.ROOT);
                    if (!"normal".equals(mode) && !"immersive".equals(mode)) return fail("mode 必须为 normal 或 immersive");
                    env.agentSetListeningMode("immersive".equals(mode));
                    if(env.agentIsImmersiveMode()!="immersive".equals(mode))return fail("听歌模式未核验");
                    return ok().put("verified",true).put("mode", mode).put("timeout_ms", "immersive".equals(mode)
                                    ? PlaybackService.storedImmersiveTimeoutSeconds(context) * 1000 : 0)
                            .put("active", env.agentIsImmersiveMode());
                });

        add("set_sleep_timer", "按用户要求在指定分钟后自动暂停音乐，保留队列和位置。minutes=0取消。直接复用播放器已有的后台定时关闭机制。",
                schema(new String[][]{{"minutes","integer","1-720分钟，0取消已有定时"}}, new String[]{"minutes"}), args -> {
                    if (!args.has("minutes") || args.optInt("minutes", -1) < 0 || args.optInt("minutes", -1) > 720)
                        return fail("minutes 需要在 0-720 之间（0=取消）");
                    int minutes = args.optInt("minutes");
                    boolean[] dispatched={false};
                    if(!runWhileCurrent(()->{
                        if(!env.agentPlaybackState().optBoolean("connected",false))return;
                        dispatched[0]=true;
                        try{env.agentSetSleepTimerMinutes(minutes);}
                        catch(IllegalArgumentException afterDispatch){
                            throw new IllegalStateException("定时器响应异常，需要核对实际状态",afterDispatch);
                        }
                    }))return AgentUndoJournal.declined("任务、歌单或定时已变化，未设置定时");
                    if(!dispatched[0])return AgentUndoJournal.declined("播放器尚未连接，未设置定时");
                    long remaining=timerRemainingForReview();
                    if(minutes==0?remaining!=0:remaining<=0||Math.abs(remaining-minutes*60_000L)>3000L)
                        return fail("定时器尚未核验，请检查播放器").put("status","unconfirmed");
                    return ok().put("verified",true).put("minutes", minutes).put("cancelled", minutes == 0)
                            .put("remaining_ms", remaining).put("deadline_at",minutes==0?0L:System.currentTimeMillis()+remaining);
                });

        add("list_playlists", "列出 Lunaxy 已保存歌单。需要编辑、播放或向歌单添加歌曲前，可先用它确认歌单名称与 ID。",
                schema(new String[][]{}, new String[]{}), args -> ok().put("playlists", playlistSummaries(env.agentPlaylists())));

        add("get_playlist", "读取一个已保存歌单及其歌曲，并为歌曲返回可供后续工具使用的 song_ref。",
                schema(new String[][]{{"playlist","string","歌单名称或 playlist_id"}}, new String[]{"playlist"}), args -> {
                    ImportedPlaylist playlist = findPlaylist(args.optString("playlist", ""));
                    if (playlist == null) return fail("没有找到这个歌单");
                    return ok().put("playlist", playlistDetail(playlist));
                });

        add("create_playlist", "创建新的 Lunaxy 本地歌单。仅在用户明确要求创建/新建歌单时调用。",
                schema(new String[][]{{"name","string","新歌单名称"}}, new String[]{"name"}), args -> {
                    String name = args.optString("name", "").trim();
                    if (name.isEmpty()) return fail("name 不能为空");
                    return createLocalPlaylist(name);
                });

        add("rename_playlist", "重命名一个已保存歌单。仅在用户明确要求改名时调用。",
                schema(new String[][]{{"playlist","string","原歌单名称或 playlist_id"},{"new_name","string","新名称"}}, new String[]{"playlist","new_name"}), args -> runEdit("rename_playlist",args));

        add("delete_playlist", "删除一个 Lunaxy 已保存歌单。仅在用户明确要求删除歌单时调用。",
                schema(new String[][]{{"playlist","string","歌单名称或 playlist_id"}}, new String[]{"playlist"}), args -> {
                    ImportedPlaylist playlist = findPlaylist(args.optString("playlist", ""));
                    if (playlist == null) return fail("没有找到这个歌单");
                    if(!runWhileCurrent(()->env.agentDeletePlaylist(playlist.id)))return AgentUndoJournal.declined("选择或歌单已变化，未删除");
                    if(findPlaylistIn(env.agentPlaylists(),playlist.id)!=null)return fail("歌单删除未核验");
                    return ok().put("verified",true).put("deleted", playlistSummary(playlist));
                });

        add("add_songs_to_playlist", "一次将真实歌曲写入已保存的 Lunaxy 本地歌单。最短路径：直接传 playlist 与 song_queries（例如 [\"林俊杰 - 冻结\",\"郑润泽 - 如果呢\"]）；工具自动跨平台搜索并严格核对歌手/歌名后写入，不必先 list/search/get。也支持之前工具返回的 song_refs。用户明确要求才执行；禁止猜测歌曲或歌单。",
                schema(new String[][]{{"playlist","string","准确歌单名或 playlist_id"},
                        {"song_refs","array:string","可选：先前 Lunaxy 工具返回的 song_ref，最多 20 个"},
                        {"song_queries","array:string","可选：要加的真实歌曲，格式‘歌手 - 歌名’或‘歌手《歌名》’，最多 12 首；与 song_refs 二选一"}},
                        new String[]{"playlist"}), args -> runEdit("add_songs_to_playlist",args));

        add("remove_songs_from_playlist", "从已保存歌单移除指定歌曲。优先可传 song_refs；也支持直接传 song_queries（歌手 - 歌名 / 歌名）在目标歌单内严格匹配。",
                schema(new String[][]{{"playlist","string","歌单名称或 playlist_id"},{"song_refs","array:string","要移除的 song_ref，可选"},{"song_queries","array:string","可选：要移除的歌曲，格式‘歌手 - 歌名’或仅歌名，最多 12 首"}}, new String[]{"playlist"}), args -> runEdit("remove_songs_from_playlist",args));

        add("reorder_playlist", "重排已保存歌单。ordered_song_refs 给出希望排在最前面的完整顺序；未列出的歌曲会保持原相对顺序追加在后面。",
                schema(new String[][]{{"playlist","string","歌单名称或 playlist_id"},{"ordered_song_refs","array:string","来自 get_playlist 的 song_ref 顺序"}}, new String[]{"playlist","ordered_song_refs"}), args -> runEdit("reorder_playlist",args));

        add("get_favorites","核对本机收藏，不是同名歌单。",schema(new String[][]{},new String[]{}),args->{
            List<Song> rows=env.agentStoredFavorites();
            lastFavoriteRead=queueKeys(rows);
            return ok().put("source","local_favorites").put("total",rows.size()).put("tracks",songsWithRefs(rows,20));
        });
        add("add_to_favorites","按已展示顺序收藏真实歌曲，不得重复、替换或猜测。",
                schema(new String[][]{{"song_refs","array:string","仅限本次指定的引用，最多20首"}},new String[]{"song_refs"}),
                this::saveFavorites);
        add("play_selected_track","直接播放已核对的歌曲，不重新搜索。",
                schema(new String[][]{{"song_ref","string","本次指定的真实歌曲引用"}},new String[]{"song_ref"}),args->{
            Song song=songRefs.get(args.getString("song_ref"));
            if(song==null)return AgentUndoJournal.declined("歌曲引用已过期");
            java.util.function.BooleanSupplier live=currentChoiceGuard();boolean[] applied={false};
            env.agentRunMusicEdit(()->{if(live.getAsBoolean()){env.agentPlaySong(song);applied[0]=true;}});
            if(!applied[0])return AgentUndoJournal.declined("选择已过期，未播放");
            JSONObject state=awaitPlayback(song.key(),true,null,"play");
            return state.optBoolean("verified",false)?state.put("playing",songWithRef(song)):state;
        });
        add("get_play_queue", "读取最新队列及 song_ref。编辑序号或按锚点插入前，必须先在本轮读取。",
                schema(new String[][]{}, new String[]{}), args -> readQueue());

        add("add_to_queue", "把一首或多首歌曲插入当前播放队列。默认 next=当前正在播放的这一首后面（绝不是队尾）；end=队尾；index=自定义位置。说‘第3首后面’用 after_track_number=3，说‘第3首前面’用 before_track_number=3，均从第1首计数；也可传 insert_index=零基插入位置。",
                schema(new String[][]{{"song_refs","array:string","来自搜索/推荐/歌单的 song_ref，最多 20 个"},
                        {"position","string","可选：next（默认，当前播放后）、end（队尾）、index（自定义）"},
                        {"insert_index","integer","可选：0-based 插入位置，0=最前，等于队列长度=队尾"},
                        {"after_track_number","integer","可选：插在第几首后面，1-based"},
                        {"before_track_number","integer","可选：插在第几首前面，1-based"},
                        {"final_track_number","integer","绝对位置：插入后整份队列的第几首（1-based），与待播序号不同"},
                        {"upcoming_number","integer","相对当前曲目的第N个待播位置，1=下一首"},
                        {"after_song_ref","string","从 get_play_queue 获得的锚点歌曲引用，插在该曲之后"}}, new String[]{"song_refs"}), args -> runEdit("add_to_queue",args));

        add("edit_play_queue", "编辑当前播放队列。action 支持 remove（删除 index）、move（from 移到 to）、play_at（直接切到 index）。索引从 0 开始。",
                schema(new String[][]{{"action","string","remove / move / play_at"},{"index","integer","remove/play_at 使用的索引"},{"from","integer","move 起始索引"},{"to","integer","move 目标索引"}}, new String[]{"action"}), args -> {
                    if(!"play_at".equalsIgnoreCase(args.optString("action","").trim()))
                        return runEdit("edit_play_queue",args);
                    List<Song> before=env.agentQueueSnapshot();
                    checkQueueRead(before);
                    int index=args.optInt("index",-1);
                    if(index<0||index>=before.size())return AgentUndoJournal.declined("index 超出队列范围");
                    java.util.function.BooleanSupplier live=currentChoiceGuard();boolean[] applied={false};
                    env.agentRunMusicEdit(()->{
                        if(!live.getAsBoolean())return;
                        if(!sameRecordings(before,env.agentQueueSnapshot()))return;
                        applied[0]=true;
                        env.agentQueuePlayAt(index);
                    });
                    if(!applied[0])return AgentUndoJournal.declined("选择已失效，未播放");
                    JSONObject state=awaitPlayback(before.get(index).key(),true,null,"play");
                    if(!state.optBoolean("verified",false))return state;
                    if(state.getJSONObject("playback").optInt("queue_index",-1)!=index)
                        return fail("实际播放序号和目标不一致").put("status","unconfirmed");
                    return ok().put("verified",true).put("action","play_at").put("track_number",index+1).put("playing",state.optJSONObject("playback").optJSONObject("song")).put("playback",state.optJSONObject("playback"));
                });

        add("play_playlist", "用某个已保存歌单直接替换当前播放队列并开始播放。仅在用户明确要求播放/切换到该歌单时调用。",
                schema(new String[][]{{"playlist","string","歌单名称或 playlist_id"},{"start_index","integer","从第几首开始，索引从 0 开始，默认 0"}}, new String[]{"playlist"}), args -> {
                    ImportedPlaylist playlist = findPlaylist(args.optString("playlist", ""));
                    if (playlist == null) return fail("没有找到这个歌单");
                    if (playlist.songs == null || playlist.songs.isEmpty()) return fail("这个歌单没有歌曲");
                    int start = bounded(args.optInt("start_index", 0), 0, playlist.songs.size() - 1);
                    if(!runWhileCurrent(()->env.agentPlayQueue(playlist.songs,start)))return AgentUndoJournal.declined("选择或歌单已变化，未播放");
                    JSONObject state=awaitPlayback(playlist.songs.get(start).key(),true,null,"play");
                    if(!state.optBoolean("verified",false))return state;
                    if(!sameQueue(playlist.songs,env.agentQueueSnapshot()))return fail("播放已启动但队列与目标歌单不一致");
                    return ok().put("verified",true).put("playlist", playlistSummary(playlist)).put("start_index", start)
                            .put("playing",state.optJSONObject("playback").optJSONObject("song")).put("playback",state.optJSONObject("playback"));
                });

        add("build_smart_queue", "一次性发现新歌、按风格筛选、去掉当前队列重复歌曲，可预览或加入接下来播放；apply=true才修改队列。",
                schema(new String[][]{{"style","string","用户要求的曲风如R&B"},{"limit","integer","计划添加1-12首"},
                        {"position","string","next=当前歌曲之后（默认）；end=队尾；index=指定位置"},
                        {"insert_index","integer","可选：0-based 插入索引"},
                        {"after_track_number","integer","可选：第N首后面，1-based"},
                        {"before_track_number","integer","可选：第N首前面，1-based"},
                        {"upcoming_number","integer","相对当前曲目的第 N 个待播位置"},
                        {"after_song_ref","string","当前队列唯一锚点歌曲引用"},
                        {"apply","boolean","用户明确要求加入队列才设true"}},new String[]{}),args -> {
                    if(args.optBoolean("apply",false))return runEdit("build_smart_queue",args);
                    int limit=bounded(args.optInt("limit",6),1,12);
                    String style=args.optString("style","").trim();
                    if(style.isEmpty()) style=tastePrefs.getString("preferred_style","");
                    List<Song> before=env.agentQueueSnapshot();
                    java.util.HashSet<String> known=new java.util.HashSet<>();
                    if(before!=null) for(Song it:before) if(it!=null) known.add(it.key());
                    List<Song> candidates=smartCandidates(style,limit);
                    List<Song> selected=new ArrayList<>();
                    if(candidates!=null) for(Song it:candidates) if(it!=null&&known.add(it.key())) {
                        selected.add(it);if(selected.size()>=limit)break;
                    }
                    if(selected.isEmpty()) return ok().put("added_count",0).put("reason","无足够的新歌候选，未用旧歌凑数")
                            .put("tracks",new JSONArray());
                    return ok().put("verified",false).put("applied",false).put("requested",limit).put("matched",selected.size())
                            .put("style",style).put("tracks",songsWithRefs(selected,selected.size()))
                            .put("note","仅预览；队列未修改");
                });

        add("audit_playlist", "只读检查指定歌单的重复歌曲及疑似翻唱/live版本，不会删除或改动歌单。",
                schema(new String[][]{{"playlist","string","歌单名或ID"}},new String[]{"playlist"}),args->{
                    ImportedPlaylist p=findPlaylist(args.optString("playlist",""));
                    if(p==null)return fail("未找到这个歌单");
                    java.util.LinkedHashMap<String,Song> first=new java.util.LinkedHashMap<>();
                    JSONArray repeated=new JSONArray(), variants=new JSONArray();
                    if(p.songs!=null)for(Song track:p.songs){
                        if(track==null)continue;
                        String identity=normalizeTrackIdentity(track);
                        if(first.containsKey(identity)) {if(repeated.length()<30) repeated.put(songWithRef(track));}
                        else first.put(identity,track);
                        String name=track.title.toLowerCase(Locale.ROOT);
                        if((name.contains("live")||name.contains("翻唱")||name.contains("cover")||name.contains("伴奏")||name.contains("remix"))&&variants.length()<30)variants.put(songWithRef(track));
                    }
                    return ok().put("playlist",playlistSummary(p)).put("duplicate_count",p.songs==null?0:p.songs.size()-first.size())
                            .put("duplicate_tracks",repeated).put("suspected_variants",variants)
                            .put("note","仅按曲名+歌手检测；不是音频指纹核验，未做任何删除");
                });

        add("get_taste_memory", "读取用户主动设置的长期风格偏好。不会把猜测写入记忆。",
                schema(new String[][]{},new String[]{}),args -> ok().put("source","user_explicit").put("preferred_style",tastePrefs.getString("preferred_style",""))
                        .put("avoid_artist",tastePrefs.getString("avoid_artist","")));

        add("update_taste_preference", "仅按用户明确要求保存偏好。字段style或avoid_artist，value留空代表清除。",
                schema(new String[][]{{"field","string","style / avoid_artist"},{"value","string","明确的风格或歌手"}},new String[]{"field","value"}),args->{
                    String field=args.optString("field","").trim();
                    String key="style".equals(field)?"preferred_style":"avoid_artist".equals(field)?"avoid_artist":"";
                    if(key.isEmpty())return fail("field只允许style/avoid_artist");
                    String value=args.optString("value","").trim();
                    if(value.length()>48)return fail("偏好太长，请缩短至48字以内");
                    if(!tastePrefs.edit().putString(key,value).commit())return fail("保存偏好失败");
                    if(!value.equals(tastePrefs.getString(key,"")))return fail("偏好保存未核验");
                    return ok().put("verified",true).put("field",field).put("value",value).put("saved",true);
                });

        add("search_music_memory", "检索用户明确保存的音乐偏好。支持场景、时段、风格同义召回，空查询列出全部；与基于播放记录推测的画像严格分开。",
                schema(new String[][]{{"query","string","用户关注的时段、场景、曲风或歌手"},{"limit","integer","1-80"}},new String[]{}),
                args->ok().put("source","user_explicit").put("memory",localState.search(args.optString("query",""),bounded(args.optInt("limit",20),1,80))));
        add("remember_music_preference", "仅按用户明确要求保存音乐偏好。修改必须携带检索到的原始 id 及 previous，不得猜测。",
                schema(new String[][]{{"note","string","用户原意"},{"id","string","修改时指定原记录"},{"previous","string","原记录全文"}},new String[]{"note"}),args->{
                    JSONObject saved=args.has("id")?localState.replace(args.getString("id"),args.getString("note"),args.optString("previous","")):
                            localState.remember(args.getString("note"));
                    return ok().put("verified",true).put("action",args.has("id")?"修改":"保存").put("memory",saved);
                });
        add("forget_music_memory", "按用户明确要求删除一条记忆，须携带检索到的准确 id 和原文。",
                schema(new String[][]{{"id","string","音乐记忆 ID"},{"previous","string","原记录全文"}},new String[]{"id","previous"}),
                args->localState.forget(args.getString("id"),args.getString("previous")) ? ok().put("verified",true) :
                        fail("记忆已变化或不存在，请重新核对").put("status","not_executed"));
        add("get_recent_actions", "读取最近 60 次真实操作记录及最后一次可撤销的队列或歌单编辑。",
                schema(new String[][]{},new String[]{}),args->journal.history());

        add("undo_last_music_action", "仅按明确要求撤销最近一次受支持的编辑：队列增删移动，歌单增删曲目、排序或改名。不支持撤销删除整个歌单。后续改动或播放冲突将拒绝撤销。",
                schema(new String[][]{},new String[]{}),args->runEdit("undo_last_music_action",args));

        add("web_search", "联网搜索公开网页并返回标题、链接和摘要。适合查近期音乐趋势、歌单文章、歌手资料；不需要搜索时不要调用。",
                schema(new String[][]{{"query","string","搜索关键词"},{"limit","integer","结果数量，1-8"}}, new String[]{"query"}), args -> {
                    String q = args.optString("query", "").trim();
                    if (q.isEmpty()) return fail("query 不能为空");
                    int limit = bounded(args.optInt("limit", 5), 1, 8);
                    return ok().put("query", q).put("results", webSearch(q, limit));
                });

        add("open_external_browser", "在系统默认浏览器打开一个网页或搜索关键词。属于可见的外部动作，仅在用户要求打开/查看网页时调用。",
                schema(new String[][]{{"target","string","https 链接或搜索关键词"}}, new String[]{"target"}), args -> {
                    String target = args.optString("target", "").trim();
                    if (target.isEmpty()) return fail("target 不能为空");
                    env.agentOpenExternalBrowser(target);
                    return fail("已发送浏览器打开请求，无法核验外部应用是否成功打开").put("status","dispatched");
                });
    }

    private static List<String> queueKeys(List<Song> queue){
        List<String> keys=new ArrayList<>();
        if(queue!=null)for(Song song:queue)if(song!=null)keys.add(song.key());
        return keys;
    }

    private static Song exactPlaybackCandidate(String query,List<Song> found) {
        for(Song song:found)if(song!=null&&AgentTrackMatcher.matches(query,song.title,song.artist))return song;
        String title=query.trim();
        if(title.startsWith("《")&&title.endsWith("》"))title=title.substring(1,title.length()-1);
        Song match=null;
        for(Song song:found)if(song!=null&&title.equalsIgnoreCase(song.title)){
            if(match!=null&&!match.artist.equalsIgnoreCase(song.artist))return null;
            if(match==null)match=song;
        }
        return match;
    }

    private static String stateKey(JSONObject state) {
        JSONObject song=state.optJSONObject("song");
        return song==null?"":song.optString("key","");
    }

    /** Only an observed target and actual playback progress can yield a positive receipt.
     * A timeout is unknown, not a failed source, and never triggers another play request. */
    private JSONObject awaitPlayback(String target,boolean wantPlaying,JSONObject before,String action) throws Exception {
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(12);
        String lastKey="";long lastPosition=-1;
        while(System.nanoTime()<deadline){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            JSONObject state=env.agentPlaybackState();
            String key=stateKey(state);
            boolean ready=state.optBoolean("connected",false)&&!state.optBoolean("preparing",true)&&!key.isEmpty()&&state.optString("error","").isEmpty();
            long pos=state.optLong("position_ms",-1);
            boolean matches=target.isEmpty()||target.equals(key);
            if(before!=null&&("next".equals(action)||"previous".equals(action))){
                boolean restart="previous".equals(action)&&before.optLong("position_ms",0)>5000 || before.optInt("queue_size",0)==1;
                matches=matches&&(restart?key.equals(stateKey(before))&&pos<before.optLong("position_ms",0):!key.equals(stateKey(before))&&state.optInt("queue_index",-1)!=before.optInt("queue_index",-1));
            }
            if(ready&&matches&&state.optBoolean("playing",false)==wantPlaying){
                if(AgentEvidence.playbackReady(state.optBoolean("connected",false),state.optBoolean("preparing",true),key,state.optString("error",""),state.optBoolean("playing",false),wantPlaying,target,pos,lastKey,lastPosition))
                    return ok().put("verified",true).put("playback",state);
                lastKey=key;lastPosition=pos;
            }else{lastKey="";lastPosition=-1;}
            if(!state.optString("error","").isEmpty()&&matches&&!state.optBoolean("preparing",true))
                return fail("播放器报告："+state.optString("error","")).put("playback",state);
            Thread.sleep(200);
        }
        return fail("播放指令已发送，但尚未核验目标歌曲实际状态；可能仍在加载，请查看播放器").put("status","unconfirmed");
    }

    private List<Song> smartCandidates(String style,int limit)throws Exception {
        AgentTasteFeedback.Pass pass=feedbackPass();
        if(pass.muted(style)){pass.blockedCategory(style);return java.util.Collections.emptyList();}
        int pool=Math.min(20,limit+8);
        return pass.rank(excludeAvoidedArtist(env.agentRecommendations("private",pool,style)),"",pool);
    }

    private List<Song> excludeAvoidedArtist(List<Song> songs) {
        String blocked=avoidedArtist();
        if(blocked.isEmpty()||songs==null)return songs;
        List<Song> out=new ArrayList<>();
        for(Song s:songs) if(s!=null && !s.artist.toLowerCase(Locale.ROOT).contains(blocked)) out.add(s);
        return out;
    }

    private static String normalizeTrackIdentity(Song s) {
        return ((s.title==null?"":s.title)+"|"+(s.artist==null?"":s.artist)).toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\p{Punct}，。！？：；、《》【】（）]+","");
    }

    /** Old queue positions never grant authority to a new user request. */
    private String musicGoal="";
    void beginMusicTurn() { beginMusicTurn(""); }
    void beginMusicTurn(String goal) {
        musicGoal=goal==null?"":goal;
        recommendationPass=null;
        lastQueueRecordings=null;lastFavoriteRead=null;lastReadCursor=-1;lastReadMode=0;pendingAnchor=null;confirmedPlan=null;
        prepared.remove();
    }

    enum ChoiceKind { TRACK, ANCHOR, POSITION, SHORT_POSITION, PLAYLIST, PREVIEW }

    /** Binds a target before any write-ahead record is made. Options never come from a
     * provider message; only their captions leave this layer. The same snapshots are
     * compared on resume and *inside* agentRunMusicEdit, after native dispatch latency. */
    final class Destination {
        final String tool;
        final JSONObject original;
        final ChoiceKind kind;
        final String title;
        final JSONArray options=new JSONArray();
        private final List<Song> queue;
        private final int cursor,mode;
        private final String selector;
        private final List<ImportedPlaylist> lists;
        // Set only by the host after exact-name lookup or native disambiguation.
        private String pinnedId;
        private final AnchorChoice anchor;
        Destination(String tool,JSONObject args,ChoiceKind kind,String title,boolean dependsOnQueue,
                    String selector,List<ImportedPlaylist> lists,AnchorChoice anchor)throws Exception{
            this(tool,args,kind,title,dependsOnQueue,selector,lists,anchor,-1);
        }
        Destination(String tool,JSONObject args,ChoiceKind kind,String title,boolean dependsOnQueue,
                    String selector,List<ImportedPlaylist> lists,AnchorChoice anchor,int pending)throws Exception{
            this.tool=tool; this.original=new JSONObject(args.toString()); this.kind=kind; this.title=title;
            this.queue=dependsOnQueue&&lastQueueRecordings!=null?new ArrayList<>(lastQueueRecordings):null;
            this.cursor=lastReadCursor;this.mode=lastReadMode;
            this.selector=selector;this.lists=lists;this.anchor=anchor;
            if(dependsOnQueue&&queue==null)throw new IllegalArgumentException("请先核对本轮队列");
            if(kind==ChoiceKind.POSITION){
                if(cursor<0||cursor>=queue.size())throw new IllegalArgumentException("没有可核对的播放位置，未改变播放状态");
                if(mode==0)options.put(new JSONObject().put("value","next").put("label","下一首 · 紧接当前曲目"));
                options.put(new JSONObject().put("value","end").put("label",mode==0?"队尾 · 放在列表最后":"队尾 · 保持现有播放模式"));
            }else if(kind==ChoiceKind.SHORT_POSITION){
                options.put(new JSONObject().put("value","next").put("label",pending==0?"下一首 · 也是队尾":"下一首 · 紧接当前曲目"));
                if(pending>0)options.put(new JSONObject().put("value","end").put("label","队尾 · 成为待播第 "+(pending+1)+" 首"));
            }else if(kind==ChoiceKind.PLAYLIST){
                for(int i=0;i<lists.size();i++){
                    ImportedPlaylist p=lists.get(i);
                    String source=switch(p.source.toLowerCase(Locale.ROOT)){
                        case "local" -> "本地";case "wy","netease" -> "网易云";case "qq","tx" -> "QQ 音乐";
                        case "kw" -> "酷我";case "kg" -> "酷狗";default -> "导入";
                    };
                    // The ordinal distinguishes even identically named lists of equal size.
                    options.put(new JSONObject().put("label",p.name+" · "+source+" · "+p.songs.size()+" 首 · 第 "+(i+1)+" 个"));
                }
            }else if(kind==ChoiceKind.ANCHOR){
                for(int i=0;i<anchor.options.length();i++)options.put(anchor.options.get(i));
            }
        }
        // A drag reorders the exact approved batch. It cannot inject a
        // recording or change the anchor. Both snapshots stay in this worker.
        private AgentUndoJournal.Plan preview;
        private Integer occurrence;
        private JSONObject ordered;
        private int[] approvedOrder;
        String beforeLabel,afterLabel;
        int firstUpcoming;
        private String describe(List<Song> tracks,int at){
            if(at<0)return "队首";
            if(at>=tracks.size())return "队尾";
            Song song=tracks.get(at);
            return "#"+(at+1)+" "+song.title+" · "+song.artist;
        }
        Destination previewIfAnchored(int row,boolean requested)throws Exception{
            if(!"add_to_queue".equals(tool)||kind!=null&&kind!=ChoiceKind.ANCHOR
                    ||!requested&&original.getJSONArray("song_refs").length()<2)return this;
            AgentQueuePlacement.Intent goal=AgentQueuePlacement.interpret(musicGoal,titles(queue));
            boolean after=goal.kind==AgentQueuePlacement.Kind.NAMED_AFTER;
            if(!after&&goal.kind!=AgentQueuePlacement.Kind.NAMED_BEFORE)return this;
            if(!current())throw new IllegalArgumentException("队列已变化，请重新预览，没有写入");
            int at=kind==ChoiceKind.ANCHOR?checkedChoice(original,options.getJSONObject(row),musicGoal,anchor.snapshot):
                    matchingAnchors(queue,goal).get(0);
            AgentUndoJournal.Plan plan=prepareQueue(tool,original,kind==ChoiceKind.ANCHOR?at:null);
            int start=plan.receipt.getInt("insert_index"),count=plan.selected.size();
            if(mode!=0||start<=plan.active||!cursorMatches(env.agentPlaybackState(),queue)||!current())
                throw new IllegalArgumentException("请使用顺序播放，并选择位于当前歌曲之后的待播位置。没有修改队列或模式。");
            Destination card=new Destination(tool,original,ChoiceKind.PREVIEW,"待播预览",true,null,null,null);
            card.preview=plan;
            card.occurrence=at;
            card.firstUpcoming=start-plan.active;
            int gap=after?at+1:at;
            card.beforeLabel=describe(queue,gap-1)+"  →  "+describe(queue,gap);
            card.afterLabel=describe(plan.after,start-1)+"  →  "+count+" 首  →  "+describe(plan.after,start+count);
            for(Song track:plan.selected){
                int old=AgentUndoJournal.indexOf(queue,track.key());
                String label=track.title+" · "+track.artist+(old<0?"":" · 原 #"+(old+1));
                card.options.put(new JSONObject().put("label",label));
            }
            return card;
        }
        void approveOrder(int[] order)throws Exception{
            if(preview==null||ordered!=null||order.length!=preview.selected.size()||!current())
                throw new IllegalArgumentException("待播预览失效，没有修改队列，请重新预览");
            JSONArray refs=original.getJSONArray("song_refs"),approved=new JSONArray();
            boolean[] seen=new boolean[order.length];
            for(int index:order){
                if(index<0||index>=seen.length||seen[index])throw new IllegalArgumentException("顺序无效或重复");
                seen[index]=true;approved.put(refs.getString(index));
            }
            // No model-supplied position survives an explicit native placement.
            ordered=new JSONObject().put("song_refs",approved);
            approvedOrder=order.clone();
        }
        JSONObject expectedPreview(JSONObject args)throws Exception{
            if(preview==null||ordered==null||!current()||!canonicalArguments(args).equals(canonicalArguments(ordered)))
                throw new IllegalArgumentException("位置或来源有变化，未应用旧预览");
            AgentUndoJournal.Plan actual=prepareQueue(tool,args,occurrence);
            int start=preview.receipt.getInt("insert_index");
            List<Song> projected=new ArrayList<>(preview.after);
            for(int i=0;i<approvedOrder.length;i++)projected.set(start+i,preview.selected.get(approvedOrder[i]));
            if(actual.selected.size()!=preview.selected.size()||!sameRecordings(projected,actual.after)
                    ||!sameRecordings(queue,actual.before)||actual.initialIndex!=cursor||actual.active!=preview.active
                    ||!cursorMatches(env.agentPlaybackState(),queue)||!current())
                throw new IllegalArgumentException("当前播放或目标顺序已变化，未应用旧预览");
            actual.requiredPlayMode=mode;
            actual.receipt.put("requested_upcoming_number",firstUpcoming).put("preview_approved",true);
            // Same write-ahead journal, guard inside the UI dispatch, native
            // postcondition and undo as direct queue placement.
            JSONObject expected=actual.expected();
            prepared.set(new Prepared(tool+":"+canonicalArguments(args),actual,null));
            return expected;
        }
        boolean usesQueue(){return queue!=null;}
        boolean current(){
            if(queue!=null){
                if(!sameRecordings(queue,env.agentQueueSnapshot()))return false;
                if("add_to_queue".equals(tool)){
                    JSONObject state=env.agentPlaybackState();
                    if(cursor!=state.optInt("queue_index",-1)||mode!=state.optInt("play_mode",0))return false;
                }
            }
            if(lists!=null){
                List<ImportedPlaylist> actual=playlistMatches(selector,false);
                if(lists.size()!=actual.size())return false;
                for(int i=0;i<lists.size();i++){
                    ImportedPlaylist a=lists.get(i),b=actual.get(i);
                    if(!a.id.equals(b.id)||!a.name.equals(b.name)||!a.source.equals(b.source)
                            ||a.importedAt!=b.importedAt||!sameRecordings(a.songs,b.songs))return false;
                }
            }
            return true;
        }
        JSONObject resolve(int row)throws Exception{
            if(kind==ChoiceKind.PREVIEW){
                if(ordered==null)throw new IllegalArgumentException("预览尚未确认");
                return new JSONObject(ordered.toString());
            }
            if(kind!=null&&(row<0||row>=options.length()))throw new IllegalArgumentException("选择不在本轮候选范围内");
            if(kind==ChoiceKind.POSITION||kind==ChoiceKind.SHORT_POSITION){
                // Drop ALL provider positional defaults. A chosen tail must not be
                // silently overridden by a provider's guessed index or anchor.
                return new JSONObject().put("song_refs",original.getJSONArray("song_refs"))
                        .put("position",options.getJSONObject(row).getString("value"));
            }
            JSONObject resolved=new JSONObject(original.toString());
            if(lists!=null)resolved.put("playlist",pinnedId!=null?pinnedId:lists.get(kind==null?0:row).id);
            return resolved;
        }
        JSONObject expectedShortPosition(JSONObject args,int row)throws Exception{
            if(kind!=ChoiceKind.SHORT_POSITION||!current())
                throw new IllegalArgumentException("队列或播放位置已变化，旧选项未执行");
            String position=options.getJSONObject(row).getString("value");
            if(!canonicalArguments(args).equals(canonicalArguments(resolve(row))))
                throw new IllegalArgumentException("确认选项与计划不一致");
            return expectedWrite(tool,args,position);
        }
        JSONObject expectedAnchor(int row)throws Exception{
            return expectedConfirmedQueueAnchor(original,options.getJSONObject(row),musicGoal,anchor.snapshot);
        }
        JSONObject commitAnchor(int row)throws Exception{
            return confirmedQueueAnchor(original,options.getJSONObject(row),musicGoal,anchor.snapshot,currentChoiceGuard());
        }
    }

    /** Reject name collisions before writing. A returned list (or an old
     * playlist with the same name) is not proof of a new local object. */
    private JSONObject createLocalPlaylist(String name)throws Exception{
        ImportedPlaylist[] observed={null};
        String[] refused={null};
        if(!runWhileCurrent(()->{
            java.util.Set<String> before=new java.util.HashSet<>();
            for(ImportedPlaylist p:env.agentPlaylists()){
                if(p==null||p.id.isEmpty()||!before.add(p.id)){refused[0]="歌单标识异常，未创建";return;}
                if(name.equalsIgnoreCase(p.name)){refused[0]="已有同名歌单《"+name+"》，未重复创建或修改";return;}
            }
            // The existing LibraryStore uses a millisecond-based local ID.
            if(before.contains("local:"+System.currentTimeMillis())){refused[0]="新歌单标识冲突，请重试";return;}
            try {env.agentCreatePlaylist(name);}
            catch(IllegalArgumentException uncertain){throw new IllegalStateException("新建结果未核实，未重试",uncertain);}
            List<ImportedPlaylist> after=env.agentPlaylists();
            if(after.size()!=before.size()+1)return;
            ImportedPlaylist found=null;
            java.util.Set<String> seen=new java.util.HashSet<>();
            for(ImportedPlaylist p:after){
                if(p==null||p.id.isEmpty()||!seen.add(p.id))return;
                if(before.remove(p.id))continue;
                if(found!=null||!name.equals(p.name)||!"local".equals(p.source)||!p.songs.isEmpty())return;
                found=p;
            }
            if(before.isEmpty())observed[0]=found;
        }))return AgentUndoJournal.declined("任务已变化，未创建歌单");
        if(refused[0]!=null)return AgentUndoJournal.declined(refused[0]);
        if(observed[0]==null)return fail("没有回读到唯一的新歌单，不会重复创建").put("status","unconfirmed");
        return ok().put("verified",true).put("object_id",observed[0].id)
                .put("created_at",observed[0].importedAt).put("playlist",playlistSummary(observed[0]));
    }

    /** Only actual same-name, writable local lists are eligible for a themed
     * selection. A provider-supplied ID or an imported list cannot grant access. */
    List<ImportedPlaylist> draftTargets(String name){
        List<ImportedPlaylist> result=playlistMatches(name,true);
        for(ImportedPlaylist p:result)if(!name.isEmpty()&&!name.equalsIgnoreCase(p.name))
            throw new IllegalArgumentException("歌单名称与其他歌单标识冲突，未修改");
        if(!result.isEmpty()){
            result.removeIf(p->!"local".equals(p.source)||p.name.trim().isEmpty());
            if(result.isEmpty()&&!name.isEmpty())throw new IllegalArgumentException("同名歌单不是本地创建的，未向导入歌单写入");
        }
        return result;
    }

    /** Compact, ordered proof of all recordings, not just the first page of
     * public get_playlist. Reading it cannot evict the picker song_refs. */
    static String sequenceDigest(List<Song> songs)throws Exception{
        return AgentUndoJournal.fingerprint(null,"",songs);
    }
    List<Song> approvedRecordings(JSONArray refs)throws Exception{
        return checkedRefs(new JSONObject().put("song_refs",refs),"song_refs",20);
    }
    JSONObject readDraftPlaylist(String id,String name)throws Exception{
        for(ImportedPlaylist p:draftTargets(name))if(p.id.equals(id))
            return ok().put("verified",true).put("object_id",p.id).put("playlist",playlistSummary(p))
                    .put("created_at",p.importedAt).put("order_digest",sequenceDigest(p.songs));
        return fail("原歌单已变化，不会转向其他歌单");
    }
    Destination draftDestination(JSONObject args,String name,long importedAt,String before)throws Exception{
        List<ImportedPlaylist> lists=playlistMatches(name,true);
        for(ImportedPlaylist p:lists){
            if(!p.id.equals(args.optString("playlist")))continue;
            if(!p.name.equals(name)||!"local".equals(p.source)||p.importedAt!=importedAt
                    ||!sequenceDigest(p.songs).equals(before))break;
            Destination target=new Destination("add_songs_to_playlist",args,null,"",false,name,lists,null);
            target.pinnedId=p.id;
            return target;
        }
        throw new IllegalArgumentException("歌单内容或标识已变化，未添加歌曲");
    }

    private static final Pattern NAMED_LIST=Pattern.compile(
            "歌单\\s*(?:名为|叫作?|是|为)?\\s*[《「“]([^》」”]+)[》」”]|[《「“]([^》」”]+)[》」”]\\s*(?:这个|的)?歌单");
    private static final Pattern RENAME_TO=Pattern.compile("(?:改名|重命名)(?:为|成|叫)?\\s*[《「“]([^》」”]+)[》」”]");
    private String targetSelector(String tool,JSONObject args){
        String suggested=args.optString("playlist","").trim();
        if("rename_playlist".equals(tool)){
            String next=args.optString("new_name","").trim();
            Matcher requested=RENAME_TO.matcher(musicGoal);
            String[] clause=musicGoal.split("(?:改名|重命名)(?:为|成|叫)?",2);
            String literal=clause.length<2?"":clause[1].split("[,，。!！;；]|(?:然后|接着|并且|再)设置",2)[0].trim();
            if(next.isEmpty()||!(requested.find()?requested.group(1).trim():literal).equals(next))
                throw new IllegalArgumentException("新歌单名与请求不一致");
        }
        Matcher named=NAMED_LIST.matcher(musicGoal);
        if(named.find())return named.group(1)==null?named.group(2).trim():named.group(1).trim();
        // A provider ID is only a search hint. It never selects one duplicate on
        // behalf of the user; a missing target gets a native list, not a guess.
        String targetText=musicGoal.split("(?:重命名|改名)(?:为|成|叫)",2)[0];
        String exact="";
        for(ImportedPlaylist list:env.agentPlaylists()){
            if(list==null||list.name.isEmpty())continue;
            String text=targetText.trim();
            boolean namedByUser=text.endsWith("歌单"+list.name)||text.endsWith(list.name+"歌单");
            boolean namedById=!suggested.isEmpty()&&suggested.equals(list.id)
                    &&(text.endsWith("歌单"+list.id)||text.endsWith("ID:"+list.id)||text.endsWith("ID："+list.id));
            if(namedByUser||namedById){
                String match=namedById?list.id:list.name;
                if(!exact.isEmpty()&&!exact.equals(match))return "";
                exact=match;
            }
        }
        return exact;
    }
    private List<ImportedPlaylist> playlistMatches(String selector,boolean freeze){
        List<ImportedPlaylist> matches=new ArrayList<>();
        java.util.Set<String> ids=new java.util.HashSet<>();
        boolean named=NAMED_LIST.matcher(musicGoal).find();
        for(ImportedPlaylist p:env.agentPlaylists()){
            if(p==null||p.id.trim().isEmpty())continue;
            if(!ids.add(p.id))throw new IllegalArgumentException("歌单标识重复，无法安全选择");
            if(!selector.isEmpty()&&!selector.equalsIgnoreCase(p.name)&&(named||!selector.equals(p.id)))continue;
            matches.add(freeze?new ImportedPlaylist(p.id,p.name,p.source,p.songs,p.importedAt):p);
        }
        if(matches.size()>100)throw new IllegalArgumentException("候选歌单过多，请指定准确名称");
        return matches;
    }

    /** Null kind means the user's goal already fixes the destination. In that case
     * keep the stamp for commit, without showing a redundant confirmation. */
    Destination destination(String tool,JSONObject args,boolean fromQueue,ChoiceKind refresh)throws Exception{
        if(!"add_to_queue".equals(tool)&&!(tool.endsWith("playlist")&&args.has("playlist")&&isMutation(tool,args)))return null;
        String error=validateArguments(tools.get(tool).parameters,args);
        if(error!=null)throw new IllegalArgumentException(error);
        if(!"add_to_queue".equals(tool)){
            String selector=targetSelector(tool,args);
            List<ImportedPlaylist> lists=playlistMatches(selector,true);
            if(lists.isEmpty())throw new IllegalArgumentException("没有找到指定歌单，未执行操作");
            if(selector.isEmpty()&&"delete_playlist".equals(tool))throw new IllegalArgumentException("删除前请明确指定歌单");
            boolean pick=refresh==ChoiceKind.PLAYLIST||selector.isEmpty()||lists.size()>1;
            String label=switch(tool){
                case "rename_playlist" -> "选择要改名的歌单";case "remove_songs_from_playlist" -> "选择要移除歌曲的歌单";
                case "delete_playlist" -> "选择要删除的歌单";case "play_playlist" -> "选择要播放的歌单";
                case "reorder_playlist" -> "选择要调整顺序的歌单";default -> "选择要加入的歌单";
            };
            return new Destination(tool,args,pick?ChoiceKind.PLAYLIST:null,label,fromQueue,selector,lists,null);
        }
        List<Song> before=env.agentQueueSnapshot();
        checkQueueRead(before);
        List<Song> selected=checkedRefs(args,"song_refs",20);
        if(lastReadCursor<0||lastReadCursor>=before.size())throw new IllegalArgumentException("请先确认当前曲目，未改变播放状态");
        for(Song song:selected)if(before.get(lastReadCursor).key().equals(song.key()))
            throw new IllegalArgumentException("不能把当前曲目加到待播位置");
        AgentQueuePlacement.Intent want=AgentQueuePlacement.interpret(musicGoal,titles(before));
        if(want.kind==AgentQueuePlacement.Kind.UPCOMING&&lastReadMode==0){
            int pending=unselectedUpcoming(before,selected,lastReadCursor);
            if(want.number>pending+1){
                String where="待播第 "+want.number+" 首放不下：当前曲目后仅有 "+pending+" 首其他待播，选择新的位置";
                return new Destination(tool,args,ChoiceKind.SHORT_POSITION,where,true,null,null,null,pending);
            }
        }
        if(want.kind==AgentQueuePlacement.Kind.UNSPECIFIED)
            return new Destination(tool,args,ChoiceKind.POSITION,"选择加入队列的位置",true,null,null,null);
        if(want.kind==AgentQueuePlacement.Kind.NAMED_AFTER||want.kind==AgentQueuePlacement.Kind.NAMED_BEFORE){
            List<Integer> matches=matchingAnchors(before,want);
            if(matches.size()>1||refresh==ChoiceKind.ANCHOR){
                boolean after=want.kind==AgentQueuePlacement.Kind.NAMED_AFTER;
                pendingAnchor=new AnchorChoice(musicGoal,args,before,matches,after);
                return new Destination(tool,args,ChoiceKind.ANCHOR,after?"在哪一首歌后面插入":"在哪一首歌前面插入",true,null,null,pendingAnchor);
            }
        }
        return new Destination(tool,args,null,"",true,null,null,null);
    }
    private static int unselectedUpcoming(List<Song> queue,List<Song> selected,int cursor){
        java.util.Set<String> selectedKeys=new java.util.HashSet<>(queueKeys(selected));
        int pending=0;
        for(int i=cursor+1;i<queue.size();i++)if(!selectedKeys.contains(queue.get(i).key()))pending++;
        return pending;
    }
    private static List<Integer> matchingAnchors(List<Song> before,AgentQueuePlacement.Intent want){
        List<Integer> matches=new ArrayList<>(),qualified=new ArrayList<>();
        for(int i=0;i<before.size();i++){
            Song row=before.get(i);
            if(AgentQueuePlacement.sameTitle(want.title,row.title)){
                matches.add(i);
                if(AgentQueuePlacement.namesArtist(want.qualifier,row.artist))qualified.add(i);
            }
        }
        if(!qualified.isEmpty())return qualified;
        if(AgentQueuePlacement.explicitlyNamesArtist(want.qualifier))
            throw new IllegalArgumentException("队列中没有与指定歌手和曲名都一致的锚点，未修改");
        if(matches.isEmpty())throw new IllegalArgumentException("当前队列中找不到指定锚点");
        return matches;
    }

    private static final class Prepared {
        final String signature;
        final AgentUndoJournal.Plan plan;
        final String rejection;
        JSONObject choice;
        Prepared(String signature,AgentUndoJournal.Plan plan,String rejection){
            this.signature=signature;this.plan=plan;this.rejection=rejection;
        }
    }

    private static boolean managedEdit(String name,JSONObject args) {
        return switch(name){
            case "add_to_queue","add_songs_to_playlist","remove_songs_from_playlist","rename_playlist",
                 "reorder_playlist","undo_last_music_action" -> true;
            case "edit_play_queue" -> !"play_at".equalsIgnoreCase(args.optString("action","").trim());
            case "build_smart_queue" -> args.optBoolean("apply",false);
            default -> false;
        };
    }

    /** Prepare once: a subsequent execute uses precisely the selected recordings and target. */
    JSONObject expectedWrite(String name,JSONObject args) throws Exception {return expectedWrite(name,args,null);}
    private JSONObject expectedWrite(String name,JSONObject args,String approvedShortPosition) throws Exception {
        prepared.remove();
        if(!managedEdit(name,args))return new JSONObject();
        String signature=name+":"+canonicalArguments(args);
        try{
            String error=validateArguments(tools.get(name).parameters,args);
            if(error!=null)throw new IllegalArgumentException(error);
            AgentUndoJournal.Plan p=approvedShortPosition==null?prepare(name,args):
                    prepareQueue(name,args,null,approvedShortPosition);
            JSONObject expected=p.expected();
            prepared.set(new Prepared(signature,p,null));
            return expected;
        }catch(InterruptedException e){ Thread.currentThread().interrupt();throw e; }
        catch(AnchorChoice choice){pendingAnchor=choice;Prepared cached=new Prepared(signature,null,choice.getMessage());cached.choice=choice.reply();prepared.set(cached);return new JSONObject();}
        catch(Exception e){
            prepared.set(new Prepared(signature,null,e.getMessage()==null?"无法核实编辑目标":e.getMessage()));
            return new JSONObject();
        }
    }

    boolean reconciled(JSONObject expected) { return journal.reconciled(expected); }

    private JSONObject runEdit(String name,JSONObject args) throws Exception {
        String signature=name+":"+canonicalArguments(args);
        Prepared candidate=prepared.get();
        prepared.remove();
        AgentUndoJournal.Plan p;
        if(candidate!=null&&signature.equals(candidate.signature)) {
            if(candidate.plan==null)return candidate.choice!=null?candidate.choice:AgentUndoJournal.declined(candidate.rejection);
            p=candidate.plan;
        } else {
            try { p=prepare(name,args); }
            catch(InterruptedException e){Thread.currentThread().interrupt();throw e;}
            catch(AnchorChoice choice){pendingAnchor=choice;return choice.reply();}
            catch(Exception e){return AgentUndoJournal.declined(e.getMessage());}
        }
        if(Thread.currentThread().isInterrupted())throw new InterruptedException();
        return finishMusicEdit(p);
    }
    private JSONObject finishMusicEdit(AgentUndoJournal.Plan p)throws Exception{
        if(Thread.currentThread().isInterrupted())throw new InterruptedException();
        String name=p.tool;
        if(p.currentChoice==null)p.currentChoice=currentChoiceGuard();
        JSONObject result=journal.commit(p);
        if(!result.optBoolean("verified",false))return result;
        if(p.list==null){
            List<Song> after=env.agentQueueSnapshot();
            if(!sameRecordings(p.after,after))return fail("提交后队列再次变化，请先重新核实").put("status","unconfirmed");
            if(p.requiredPlayMode>=0&&!p.selected.isEmpty()){
                // Independently measure the gap from the live player after commit.
                // A matching queue digest alone is insufficient if the cursor moved.
                JSONObject live=env.agentPlaybackState();
                int cursor=live.optInt("queue_index",-1);
                int first=AgentUndoJournal.indexOf(after,p.selected.get(0).key());
                if(!cursorMatches(live,after)||cursor!=p.active||live.optInt("play_mode",0)!=p.requiredPlayMode
                        ||first-cursor!=p.receipt.optInt("requested_upcoming_number",-1))
                    return fail("提交后播放位置或待播顺序已变化，未能核验原目标。不会重复添加。").put("status","unconfirmed");
                result.put("first_upcoming_number",first-cursor).put("first_track_number",first+1)
                        .put("current_track_number",cursor+1).put("last_track_number",first+p.selected.size());
            }
            if(p.selected.size()==1&&result.has("first_upcoming_number"))
                result.put("placed_song_ref",songWithRef(p.selected.get(0)).getString("song_ref"));
            lastQueueRecordings=new ArrayList<>(after);lastReadCursor=p.active;
            result.put("queue",songsWithRefs(after,100));
        }else{
            ImportedPlaylist after=findPlaylistIn(env.agentPlaylists(),p.list.id);
            if(after==null || !sameQueue(after.songs,p.after) || !p.targetName.equals(after.name))
                return fail("提交后歌单再次变化，请重新核实").put("status","unconfirmed");
            result.put("playlist","reorder_playlist".equals(name)?playlistDetail(after):playlistSummary(after));
        }
        return result;
    }

    private AgentUndoJournal.Plan prepare(String tool,JSONObject args) throws Exception {
        if("undo_last_music_action".equals(tool))return journal.undo();
        if(tool.endsWith("playlist"))return preparePlaylist(tool,args);
        return prepareQueue(tool,args);
    }

    // The worker hands a single-use generation guard to the native commit. A close/new
    // conversation while the main looper is busy must still be noticed inside the edit.
    private final ThreadLocal<java.util.function.BooleanSupplier> choiceGuard=new ThreadLocal<>();
    void choiceGuard(java.util.function.BooleanSupplier guard){if(guard==null)choiceGuard.remove();else choiceGuard.set(guard);}
    private java.util.function.BooleanSupplier currentChoiceGuard(){
        java.util.function.BooleanSupplier guard=choiceGuard.get();return guard==null?()->true:guard;
    }
    private boolean runWhileCurrent(Runnable edit){
        java.util.function.BooleanSupplier active=currentChoiceGuard();
        boolean[] invoked={false};
        env.agentRunMusicEdit(()->{if(active.getAsBoolean()){invoked[0]=true;edit.run();}});
        return invoked[0];
    }
    boolean confirmedFavorites(JSONArray refs)throws Exception{
        List<Song> now=env.agentStoredFavorites();
        if(!queueKeys(now).equals(lastFavoriteRead)||refs==null||refs.length()==0)return false;
        for(Song chosen:approvedRecordings(refs)){
            boolean found=false;
            for(Song saved:now)if(sameRecording(chosen,saved)){found=true;break;}
            if(!found)return false;
        }
        return true;
    }
    boolean favoritesContain(JSONArray keys){
        List<String> saved=queueKeys(env.agentStoredFavorites());
        if(keys==null||keys.length()==0)return false;
        for(int i=0;i<keys.length();i++)if(!saved.contains(keys.optString(i)))return false;
        return true;
    }
    private JSONObject saveFavorites(JSONObject args)throws Exception{
        List<Song> selected=checkedRefs(args,"song_refs",20);
        List<Song> before=env.agentStoredFavorites();
        if(!queueKeys(before).equals(lastFavoriteRead))return AgentUndoJournal.declined("收藏已变化，请先重新核对");
        List<Song> added=new ArrayList<>(),after=new ArrayList<>();
        for(Song song:selected)if(!lastFavoriteRead.contains(song.key()))added.add(song);
        after.addAll(added);after.addAll(before);
        java.util.function.BooleanSupplier live=currentChoiceGuard();
        boolean[] applied={false};
        env.agentRunMusicEdit(()->{
            if(!live.getAsBoolean()||!sameQueue(before,env.agentStoredFavorites()))return;
            if(lastQueueRecordings!=null&&!sameRecordings(lastQueueRecordings,env.agentQueueSnapshot()))return;
            if(!added.isEmpty())env.agentSaveFavorites(after,added);
            applied[0]=true;
        });
        if(!applied[0])return AgentUndoJournal.declined("收藏或来源列表已变化，未写入");
        if(!sameQueue(after,env.agentStoredFavorites()))
            return fail("未能从本机收藏核验全部曲目和顺序").put("status","unconfirmed");
        return ok().put("verified",true).put("source","local_favorites").put("requested",selected.size())
                .put("added_count",added.size()).put("existing_count",selected.size()-added.size())
                .put("tracks",songsWithRefs(selected,20));
    }

    private static boolean cursorMatches(JSONObject playback,List<Song> rows){
        int cursor=playback.optInt("queue_index",-1);
        JSONObject active=playback.optJSONObject("song");
        return playback.optBoolean("connected")&&cursor>=0&&cursor<rows.size()
                &&active!=null&&rows.get(cursor).key().equals(active.optString("key"))
                &&playback.optInt("queue_size",rows.size())==rows.size();
    }

    /** Use the complete fresh queue, not the first 100 rows shown to a provider. */
    JSONObject checkPlacement(JSONObject read,String ref,int previous)throws Exception{
        Song chosen=songRefs.get(ref);
        if(chosen==null)return fail("无法确认旧回执中的录音，未改动队列。");
        if(lastQueueRecordings==null||!cursorMatches(read.getJSONObject("playback"),lastQueueRecordings)
                ||lastReadMode!=0||!sameRecordings(lastQueueRecordings,env.agentQueueSnapshot()))
            return fail("当前播放位置或顺序不稳定，无法核验待播位置。没有修改队列。");
        int index;
        try{index=AgentUndoJournal.indexOf(lastQueueRecordings,chosen.key());}
        catch(IllegalArgumentException duplicate){return fail("原歌曲在队列中出现多次，无法确认是哪一首。没有修改队列。");}
        if(index<0)return fail("刚才那首歌已不在当前队列，未重新添加。");
        if(!sameRecording(chosen,lastQueueRecordings.get(index)))return fail("队列中的同名歌曲已不是原录音，未改动队列。");
        int now=index-lastReadCursor;
        String actual=now==0?"当前曲目":now<0?"在当前曲目之前":"待播第 "+now+" 首"+(now==1?"（下一首）":"");
        String reply="刚才核验的是待播第 "+previous+" 首。刚重新读取队列，《"+lastQueueRecordings.get(index).title
                +"》现在是队列第 "+(index+1)+" 首，"+actual+"。"+(now!=previous?"位置与上次回执不同。":"")+"这次只核对，没有移动或切歌。";
        return read.put("position_check",reply);
    }

    private JSONObject readQueue() throws Exception {
        List<Song> songs=env.agentQueueSnapshot();
        lastQueueRecordings=new ArrayList<>(songs);
        JSONObject playback=env.agentPlaybackState();lastReadCursor=playback.optInt("queue_index",-1);lastReadMode=playback.optInt("play_mode",0);
        return ok().put("queue",songsWithRefs(songs,100)).put("playback",playback);
    }

    private List<Song> checkedRefs(JSONObject args,String field,int max) {
        JSONArray refs=args.optJSONArray(field);
        List<Song> selected=resolveSongRefs(refs,max);
        if(refs==null||refs.length()==0||refs.length()!=selected.size())
            throw new IllegalArgumentException("歌曲引用无效、重复或超出限制，请重新核对全部目标");
        return selected;
    }

    private void checkQueueRead(List<Song> current) {
        if(lastQueueRecordings==null||!sameRecordings(lastQueueRecordings,current))
            throw new IllegalArgumentException("须先在本轮读取最新队列，旧序号不可用");
    }

    private void confirmAnchor(Song anchor,List<Song> queue) {
        Matcher named=Pattern.compile("《([^》]+)》(?:的)?(?:之后|后面|后)").matcher(musicGoal);
        if(named.find()&&!named.group(1).trim().equalsIgnoreCase(anchor.title.trim())
                &&!AgentTrackMatcher.matches(named.group(1),anchor.title,anchor.artist))
            throw new IllegalArgumentException("锚点与用户指定的歌曲不一致，请重新核对");
        for(Song row:queue){
            if(row.key().equals(anchor.key()) || !row.title.trim().equalsIgnoreCase(anchor.title.trim()))continue;
            if(anchor.artist.trim().isEmpty() || !musicGoal.contains(anchor.artist)
                    || musicGoal.contains(row.artist))
                throw new IllegalArgumentException("有多首同名锚点，请补充歌手或具体序号");
        }
    }

    // This challenge is created only by native queue preflight, never from assistant prose.
    // Selected source refs, the full ordered queue, and permitted occurrences are frozen for
    // this turn. Confirmation consumes the challenge even if it fails its second read.
    private final class AnchorChoice extends IllegalArgumentException {
        final String goal,argsSignature;
        final JSONArray options=new JSONArray(),snapshot=new JSONArray();
        final List<String> keys;
        final long created=System.nanoTime();
        AnchorChoice(String goal,JSONObject args,List<Song> queue,List<Integer> matches,boolean after)throws Exception{
            super("队列中有多条同名记录，请点选具体的锚点");this.goal=goal;argsSignature=canonicalArguments(args);keys=queueKeys(queue);
            if(queue.size()>500||matches.size()>30)throw new IllegalArgumentException("同名候选过多，或队列过长，请明确指定队列序号");
            for(Song s:queue)snapshot.put(new JSONObject().put("key",s.key()));
            for(int i:matches)options.put(songWithRef(queue.get(i)).put("track_number",i+1));
        }
        JSONObject reply()throws Exception{return AgentUndoJournal.declined(getMessage()).put("choice_kind","queue_anchor").put("options",options).put("choice_queue",snapshot);}
    }
    private AnchorChoice pendingAnchor;
    private static int countMatchingKeys(List<Song> before,java.util.Set<String> moving){int n=0;for(Song s:before)if(moving.contains(s.key()))n++;return n;}
    private static List<String> titles(List<Song> songs){List<String> out=new ArrayList<>();for(Song s:songs)out.add(s.title);return out;}
    private static void rejectSelectedAnchor(List<Song> selected,Song anchor){for(Song s:selected)if(anchor.key().equals(s.key()))throw new IllegalArgumentException("不能移动锚点本身");}
    private int checkedChoice(JSONObject args,JSONObject option,String goal,JSONArray queue)throws Exception{
        AnchorChoice choice=pendingAnchor;
        if(choice==null||System.nanoTime()-choice.created>5L*60*1000000000L||!choice.goal.equals(goal)||!musicGoal.equals(goal)
                ||!canonicalArguments(args).equals(choice.argsSignature)||queue==null||queue.length()!=choice.keys.size())
            throw new IllegalArgumentException("选项已失效，请重新读取队列");
        for(int i=0;i<queue.length();i++)if(!choice.keys.get(i).equals(queue.getJSONObject(i).optString("key")))throw new IllegalArgumentException("来源快照不一致");
        if(!choice.keys.equals(queueKeys(env.agentQueueSnapshot())))throw new IllegalArgumentException("队列已变化，旧选项未执行");
        for(int i=0;i<choice.options.length();i++){
            JSONObject allowed=choice.options.getJSONObject(i);
            if(allowed.getInt("track_number")==option.optInt("track_number",-1)&&allowed.getString("key").equals(option.optString("key"))
                    &&allowed.getString("song_ref").equals(option.optString("song_ref")))return allowed.getInt("track_number")-1;
        }
        throw new IllegalArgumentException("选项不在本轮可用锚点中");
    }
    private AgentUndoJournal.Plan confirmedPlan;
    JSONObject expectedConfirmedQueueAnchor(JSONObject args,JSONObject option,String goal,JSONArray queue)throws Exception{
        confirmedPlan=null;
        try{
            int i=checkedChoice(args,option,goal,queue);
            confirmedPlan=prepareQueue("add_to_queue",args,i);
            return confirmedPlan.expected();
        }catch(IllegalArgumentException stale){return new JSONObject();}
    }
    JSONObject confirmedQueueAnchor(JSONObject args,JSONObject option,String goal,JSONArray queue)throws Exception{
        return confirmedQueueAnchor(args,option,goal,queue,()->true);
    }
    JSONObject confirmedQueueAnchor(JSONObject args,JSONObject option,String goal,JSONArray queue,java.util.function.BooleanSupplier current)throws Exception{
        AgentUndoJournal.Plan p=confirmedPlan;
        try{
            int i=checkedChoice(args,option,goal,queue);
            if(p==null)p=prepareQueue("add_to_queue",args,i);
            else if(!p.confirmationKey.equals(i+":"+canonicalArguments(args)))return AgentUndoJournal.declined("确认选项与计划不一致");
            p.currentChoice=current;
            JSONObject result=finishMusicEdit(p);
            try{localState.recordAction("add_to_queue",result);}catch(Exception historyError){android.util.Log.w("LunaxyAgent","Unable to persist action history",historyError);}
            return result;
        }catch(IllegalArgumentException stale){return AgentUndoJournal.declined(stale.getMessage());}
        finally{pendingAnchor=null;confirmedPlan=null;}
    }

    private AgentUndoJournal.Plan prepareQueue(String tool,JSONObject args) throws Exception {return prepareQueue(tool,args,null);}
    private AgentUndoJournal.Plan prepareQueue(String tool,JSONObject args,Integer choiceIndex) throws Exception {
        return prepareQueue(tool,args,choiceIndex,null);
    }
    private AgentUndoJournal.Plan prepareQueue(String tool,JSONObject args,Integer choiceIndex,String approvedShortPosition) throws Exception {
        List<Song> before=env.agentQueueSnapshot();
        JSONObject playback=env.agentPlaybackState();int cursor=playback.optInt("queue_index",-1);
        AgentUndoJournal.Plan p=new AgentUndoJournal.Plan(tool,before,cursor,null);
        if(choiceIndex!=null)p.confirmationKey=choiceIndex+":"+canonicalArguments(args);
        if("edit_play_queue".equals(tool)){
            checkQueueRead(before);
            String action=args.optString("action","").toLowerCase(Locale.ROOT).trim();
            if(cursor<0||cursor>=before.size())throw new IllegalArgumentException("无法核实正在播放的歌曲");
            if("remove".equals(action))p.remove(args.optInt("index",-1));
            else if("move".equals(action)){
                if(AgentQueuePlacement.namedMove(musicGoal)!=null)
                    throw new IllegalArgumentException("指定曲名前后位置需要由当前队列核对，不能直接使用数字索引");
                int from=args.optInt("from",-1),to=args.optInt("to",-1);
                AgentQueuePlacement.Intent goal=AgentQueuePlacement.interpret(musicGoal,titles(before));
                if(goal.kind==AgentQueuePlacement.Kind.UPCOMING){
                    // Do not let generic move(from,to) bypass the requested relative
                    // coordinate or replace an unidentified source with a guess.
                    int source=AgentQueuePlacement.sourceNumber(musicGoal);
                    if(source<=0||source!=from+1||source>before.size())
                        throw new IllegalArgumentException("请明确要移动的队列序号或歌曲，未修改队列");
                    bindUpcoming(p,playback,before,cursor,goal.number);
                    p.place(java.util.Collections.singletonList(before.get(from)),0,goal.number);
                    int first=AgentUndoJournal.indexOf(p.after,before.get(from).key());
                    if(first-p.active!=goal.number)throw new IllegalArgumentException("移动位置不符，未改动队列");
                }else p.move(from,to);
            }
            else throw new IllegalArgumentException("action 仅支持 remove / move / play_at");
            p.receipt.put("action",action).put("removed_count",p.before.size()-p.after.size());
            return p;
        }
        boolean smart="build_smart_queue".equals(tool);
        List<Song> selected;
        if(smart){
            int limit=bounded(args.optInt("limit",6),1,12);
            String style=args.optString("style","").trim();
            if(style.isEmpty())style=tastePrefs.getString("preferred_style","");
            java.util.HashSet<String> known=new java.util.HashSet<>(queueKeys(before));
            List<Song> candidates=smartCandidates(style,limit);
            selected=new ArrayList<>();
            if(candidates!=null)for(Song item:candidates)if(item!=null&&known.add(item.key())){
                selected.add(item);if(selected.size()>=limit)break;
            }
            if(selected.isEmpty())throw new IllegalArgumentException("无可核验的新歌，未写入队列");
            p.receipt.put("requested",limit).put("matched",selected.size()).put("style",style)
                .put("tracks",songsWithRefs(selected,selected.size())).put("applied",true);
        }else{
            selected=checkedRefs(args,"song_refs",20);
            p.receipt.put("requested",selected.size()).put("requested_count",selected.size())
                .put("added",songsWithRefs(selected,selected.size()));
        }
        int explicit=0;
        for(String key:new String[]{"insert_index","after_track_number","before_track_number","upcoming_number","after_song_ref","final_track_number"})
            if(args.has(key))explicit++;
        if(explicit>1)throw new IllegalArgumentException("只能指定一种插入位置");
        if(args.has("insert_index")&&args.optInt("insert_index")<0
                ||args.has("before_track_number")&&args.optInt("before_track_number")<1
                ||args.has("after_track_number")&&args.optInt("after_track_number")<1
                ||args.has("final_track_number")&&args.optInt("final_track_number")<1
                ||args.has("upcoming_number")&&args.optInt("upcoming_number")<1)
            throw new IllegalArgumentException("位置序号无效");
        AgentQueuePlacement.Intent want=AgentQueuePlacement.interpret(musicGoal,titles(before));
        if(explicit>0&&args.has("position")&&!"index".equalsIgnoreCase(args.optString("position"))
                &&want.kind==AgentQueuePlacement.Kind.UNSPECIFIED)
            throw new IllegalArgumentException("插入位置冲突，请只指定一种位置");
        if(!musicGoal.isEmpty())checkQueueRead(before);
        AgentQueuePlacement.NamedMove named=AgentQueuePlacement.namedMove(musicGoal);
        if(named!=null){
            int requested=AgentQueuePlacement.uniqueNamedOccurrence(titles(before),named.source());
            if(smart||selected.size()!=1||!sameRecording(before.get(requested),selected.get(0)))
                throw new IllegalArgumentException("来源曲目与当前队列中指定的歌曲不符，未更改队列");
            if(!cursorMatches(playback,before)||cursor!=lastReadCursor)
                throw new IllegalArgumentException("无法核对当前播放位置，未更改队列");
        }
        int sourceNumber=AgentQueuePlacement.sourceNumber(musicGoal);
        if(sourceNumber>0&&(sourceNumber>before.size()||selected.size()!=1||!before.get(sourceNumber-1).key().equals(selected.get(0).key())))
            throw new IllegalArgumentException("来源曲目与用户指定的队列序号不一致，未修改");
        int slot=-1,upcoming=0,finalNumber=0;
        String position=args.optString("position","next").toLowerCase(Locale.ROOT);
        if(approvedShortPosition!=null){
            // Only a consumed native choice can reach this branch. A model argument never
            // authorizes replacing an explicit ordinal, even if the queue is too short.
            if(!"add_to_queue".equals(tool)||cursor<0||cursor>=before.size()||cursor!=lastReadCursor||
                    playback.optInt("play_mode",0)!=0||want.kind!=AgentQueuePlacement.Kind.UPCOMING||
                    want.number<=unselectedUpcoming(before,selected,cursor)+1||
                    !approvedShortPosition.equals(position)||(!"next".equals(position)&&!"end".equals(position)))
                throw new IllegalArgumentException("待播条件已变化，未执行旧选项");
            p.receipt.put("original_upcoming_number",want.number).put("changed_by_choice",true);
            // Tail is also a relative location here: preserve both playhead and order.
            want=new AgentQueuePlacement.Intent("next".equals(position)?AgentQueuePlacement.Kind.NEXT:
                    AgentQueuePlacement.Kind.UPCOMING,"next".equals(position)?1:
                    unselectedUpcoming(before,selected,cursor)+1,"","");
        }
        // Only use model placement when no destination was independently identified. A default
        // "next"/"end" never overrides an explicit destination in the current user's turn.
        switch(want.kind){
            case NEXT -> {slot=-1;upcoming=1;}
            case END -> slot=-2;
            case UPCOMING -> upcoming=want.number;
            case FINAL -> finalNumber=want.number;
            case AFTER,BEFORE -> {
                if(want.number>before.size())throw new IllegalArgumentException("锚点序号超出当前队列");
                slot=want.kind==AgentQueuePlacement.Kind.AFTER?want.number:want.number-1;
                rejectSelectedAnchor(selected,before.get(want.number-1));
            }
            case NAMED_AFTER,NAMED_BEFORE -> {
                List<Integer> matches=matchingAnchors(before,want);
                int i;
                if(choiceIndex!=null&&matches.contains(choiceIndex))i=choiceIndex;
                else if(matches.size()>1 && !smart){
                    throw new AnchorChoice(musicGoal,args,before,matches,want.kind==AgentQueuePlacement.Kind.NAMED_AFTER);
                }else if(matches.size()>1)throw new IllegalArgumentException("当前队列有多首同名锚点，请从实际队列指定序号");
                else i=matches.get(0);
                Song real=before.get(i);
                if(choiceIndex==null && args.has("after_song_ref")){
                    Song supplied=songRefs.get(args.optString("after_song_ref"));
                    if(supplied==null||!real.key().equals(supplied.key()))throw new IllegalArgumentException("模型的锚点与指定歌曲不一致，请重新核对");
                }
                rejectSelectedAnchor(selected,real);
                slot=want.kind==AgentQueuePlacement.Kind.NAMED_AFTER?i+1:i;
            }
            default -> {
                if(args.has("after_song_ref")){
                    checkQueueRead(before);
                    List<Song> anchors=resolveSongRefs(new JSONArray().put(args.getString("after_song_ref")),1);
                    if(anchors.size()!=1)throw new IllegalArgumentException("锚点引用无效，请先读取当前队列");
                    confirmAnchor(anchors.get(0),before);rejectSelectedAnchor(selected,anchors.get(0));
                    slot=AgentQueuePlacement.anchor(queueKeys(before),anchors.get(0).key());
                }else if(args.has("upcoming_number"))upcoming=args.getInt("upcoming_number");
                else if(args.has("final_track_number"))finalNumber=args.getInt("final_track_number");
                else{
                    if(args.optInt("after_track_number",0)>before.size()||args.optInt("before_track_number",0)>before.size())throw new IllegalArgumentException("锚点序号超出当前队列");
                    slot=AgentQueuePlacement.resolve(position,args.optInt("insert_index",-1),
                            args.optInt("after_track_number",0),args.optInt("before_track_number",0),before.size());
                    if(slot>=0)checkQueueRead(before);
                    if(slot==-1)upcoming=1;
                }
            }
        }
        if(upcoming>0)bindUpcoming(p,playback,before,cursor,upcoming);
        for(Song track:selected){
            int old=AgentUndoJournal.indexOf(before,track.key());
            if(old>=0&&!sameRecording(before.get(old),track))
                throw new IllegalArgumentException("队列里有同名但来源不同的录音，请先确认，不会替换或重复添加");
        }
        if(finalNumber>0){
            java.util.Set<String> moving=new java.util.HashSet<>(queueKeys(selected));
            int keepCount=0;slot=before.size();
            for(int i=0;i<before.size();i++){
                if(moving.contains(before.get(i).key()))continue;
                if(keepCount++==finalNumber-1){slot=i;break;}
            }
            if(finalNumber>before.size()-countMatchingKeys(before,moving)+1)throw new IllegalArgumentException("目标最终位置超出队列，未改动");
        }
        p.place(selected,slot<0?before.size():slot,upcoming);
        int first=AgentUndoJournal.indexOf(p.after,selected.get(0).key());
        // Independent postconditions for the user's actual coordinate and the entire batch.
        if(upcoming>0&&first-p.active!=upcoming||finalNumber>0&&first+1!=finalNumber)throw new IllegalArgumentException("目标位置核对失败，未改动队列");
        for(int i=0;i<selected.size();i++)if(first+i>=p.after.size()||!p.after.get(first+i).key().equals(selected.get(i).key()))throw new IllegalArgumentException("批量歌曲顺序不符，未改动队列");
        if(named!=null){
            int anchor=AgentQueuePlacement.uniqueNamedOccurrence(titles(p.after),named.anchor());
            int distance=named.direction()==AgentQueuePlacement.Kind.NAMED_BEFORE?-1:1;
            if(first-anchor!=distance||p.after.size()!=before.size()
                    ||!sameRecording(before.get(cursor),p.after.get(p.active)))
                throw new IllegalArgumentException("未核对到指定前后顺序或原播放歌曲，未改动队列");
        }
        p.receipt.put("position",upcoming>0?"upcoming":slot==-2?"end":"index")
            .put("insert_index",first).put("first_track_number",first+1).put("last_track_number",first+selected.size())
            .put("current_track_number",p.active+1).put("added_count",p.after.size()-p.before.size())
            .put("placed_count",selected.size());
        if(first>p.active)p.receipt.put("first_upcoming_number",first-p.active);
        return p;
    }

    private void bindUpcoming(AgentUndoJournal.Plan p,JSONObject playback,List<Song> before,int cursor,int upcoming)throws Exception{
        if(lastQueueRecordings!=null&&lastReadCursor!=cursor)throw new IllegalArgumentException("正在播放的曲目已变化，请先重读队列再按待播位置插入");
        int mode=playback.optInt("play_mode",0);
        if(mode!=0)throw new IllegalArgumentException(mode==1?"当前是随机播放，待播顺序不固定；未更改队列或模式。可先切到顺序播放，或指定列表绝对位置。":"当前是单曲循环，无法保证待播顺序；未更改队列或模式。可先切到顺序播放，或指定列表绝对位置。");
        if(!cursorMatches(playback,before))throw new IllegalArgumentException("未核对到当前歌曲，未改动队列");
        p.requiredPlayMode=mode;
        p.receipt.put("requested_upcoming_number",upcoming);
    }

    private AgentUndoJournal.Plan preparePlaylist(String tool,JSONObject args) throws Exception {
        ImportedPlaylist list=findPlaylist(args.optString("playlist",""));
        if(list==null)throw new IllegalArgumentException("歌单不存在或名称不唯一，请先确认准确名称或 ID");
        AgentUndoJournal.Plan p=new AgentUndoJournal.Plan(tool,list.songs,-1,list);
        if("rename_playlist".equals(tool)){
            p.targetName=args.getString("new_name").trim();
            if(p.targetName.isEmpty())throw new IllegalArgumentException("新名称不能为空");
            p.receipt.put("action","rename");
            return p;
        }
        java.util.Set<String> oldKeys=new java.util.HashSet<>(queueKeys(list.songs));
        if(oldKeys.size()!=list.songs.size())throw new IllegalArgumentException("歌单含重复歌曲，请先核对具体录音");
        if("reorder_playlist".equals(tool)){
            p.selected=checkedRefs(args,"ordered_song_refs",100);
            if(!oldKeys.containsAll(queueKeys(p.selected)))throw new IllegalArgumentException("有歌曲已不在此歌单");
            p.after.clear();
            p.after.addAll(mergePlaylistOrder(list.songs,p.selected));
            p.receipt.put("action","reorder");
            return p;
        }
        boolean adding="add_songs_to_playlist".equals(tool);
        if(args.has("song_refs")==args.has("song_queries"))throw new IllegalArgumentException("请选择 song_refs 或 song_queries 其中一种");
        p.selected=args.has("song_refs")?checkedRefs(args,"song_refs",adding?20:30):
                querySongs(args.getJSONArray("song_queries"),adding,list.songs);
        if(adding){
            p.after.clear();
            for(Song song:p.selected)if(!oldKeys.contains(song.key()))p.after.add(song);
            p.receipt.put("added_count",p.after.size()).put("already_present_count",p.selected.size()-p.after.size())
                .put("added",songsWithRefs(p.selected,p.selected.size()));
            p.after.addAll(list.songs);
        }else{
            java.util.Set<String> keys=new java.util.HashSet<>(queueKeys(p.selected));
            if(!oldKeys.containsAll(keys))throw new IllegalArgumentException("待移除歌曲已不在该歌单");
            p.after.removeIf(song->keys.contains(song.key()));
            p.receipt.put("removed_count",keys.size()).put("removed",songsWithRefs(p.selected,p.selected.size()));
        }
        return p;
    }

    private List<Song> querySongs(JSONArray queries,boolean adding,List<Song> playlist) throws Exception {
        if(queries.length()==0||queries.length()>12)throw new IllegalArgumentException("一次可编辑 1 至 12 首");
        List<java.util.concurrent.Future<List<Song>>> jobs=new ArrayList<>();
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(15500);
        List<Song> selected=new ArrayList<>();
        try{
            for(int i=0;i<queries.length();i++){
                String query=queries.getString(i).trim();
                if(query.isEmpty()||query.length()>120)throw new IllegalArgumentException("歌曲查询格式不正确");
                if(adding)jobs.add(PLAYLIST_LOOKUP.submit(()->env.agentSearchCatalog(query,12)));
            }
            for(int i=0;i<queries.length();i++){
                String query=queries.getString(i).trim();
                List<Song> candidates=adding?jobs.get(i).get(Math.max(1,deadline-System.nanoTime()),
                        java.util.concurrent.TimeUnit.NANOSECONDS):playlist;
                Song found=null;
                if(candidates!=null)for(Song candidate:candidates){
                    if(candidate==null||(!AgentTrackMatcher.matches(query,candidate.title,candidate.artist)
                            &&(adding||!query.equalsIgnoreCase(candidate.title))))continue;
                    if(found!=null&&!candidate.key().equals(found.key()))
                        throw new IllegalArgumentException("有多首同名录音，请确认歌手或具体引用："+query);
                    found=candidate;
                }
                if(found==null||AgentUndoJournal.indexOf(selected,found.key())>=0)
                    throw new IllegalArgumentException("歌曲重复或无法核对，整批未写入："+query);
                selected.add(found);
            }
            return selected;
        }finally{
            for(java.util.concurrent.Future<List<Song>> job:jobs)if(!job.isDone())job.cancel(true);
        }
    }


    // Song.key() intentionally merges providers and rounds durations. That is useful
    // for canonical playback identity, but cannot distinguish two selectable recordings.
    static boolean sameRecording(Song a,Song b){
        return a!=null&&b!=null&&(a==b||a.source.equals(b.source)&&a.sourceId.equals(b.sourceId)
                &&a.durationMs==b.durationMs&&a.album.equals(b.album)&&a.artist.equals(b.artist)&&a.title.equals(b.title));
    }
    private static boolean sameRecordings(List<Song> a,List<Song> b){
        if(a==null||b==null||a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++)if(!sameRecording(a.get(i),b.get(i)))return false;
        return true;
    }
    private static boolean sameQueue(List<Song> a,List<Song> b){
        if(a==null||b==null||a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++){
            Song x=a.get(i),y=b.get(i);
            if(x==null||y==null||!x.key().equals(y.key()))return false;
        }
        return true;
    }

    private void add(String name, String description, JSONObject params, Runner runner) {
        tools.put(name, new Tool(name, description, params, runner));
    }

    public JSONArray openAiDefinitions() throws Exception {
        JSONArray out = new JSONArray();
        for (Tool tool : tools.values()) {
            out.put(new JSONObject().put("type", "function").put("function",
                    new JSONObject().put("name", tool.name).put("description", tool.description).put("parameters", tool.parameters)));
        }
        return out;
    }

    public String execute(String name, JSONObject args) {
        Tool tool = tools.get(name);
        if (tool == null) return fail("未知工具: " + name).toString();
        JSONObject input = args == null ? new JSONObject() : args;
        try {
            String problem = validateArguments(tool.parameters, input);
            if (problem != null) return fail(problem).put("status","not_executed").toString();
            if (Thread.currentThread().isInterrupted()) return fail("本轮已取消").toString();
            if(isMutation(name,input)&&!currentChoiceGuard().getAsBoolean())
                return AgentUndoJournal.declined("对象或任务已变化，未执行").toString();
            JSONObject result=tool.runner.run(input);
            if(isMutation(name,input)&&result.optBoolean("success",false)&&!result.optBoolean("verified",false))
                return fail(result.optString("reason","操作未取得真实状态核验")).put("status","unconfirmed").toString();
            if(isMutation(name,input)){
                try{localState.recordAction(name,result);}catch(Exception historyError){android.util.Log.w("LunaxyAgent","Unable to persist action history",historyError);}
            }
            return result.toString();
        } catch (IllegalArgumentException notExecuted) {
            JSONObject refused=fail(notExecuted.getMessage());
            try { refused.put("status","not_executed"); } catch(Exception ignored) {}
            return refused.toString();
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            return fail("本轮已取消").toString();
        } catch (Exception error) {
            return fail(error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage()).toString();
        }
    }

    static String validateArguments(JSONObject schema, JSONObject input) {
        JSONArray required = schema.optJSONArray("required");
        JSONObject properties = schema.optJSONObject("properties");
        if (required == null || properties == null) return "工具参数定义不完整";
        for (int i = 0; i < required.length(); i++) {
            String name = required.optString(i, "");
            if (input.isNull(name)) return "缺少必要参数：" + name;
        }
        java.util.Iterator<String> names = input.keys();
        while (names.hasNext()) {
            String name = names.next();
            JSONObject property = properties.optJSONObject(name);
            if (property == null) return "未知参数：" + name;
            Object value = input.opt(name);
            String type = property.optString("type", "");
            if (!matchesType(value, type)) return "参数类型不符：" + name;
            JSONObject items = property.optJSONObject("items");
            if (value instanceof JSONArray array && items != null) {
                for (int i = 0; i < array.length(); i++)
                    if (!matchesType(array.opt(i), items.optString("type", ""))) return "列表项类型不符：" + name;
            }
        }
        return null;
    }

    private static boolean matchesType(Object value, String type) {
        return switch (type) {
            case "string" -> value instanceof String;
            case "boolean" -> value instanceof Boolean;
            case "array" -> value instanceof JSONArray;
            case "number" -> value instanceof Number;
            case "integer" -> value instanceof Number number && number.doubleValue() == number.intValue();
            default -> false;
        };
    }

    static boolean isMutation(String name, JSONObject args) {
        return switch (name) {
            case "build_smart_queue" -> args.optBoolean("apply", false);
            case "play_selected_track", "add_to_favorites", "play_music", "playback_control", "set_listening_mode", "set_sleep_timer",
                 "create_playlist", "rename_playlist", "delete_playlist", "add_songs_to_playlist",
                 "remove_songs_from_playlist", "reorder_playlist", "add_to_queue", "edit_play_queue",
                 "play_playlist", "update_taste_preference", "remember_music_preference", "forget_music_memory", "undo_last_music_action", "open_external_browser" -> true;
            default -> false;
        };
    }

    // Tool parameter schemas accept only scalars and arrays of scalars.
    static String canonicalArguments(JSONObject args) {
        java.util.TreeMap<String, Object> sorted = new java.util.TreeMap<>();
        java.util.Iterator<String> keys=args.keys();
        while(keys.hasNext()){String key=keys.next();sorted.put(key,args.opt(key));}
        return new JSONObject(sorted).toString();
    }

    private JSONArray webSearch(String query, int limit) throws Exception {
        Exception firstError = null;
        try {
            JSONArray ddg = duckDuckGoSearch(query, limit);
            if (ddg.length() > 0) return ddg;
        } catch (Exception e) { firstError = e; }
        try {
            JSONArray bing = bingRssSearch(query, limit);
            if (bing.length() > 0) return bing;
        } catch (Exception e) {
            if (firstError == null) firstError = e;
        }
        if (firstError != null) throw firstError;
        return new JSONArray();
    }

    private JSONArray duckDuckGoSearch(String query, int limit) throws Exception {
        String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
        Map<String,String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36");
        Http.Response response = Http.get("https://html.duckduckgo.com/html/?q=" + encoded, headers, 7000, 10000);
        if (response.code < 200 || response.code >= 400) throw new Exception("DuckDuckGo HTTP " + response.code);
        JSONArray out = new JSONArray();
        Pattern result = Pattern.compile("<a[^>]*class=\\\"result__a\\\"[^>]*href=\\\"([^\\\"]+)\\\"[^>]*>(.*?)</a>[\\s\\S]{0,1800}?(?:class=\\\"result__snippet\\\"[^>]*>)(.*?)(?:</a>|</div>)", Pattern.CASE_INSENSITIVE);
        Matcher m = result.matcher(response.body == null ? "" : response.body);
        while (m.find() && out.length() < limit) {
            out.put(new JSONObject().put("title", cleanHtml(m.group(2))).put("url", decodeDuckUrl(m.group(1))).put("snippet", cleanHtml(m.group(3))));
        }
        if (out.length() == 0) {
            Pattern links = Pattern.compile("<a[^>]*class=\\\"result__a\\\"[^>]*href=\\\"([^\\\"]+)\\\"[^>]*>(.*?)</a>", Pattern.CASE_INSENSITIVE);
            Matcher lm = links.matcher(response.body == null ? "" : response.body);
            while (lm.find() && out.length() < limit) out.put(new JSONObject().put("title", cleanHtml(lm.group(2))).put("url", decodeDuckUrl(lm.group(1))).put("snippet", ""));
        }
        return out;
    }

    private JSONArray bingRssSearch(String query, int limit) throws Exception {
        String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
        Map<String,String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36");
        Http.Response response = Http.get("https://www.bing.com/search?format=rss&q=" + encoded, headers, 7000, 10000);
        if (response.code < 200 || response.code >= 400) throw new Exception("Bing HTTP " + response.code);
        JSONArray out = new JSONArray();
        Pattern item = Pattern.compile("<item>[\\s\\S]*?<title>(.*?)</title>[\\s\\S]*?<link>(.*?)</link>[\\s\\S]*?<description>(.*?)</description>[\\s\\S]*?</item>", Pattern.CASE_INSENSITIVE);
        Matcher m = item.matcher(response.body == null ? "" : response.body);
        while (m.find() && out.length() < limit) {
            out.put(new JSONObject().put("title", cleanHtml(m.group(1))).put("url", cleanHtml(m.group(2))).put("snippet", cleanHtml(m.group(3))));
        }
        return out;
    }

    private static String cleanHtml(String raw) {
        if (raw == null) return "";
        return Html.fromHtml(raw.replaceAll("<[^>]+>", " "), Html.FROM_HTML_MODE_LEGACY).toString().replaceAll("\\s+", " ").trim();
    }

    private static String decodeDuckUrl(String url) {
        if (url == null) return "";
        try {
            String marker = "uddg=";
            int at = url.indexOf(marker);
            if (at >= 0) return java.net.URLDecoder.decode(url.substring(at + marker.length()).split("&")[0], "UTF-8");
        } catch (Exception ignored) { }
        return url.startsWith("//") ? "https:" + url : url;
    }

    private static JSONObject schema(String[][] props, String[] required) {
        JSONObject properties = new JSONObject();
        try {
            for (String[] p : props) {
                String type = p[1];
                JSONObject property = new JSONObject().put("description", p[2]);
                if (type != null && type.startsWith("array:")) {
                    property.put("type", "array").put("items", new JSONObject().put("type", type.substring("array:".length())));
                } else property.put("type", type);
                properties.put(p[0], property);
            }
            JSONArray req = new JSONArray(); for (String r : required) req.put(r);
            return new JSONObject().put("type", "object").put("properties", properties).put("required", req).put("additionalProperties", false);
        } catch (Exception e) { return new JSONObject(); }
    }

    private static JSONObject ok() { try { return new JSONObject().put("success", true); } catch (Exception e) { return new JSONObject(); } }
    private static JSONObject fail(String error) { try { return new JSONObject().put("success", false).put("error", error == null ? "unknown" : error); } catch (Exception e) { return new JSONObject(); } }
    private static int bounded(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }

    private synchronized String rememberSong(Song song) {
        if (song == null) return "";
        for (Map.Entry<String, Song> entry : songRefs.entrySet()) {
            Song value = entry.getValue();
            if (sameRecording(value,song)) {
                entry.setValue(song);
                return entry.getKey();
            }
        }
        String ref = "song_" + (nextSongRef++);
        songRefs.put(ref, song);
        while (songRefs.size() > MAX_SONG_REFS) {
            String first = songRefs.keySet().iterator().next();
            songRefs.remove(first);
        }
        return ref;
    }

    private JSONArray songsWithRefs(List<Song> list, int limit) {
        JSONArray out = new JSONArray();
        if (list == null) return out;
        for (Song song : list) {
            if (song != null) out.put(songWithRef(song));
            if (out.length() >= limit) break;
        }
        return out;
    }

    private JSONObject songWithRef(Song song) {
        JSONObject out = song(song);
        try { out.put("song_ref", rememberSong(song)); } catch (Exception ignored) { }
        return out;
    }

    private static JSONObject song(Song s) {
        try { return new JSONObject().put("title", s.title).put("artist", s.artist).put("album", s.album)
                .put("source", s.sourceLabel()).put("duration_ms", s.durationMs).put("key", s.key()); }
        catch (Exception e) { return new JSONObject(); }
    }

    private List<Song> resolveSongRefs(JSONArray refs, int max) {
        List<Song> out = new ArrayList<>();
        if (refs == null) return out;
        java.util.HashSet<String> keys = new java.util.HashSet<>();
        int n = Math.min(Math.max(0, max), refs.length());
        synchronized (this) {
            for (int i = 0; i < n; i++) {
                Song song = songRefs.get(refs.optString(i, ""));
                if (song != null && keys.add(song.key())) out.add(song);
            }
        }
        return out;
    }

    private ImportedPlaylist findPlaylist(String selector) {
        return findPlaylistIn(env.agentPlaylists(), selector);
    }

    private static ImportedPlaylist findPlaylistIn(List<ImportedPlaylist> list, String selector) {
        if (list == null) return null;
        String q = selector == null ? "" : selector.trim();
        if (q.isEmpty()) return null;
        for (ImportedPlaylist p : list) if (p != null && q.equals(p.id)) return p;
        ImportedPlaylist found=null;
        for (ImportedPlaylist p : list) if(p!=null&&q.equalsIgnoreCase(p.name)){
            if(found!=null)return null;
            found=p;
        }
        return found;
    }

    private JSONArray playlistSummaries(List<ImportedPlaylist> list) {
        JSONArray out = new JSONArray();
        if (list == null) return out;
        for (ImportedPlaylist playlist : list) if (playlist != null) out.put(playlistSummary(playlist));
        return out;
    }

    private static JSONObject playlistSummary(ImportedPlaylist playlist) {
        try { return new JSONObject().put("playlist_id", playlist.id).put("name", playlist.name)
                .put("source", playlist.source).put("track_count", playlist.songs == null ? 0 : playlist.songs.size()); }
        catch (Exception e) { return new JSONObject(); }
    }

    private JSONObject playlistDetail(ImportedPlaylist playlist) {
        JSONObject out = playlistSummary(playlist);
        try { out.put("tracks", songsWithRefs(playlist.songs, 100)); } catch (Exception ignored) { }
        return out;
    }

    private static List<Song> mergePlaylistOrder(List<Song> original, List<Song> requested) {
        List<Song> out = new ArrayList<>();
        java.util.LinkedHashMap<String, Song> originals = new java.util.LinkedHashMap<>();
        if (original != null) for (Song song : original) if (song != null) originals.put(song.key(), song);
        java.util.HashSet<String> used = new java.util.HashSet<>();
        if (requested != null) {
            for (Song requestedSong : requested) {
                if (requestedSong == null) continue;
                Song existing = originals.get(requestedSong.key());
                if (existing != null && used.add(existing.key())) out.add(existing);
            }
        }
        if (original != null) for (Song song : original) if (song != null && used.add(song.key())) out.add(song);
        return out;
    }
}
