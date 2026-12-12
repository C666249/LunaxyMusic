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
    private List<Song> pendingQueueBefore = null;
    private List<Song> pendingQueueAfter = null;
    private long lastQueueActionAt = 0L;
    private String lastQueueAction = "";
    private final android.content.SharedPreferences tastePrefs;
    private final AgentLocalState localState;


    public AgentToolRegistry(Context context, AgentEnvironment env) {
        this.context = context.getApplicationContext();
        this.env = env;
        this.tastePrefs = this.context.getSharedPreferences("lunaxy_agent_taste_memory_v96", Context.MODE_PRIVATE);
        this.localState=new AgentLocalState(this.context);
        registerDefaults();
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
                        return ok().put("mode", "most_played").put("analysis", summary);
                    }
                    return ok().put("mode", "recent").put("tracks", songsWithRefs(env.agentRecent(), limit));
                });

        add("get_taste_profile", "读取 Lunaxy 本地歌手画像、可信曲风线索以及歌曲级近期常听排行。根据真实时长/重播/跳过分析偏好，不能从歌手推断 BPM/律动。maturity 是数据覆盖度。",
                schema(new String[][]{{"days","integer","近期行为分析时间窗：7 或 30 天，默认7"}}, new String[]{}), args -> {
                    RecommendationEngine.PersonalizationInsights in = env.agentInsights();
                    JSONObject data = ok();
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
                    if (style.isEmpty()) style = tastePrefs.getString("preferred_style", "");
                    List<Song> result = excludeAvoidedArtist(env.agentRecommendations(mode, limit, style));
                    return ok().put("mode", mode).put("novelty_filter", "unheard_only")
                            .put("style_requested", style).put("matched", result == null ? 0 : result.size())
                            .put("tracks", songsWithRefs(result, limit));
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
                    List<Song> matches = excludeAvoidedArtist(env.agentFindSimilarSongs(seed,args.optString("style",""),limit));
                    return ok().put("seed",songWithRef(seed)).put("method","artist_catalog_plus_personal_discovery")
                            .put("audio_similarity","unknown_without_audio_features")
                            .put("matched",matches == null ? 0 : matches.size())
                            .put("tracks",songsWithRefs(matches,limit));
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
                    env.agentSetSleepTimerMinutes(minutes);
                    JSONObject state=env.agentPlaybackState();
                    long remaining=env.agentSleepTimerRemainingMs();
                    if(!state.optBoolean("connected",false)|| (minutes==0?remaining!=0:remaining<=0||Math.abs(remaining-minutes*60_000L)>3000L))return fail("定时器尚未核验，请检查播放器");
                    return ok().put("verified",true).put("minutes", minutes).put("cancelled", minutes == 0)
                            .put("remaining_ms", remaining);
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
                    List<ImportedPlaylist> updated = env.agentCreatePlaylist(name);
                    ImportedPlaylist created = findPlaylistIn(updated, name);
                    if(created==null||!name.equals(created.name)||created.id==null||created.id.isEmpty())return fail("未回读到新歌单");
                    return ok().put("verified",true).put("playlist",playlistSummary(created));
                });

        add("rename_playlist", "重命名一个已保存歌单。仅在用户明确要求改名时调用。",
                schema(new String[][]{{"playlist","string","原歌单名称或 playlist_id"},{"new_name","string","新名称"}}, new String[]{"playlist","new_name"}), args -> {
                    ImportedPlaylist playlist = findPlaylist(args.optString("playlist", ""));
                    if (playlist == null) return fail("没有找到这个歌单");
                    String newName = args.optString("new_name", "").trim();
                    if (newName.isEmpty()) return fail("new_name 不能为空");
                    List<ImportedPlaylist> updated = env.agentRenamePlaylist(playlist.id, newName);
                    ImportedPlaylist renamed = findPlaylistIn(updated, playlist.id);
                    if(renamed==null||!newName.equals(renamed.name))return fail("歌单改名未核验");
                    return ok().put("verified",true).put("playlist",playlistSummary(renamed));
                });

        add("delete_playlist", "删除一个 Lunaxy 已保存歌单。仅在用户明确要求删除歌单时调用。",
                schema(new String[][]{{"playlist","string","歌单名称或 playlist_id"}}, new String[]{"playlist"}), args -> {
                    ImportedPlaylist playlist = findPlaylist(args.optString("playlist", ""));
                    if (playlist == null) return fail("没有找到这个歌单");
                    List<ImportedPlaylist> updated=env.agentDeletePlaylist(playlist.id);
                    if(updated==null||findPlaylistIn(updated,playlist.id)!=null)return fail("歌单删除未核验");
                    return ok().put("verified",true).put("deleted", playlistSummary(playlist));
                });

        add("add_songs_to_playlist", "一次将真实歌曲写入已保存的 Lunaxy 本地歌单。最短路径：直接传 playlist 与 song_queries（例如 [\"林俊杰 - 冻结\",\"郑润泽 - 如果呢\"]）；工具自动跨平台搜索并严格核对歌手/歌名后写入，不必先 list/search/get。也支持之前工具返回的 song_refs。用户明确要求才执行；禁止猜测歌曲或歌单。",
                schema(new String[][]{{"playlist","string","准确歌单名或 playlist_id"},
                        {"song_refs","array:string","可选：先前 Lunaxy 工具返回的 song_ref，最多 20 个"},
                        {"song_queries","array:string","可选：要加的真实歌曲，格式‘歌手 - 歌名’或‘歌手《歌名》’，最多 12 首；与 song_refs 二选一"}},
                        new String[]{"playlist"}), args -> {
                    ImportedPlaylist playlist = findPlaylist(args.optString("playlist", ""));
                    if (playlist == null) return fail("目标歌单不存在或名称不唯一，请先 list_playlists 确认");
                    List<Song> selected = resolveSongRefs(args.optJSONArray("song_refs"), 20);
                    JSONArray queries = args.optJSONArray("song_queries");
                    if (selected.isEmpty() && queries != null && queries.length() > 0) {
                        if (queries.length() > 12) return fail("一次最多添加12首，请分批操作");
                        java.util.HashSet<String> seen = new java.util.HashSet<>();
                        List<String> names = new ArrayList<>();
                        List<java.util.concurrent.Future<List<Song>>> searches = new ArrayList<>();
                        for (int i = 0; i < queries.length(); i++) {
                            String query = queries.optString(i, "").trim();
                            if (query.length() < 3 || query.length() > 120) return fail("歌曲查询格式不正确：" + query);
                            names.add(query);
                        }
                        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(15500L);
                        try {
                            for (String query : names) searches.add(PLAYLIST_LOOKUP.submit(() -> env.agentSearchCatalog(query, 12)));
                            for (int i = 0; i < names.size(); i++) {
                                String query = names.get(i);
                                long left = deadline - System.nanoTime();
                                if (left <= 0L) return fail("搜索超时，未改动任何歌曲，请稍后重试");
                                List<Song> found = searches.get(i).get(left, java.util.concurrent.TimeUnit.NANOSECONDS);
                                Song exact = null;
                                if (found != null) for (Song candidate : found) {
                                    if (candidate == null || !AgentTrackMatcher.matches(query, candidate.title, candidate.artist)) continue;
                                    exact = candidate;
                                    break;
                                }
                                if (exact == null) return fail("没有核对到准确录音：" + query + "；已取消整批写入，不会改动歌单");
                                if (seen.add(exact.key())) selected.add(exact);
                            }
                        } catch (Exception lookupError) {
                            return fail("歌曲搜索失败或超时，整批未写入；请稍后重试");
                        } finally {
                            for (java.util.concurrent.Future<List<Song>> job : searches) if (!job.isDone()) job.cancel(true);
                        }
                    }
                    if (selected.isEmpty()) return fail("没有可用 song_ref 或准确歌手/歌名；请先搜索或者补充 song_queries");
                    int beforeCount = playlist.songs == null ? 0 : playlist.songs.size();
                    List<ImportedPlaylist> updated = env.agentAddSongsToPlaylist(playlist.id, selected);
                    ImportedPlaylist after = findPlaylistIn(updated, playlist.id);
                    if (after == null || after.songs == null) return fail("歌单写入后未能读取到结果，不能报告成功");
                    java.util.HashSet<String> afterKeys = new java.util.HashSet<>();
                    for (Song item : after.songs) if (item != null) afterKeys.add(item.key());
                    for (Song item : selected) if (!afterKeys.contains(item.key()))
                        return fail("未能回读到全部目标歌曲，请检查歌单；不报告成功");
                    int added = Math.max(0, after.songs.size() - beforeCount);
                    return ok().put("added_count", added).put("already_present_count", selected.size() - added)
                            .put("verified", true).put("added", songsWithRefs(selected, selected.size()))
                            .put("playlist", playlistSummary(after));
                });

        add("remove_songs_from_playlist", "从已保存歌单移除指定歌曲。优先可传 song_refs；也支持直接传 song_queries（歌手 - 歌名 / 歌名）在目标歌单内严格匹配。",
                schema(new String[][]{{"playlist","string","歌单名称或 playlist_id"},{"song_refs","array:string","要移除的 song_ref，可选"},{"song_queries","array:string","可选：要移除的歌曲，格式‘歌手 - 歌名’或仅歌名，最多 12 首"}}, new String[]{"playlist"}), args -> {
                    ImportedPlaylist playlist = findPlaylist(args.optString("playlist", ""));
                    if (playlist == null) return fail("没有找到这个歌单");
                    List<Song> selected = resolveSongRefs(args.optJSONArray("song_refs"), 30);
                    JSONArray queries = args.optJSONArray("song_queries");
                    if (selected.isEmpty() && queries != null && queries.length() > 0) {
                        if (playlist.songs == null || playlist.songs.isEmpty()) return fail("歌单里没有可匹配的歌曲");
                        if (queries.length() > 12) return fail("一次最多移除12首，请分批操作");
                        java.util.HashSet<String> seen = new java.util.HashSet<>();
                        for (int i = 0; i < queries.length(); i++) {
                            String query = queries.optString(i, "").trim();
                            if (query.length() < 1 || query.length() > 120) return fail("歌曲查询格式不正确：" + query);
                            Song matched = null;
                            for (Song candidate : playlist.songs) {
                                if (candidate == null) continue;
                                if (AgentTrackMatcher.matches(query, candidate.title, candidate.artist)) { matched = candidate; break; }
                                String title = candidate.title == null ? "" : candidate.title.trim();
                                if (!title.isEmpty() && query.equalsIgnoreCase(title)) { matched = candidate; break; }
                            }
                            if (matched == null) return fail("歌单内没有准确匹配到：" + query + "；已取消本次移除");
                            if (seen.add(matched.key())) selected.add(matched);
                        }
                    }
                    if (selected.isEmpty()) return fail("没有可用 song_ref，也没有匹配到 song_queries；请先读取歌单或补充准确歌名");
                    List<String> keys = new ArrayList<>();
                    for (Song song : selected) keys.add(song.key());
                    List<ImportedPlaylist> updated = env.agentRemoveSongsFromPlaylist(playlist.id, keys);
                    ImportedPlaylist after = findPlaylistIn(updated, playlist.id);
                    if(after==null||after.songs==null)return fail("歌单移除结果未核验");
                    for(Song song:after.songs)if(keys.contains(song.key()))return fail("仍存在待移除歌曲，未确认完成");
                    return ok().put("verified",true).put("removed_count", selected.size()).put("removed", songsWithRefs(selected, selected.size()))
                            .put("playlist",playlistSummary(after));
                });

        add("reorder_playlist", "重排已保存歌单。ordered_song_refs 给出希望排在最前面的完整顺序；未列出的歌曲会保持原相对顺序追加在后面。",
                schema(new String[][]{{"playlist","string","歌单名称或 playlist_id"},{"ordered_song_refs","array:string","来自 get_playlist 的 song_ref 顺序"}}, new String[]{"playlist","ordered_song_refs"}), args -> {
                    ImportedPlaylist playlist = findPlaylist(args.optString("playlist", ""));
                    if (playlist == null) return fail("没有找到这个歌单");
                    List<Song> requested = resolveSongRefs(args.optJSONArray("ordered_song_refs"), 100);
                    if (requested.isEmpty()) return fail("ordered_song_refs 不能为空");
                    List<Song> ordered = mergePlaylistOrder(playlist.songs, requested);
                    List<ImportedPlaylist> updated = env.agentSetPlaylistOrder(playlist.id, ordered);
                    ImportedPlaylist after = findPlaylistIn(updated, playlist.id);
                    if(after==null||!sameQueue(ordered,after.songs))return fail("未核验歌单顺序");
                    return ok().put("verified",true).put("playlist",playlistDetail(after));
                });

        add("get_play_queue", "读取当前播放队列/接下来播放列表，并给每首歌返回 song_ref。",
                schema(new String[][]{}, new String[]{}), args -> ok().put("queue", songsWithRefs(env.agentQueueSnapshot(), 100))
                        .put("playback", env.agentPlaybackState()));

        add("add_to_queue", "把一首或多首歌曲插入当前播放队列。默认 next=当前正在播放的这一首后面（绝不是队尾）；end=队尾；index=自定义位置。说‘第3首后面’用 after_track_number=3，说‘第3首前面’用 before_track_number=3，均从第1首计数；也可传 insert_index=零基插入位置。",
                schema(new String[][]{{"song_refs","array:string","来自搜索/推荐/歌单的 song_ref，最多 20 个"},
                        {"position","string","可选：next（默认，当前播放后）、end（队尾）、index（自定义）"},
                        {"insert_index","integer","可选：0-based 插入位置，0=最前，等于队列长度=队尾"},
                        {"after_track_number","integer","可选：插在第几首后面，1-based"},
                        {"before_track_number","integer","可选：插在第几首前面，1-based"},
                        {"upcoming_number","integer","相对当前曲目的第N个待播位置，1=下一首"},
                        {"after_song_ref","string","从 get_play_queue 获得的锚点歌曲引用，插在该曲之后"}}, new String[]{"song_refs"}), args -> {
                    List<Song> selected = resolveSongRefs(args.optJSONArray("song_refs"), 20);
                    if (selected.isEmpty()||selected.size()!=args.optJSONArray("song_refs").length()) return fail("歌曲引用无效、重复或超出20首；请重新核对全部目标").put("status","not_executed");
                    List<Song> queueBefore=env.agentQueueSnapshot();
                    int placement;
                    try {
                        int explicit=(args.has("insert_index")?1:0)+(args.has("after_track_number")?1:0)+(args.has("before_track_number")?1:0)+(args.has("upcoming_number")?1:0)+(args.has("after_song_ref")?1:0);
                        if(explicit>1)throw new IllegalArgumentException("只能指定一种插入位置");
                        if(args.has("upcoming_number")){
                            placement=AgentQueuePlacement.upcoming(args.optInt("upcoming_number"),env.agentPlaybackState().optInt("queue_index",-1),queueBefore.size());
                        }else if(args.has("after_song_ref")){
                            List<Song> anchors=resolveSongRefs(new JSONArray().put(args.optString("after_song_ref")),1);
                            if(anchors.size()!=1)throw new IllegalArgumentException("锚点引用无效，请先读取当前队列");
                            for(Song item:selected)if(item.key().equals(anchors.get(0).key()))throw new IllegalArgumentException("不能移动锚点歌曲本身");
                            placement=AgentQueuePlacement.anchor(queueKeys(queueBefore),anchors.get(0).key());
                        }else placement = AgentQueuePlacement.resolve(args.optString("position", "next"),
                                args.has("insert_index") ? args.optInt("insert_index", -1) : -1,
                                args.optInt("after_track_number", 0), args.optInt("before_track_number", 0),
                                queueBefore == null ? 0 : queueBefore.size());
                    } catch (IllegalArgumentException badPosition) { return fail(badPosition.getMessage()).put("status","not_executed"); }
                    if(queueBefore.isEmpty()&&placement==-1)placement=-2;
                    int initialIndex=env.agentPlaybackState().optInt("queue_index",-1);
                    List<String> expected=AgentEvidence.expectedQueue(queueKeys(queueBefore),queueKeys(selected),initialIndex,placement);
                    if (placement >= 0) {
                        // Never relocate the currently-playing track as an insertion side effect.
                        int currentIndex = env.agentPlaybackState().optInt("queue_index", -1);
                        if (queueBefore != null && currentIndex >= 0 && currentIndex < queueBefore.size()) {
                            String playingKey = queueBefore.get(currentIndex).key();
                            for (Song item : selected) if (item.key().equals(playingKey))
                                return fail("所选歌曲包含正在播放的曲目；请先排除当前歌曲，再指定插入位置");
                        }
                        env.agentQueueInsertAt(selected, placement);
                    } else env.agentQueueAdd(selected, placement == -1 ? "next" : "end");
                    List<Song> after = env.agentQueueSnapshot();
                    if(!expected.equals(queueKeys(after)))return fail("未核验到目标歌曲及其指定队列顺序");
                    noteQueueMutation("add_to_queue",queueBefore,after);
                    return ok().put("verified",true).put("requested_count",selected.size()).put("position", placement == -1 ? "next" : placement == -2 ? "end" : "index")
                            .put("insert_index", placement >= 0 ? placement : JSONObject.NULL)
                            .put("requested", selected.size()).put("added", songsWithRefs(selected, selected.size()))
                            .put("queue", songsWithRefs(after, 100));
                });

        add("edit_play_queue", "编辑当前播放队列。action 支持 remove（删除 index）、move（from 移到 to）、play_at（直接切到 index）。索引从 0 开始。",
                schema(new String[][]{{"action","string","remove / move / play_at"},{"index","integer","remove/play_at 使用的索引"},{"from","integer","move 起始索引"},{"to","integer","move 目标索引"}}, new String[]{"action"}), args -> {
                    String action = args.optString("action", "").trim().toLowerCase(Locale.ROOT);
                    List<Song> before = env.agentQueueSnapshot();
                    if ("remove".equals(action)) {
                        int index = args.optInt("index", -1);
                        if (index < 0 || index >= before.size()) return fail("index 超出队列范围");
                        env.agentQueueRemove(index);
                    } else if ("move".equals(action)) {
                        int from = args.optInt("from", -1), to = args.optInt("to", -1);
                        if (from < 0 || to < 0 || from >= before.size() || to >= before.size()) return fail("from/to 超出队列范围");
                        env.agentQueueMove(from, to);
                    } else if ("play_at".equals(action)) {
                        int index = args.optInt("index", -1);
                        if (index < 0 || index >= before.size()) return fail("index 超出队列范围");
                        env.agentQueuePlayAt(index);
                    } else return fail("action 仅支持 remove / move / play_at");
                    List<Song> after=env.agentQueueSnapshot();
                    if("play_at".equals(action)){
                        JSONObject state=awaitPlayback(before.get(args.optInt("index",-1)).key(),true,null,"play");
                        if(!state.optBoolean("verified",false))return state;
                        return ok().put("verified",true).put("action",action).put("playing",state.optJSONObject("playback").optJSONObject("song")).put("playback",state.optJSONObject("playback"));
                    }
                    List<Song> expected=new ArrayList<>(before);
                    if("remove".equals(action))expected.remove(args.optInt("index",-1));
                    else expected.add(args.optInt("to",-1),expected.remove(args.optInt("from",-1)));
                    if(!sameQueue(expected,after))return fail("队列编辑结果未核验");
                    return ok().put("verified",true).put("action",action).put("queue",songsWithRefs(after,100)).put("playback",env.agentPlaybackState());
                });

        add("play_playlist", "用某个已保存歌单直接替换当前播放队列并开始播放。仅在用户明确要求播放/切换到该歌单时调用。",
                schema(new String[][]{{"playlist","string","歌单名称或 playlist_id"},{"start_index","integer","从第几首开始，索引从 0 开始，默认 0"}}, new String[]{"playlist"}), args -> {
                    ImportedPlaylist playlist = findPlaylist(args.optString("playlist", ""));
                    if (playlist == null) return fail("没有找到这个歌单");
                    if (playlist.songs == null || playlist.songs.isEmpty()) return fail("这个歌单没有歌曲");
                    int start = bounded(args.optInt("start_index", 0), 0, playlist.songs.size() - 1);
                    env.agentPlayQueue(playlist.songs, start);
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
                        {"apply","boolean","用户明确要求加入队列才设true"}},new String[]{}),args -> {
                    int limit=bounded(args.optInt("limit",6),1,12);
                    String style=args.optString("style","").trim();
                    if(style.isEmpty()) style=tastePrefs.getString("preferred_style","");
                    List<Song> before=env.agentQueueSnapshot();
                    int placement;
                    try {
                        placement = AgentQueuePlacement.resolve(args.optString("position", "next"),
                                args.has("insert_index") ? args.optInt("insert_index", -1) : -1,
                                args.optInt("after_track_number", 0), args.optInt("before_track_number", 0),
                                before == null ? 0 : before.size());
                    } catch (IllegalArgumentException badPosition) { return fail(badPosition.getMessage()); }
                    String position=placement==-1?"next":placement==-2?"end":"index";
                    java.util.HashSet<String> known=new java.util.HashSet<>();
                    if(before!=null) for(Song it:before) if(it!=null) known.add(it.key());
                    List<Song> candidates=excludeAvoidedArtist(env.agentRecommendations("private",Math.min(20,limit+8),style));
                    List<Song> selected=new ArrayList<>();
                    if(candidates!=null) for(Song it:candidates) if(it!=null&&known.add(it.key())) {
                        selected.add(it);if(selected.size()>=limit)break;
                    }
                    if(selected.isEmpty()) return ok().put("added_count",0).put("reason","无足够的新歌候选，未用旧歌凑数")
                            .put("tracks",new JSONArray());
                    boolean apply=args.optBoolean("apply",false);
                    if(apply) {
                        if(before.isEmpty()&&placement==-1)placement=-2;
                        int initialIndex=env.agentPlaybackState().optInt("queue_index",-1);
                        List<String> expected=AgentEvidence.expectedQueue(queueKeys(before),queueKeys(selected),initialIndex,placement);
                        if (placement >= 0) env.agentQueueInsertAt(selected, placement);
                        else env.agentQueueAdd(selected,placement==-1?"next":"end");
                        List<Song> after=env.agentQueueSnapshot();
                        if(!expected.equals(queueKeys(after)))return fail("未核验到推荐歌曲及其指定队列顺序");
                        noteQueueMutation("build_smart_queue",before,after);
                    }
                    return ok().put("verified",apply).put("applied",apply).put("requested",limit).put("matched",selected.size())
                            .put("style",style).put("tracks",songsWithRefs(selected,selected.size()))
                            .put("note",apply?"已核验歌曲及播放队列顺序":"仅预览；队列未修改");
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
                schema(new String[][]{},new String[]{}),args -> ok().put("preferred_style",tastePrefs.getString("preferred_style",""))
                        .put("avoid_artist",tastePrefs.getString("avoid_artist","")));

        add("update_taste_preference", "仅按用户明确要求保存偏好。字段style或avoid_artist，value留空代表清除。",
                schema(new String[][]{{"field","string","style / avoid_artist"},{"value","string","明确的风格或歌手"}},new String[]{"field","value"}),args->{
                    String field=args.optString("field","").trim();
                    String key="style".equals(field)?"preferred_style":"avoid_artist".equals(field)?"avoid_artist":"";
                    if(key.isEmpty())return fail("field只允许style/avoid_artist");
                    String value=args.optString("value","").trim();
                    if(value.length()>48)return fail("偏好太长，请缩短至48字以内");
                    tastePrefs.edit().putString(key,value).apply();
                    if(!value.equals(tastePrefs.getString(key,"")))return fail("偏好保存未核验");
                    return ok().put("verified",true).put("field",field).put("value",value).put("saved",true);
                });

        add("search_music_memory", "检索用户明确保存的音乐偏好和听歌习惯；本地文字匹配，空关键词列出全部。不是音频特征或向量分析。",
                schema(new String[][]{{"query","string","音乐偏好关键词，空字符串列出"},{"limit","integer","1-20"}},new String[]{}),args->ok().put("memory",localState.search(args.optString("query",""),bounded(args.optInt("limit",10),1,20))));
        add("remember_music_preference", "仅在用户明确要求记住音乐偏好时保存一条原意明确的记忆，不自动写入猜测。",
                schema(new String[][]{{"note","string","用户明确表达的音乐偏好或习惯"}},new String[]{"note"}),args->ok().put("verified",true).put("memory",localState.remember(args.optString("note"))));
        add("forget_music_memory", "删除用户明确要求忘记的一条音乐记忆，先检索获得准确id。",
                schema(new String[][]{{"id","string","音乐记忆ID"}},new String[]{"id"}),args->localState.forget(args.optString("id"))?ok().put("verified",true):fail("未找到指定记忆").put("status","not_executed"));
        add("get_recent_actions", "读取本地持久化的最近60次Agent操作真实回执，以及可撤销队列添加状态。",
                schema(new String[][]{},new String[]{}),args-> ok().put("undo_available",canUndoQueue())
                        .put("actions",localState.array("actions")).put("last_action",localState.object("queue_undo").optString("action","")).put("note","仅在队列仍与记录一致时撤销纯添加操作"));

        add("undo_last_music_action", "撤销本会话最后一次Agent队列添加。当前队列如被人或其他工具改过，会安全拒绝撤销。",
                schema(new String[][]{},new String[]{}),args-> {
                    if(!canUndoQueue())return fail("没有可安全撤销的队列添加操作").put("status","not_executed");
                    List<Song> current=env.agentQueueSnapshot();
                    JSONObject undo=localState.object("queue_undo");
                    JSONArray beforeKeys=undo.optJSONArray("before"), afterKeys=undo.optJSONArray("after");
                    if(afterKeys==null||beforeKeys==null||!new JSONArray(queueKeys(current)).toString().equals(afterKeys.toString()))return fail("队列已经改变，拒绝撤销以免误删用户歌曲").put("status","not_executed");
                    pendingQueueBefore=new ArrayList<>();
                    for(int i=0;i<beforeKeys.length();i++){String key=beforeKeys.optString(i);Song found=null;for(Song song:current)if(key.equals(song.key())){found=song;break;}if(found==null)return fail("历史歌曲已不在队列").put("status","not_executed");pendingQueueBefore.add(found);}
                    pendingQueueAfter=new ArrayList<>(current);
                    // Remove only additions; never restart the currently playing track.
                    java.util.HashMap<String,Integer> keep=new java.util.HashMap<>();
                    for(Song item:pendingQueueBefore)if(item!=null)keep.put(item.key(),keep.getOrDefault(item.key(),0)+1);
                    List<Integer> remove=new ArrayList<>();
                    for(int i=0;i<current.size();i++){
                        Song item=current.get(i);if(item==null)continue;
                        int n=keep.getOrDefault(item.key(),0);
                        if(n>0)keep.put(item.key(),n-1);else remove.add(i);
                    }
                    List<Song> simulated=new ArrayList<>(current);
                    for(int i=remove.size()-1;i>=0;i--)simulated.remove((int)remove.get(i));
                    if(!sameQueue(simulated,pendingQueueBefore))return fail("不能确定唯一安全的撤销方案");
                    int currentIndex=env.agentPlaybackState().optInt("queue_index",-1);
                    if(remove.contains(currentIndex))return fail("待撤销歌曲已经成为正在播放歌曲，请手动调整");
                    for(int i=remove.size()-1;i>=0;i--)env.agentQueueRemove(remove.get(i));
                    List<Song> after=env.agentQueueSnapshot();
                    if(!sameQueue(after,pendingQueueBefore))return fail("撤销结果未核验，保留操作记录");
                    pendingQueueBefore=null;pendingQueueAfter=null;lastQueueAction="";lastQueueActionAt=0L;localState.clear("queue_undo");
                    return ok().put("verified",true).put("removed_count",remove.size()).put("queue",songsWithRefs(after,100));
                });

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

    private List<Song> excludeAvoidedArtist(List<Song> songs) {
        String blocked=tastePrefs.getString("avoid_artist","").trim().toLowerCase(Locale.ROOT);
        if(blocked.isEmpty()||songs==null)return songs;
        List<Song> out=new ArrayList<>();
        for(Song s:songs) if(s!=null && !s.artist.toLowerCase(Locale.ROOT).contains(blocked)) out.add(s);
        return out;
    }

    private static String normalizeTrackIdentity(Song s) {
        return ((s.title==null?"":s.title)+"|"+(s.artist==null?"":s.artist)).toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\p{Punct}，。！？：；、《》【】（）]+","");
    }

    private void noteQueueMutation(String name,List<Song> before,List<Song> after) {
        if(before==null||after==null||after.size()<=before.size()){localState.clear("queue_undo");return;}
        try{localState.save("queue_undo",new JSONObject().put("action",name).put("at",System.currentTimeMillis()).put("before",new JSONArray(queueKeys(before))).put("after",new JSONArray(queueKeys(after))));}
        catch(Exception e){android.util.Log.w("LunaxyAgent","Unable to persist undo receipt",e);localState.clear("queue_undo");}
        pendingQueueBefore=new ArrayList<>(before);
        pendingQueueAfter=new ArrayList<>(after);
        lastQueueAction=name;
        lastQueueActionAt=System.currentTimeMillis();
    }
    private boolean canUndoQueue(){
        JSONObject record=localState.object("queue_undo");
        JSONArray before=record.optJSONArray("before"),after=record.optJSONArray("after");
        return before!=null&&after!=null&&after.length()>before.length();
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
            JSONObject result=tool.runner.run(input);
            if(isMutation(name,input)&&result.optBoolean("success",false)&&!result.optBoolean("verified",false))
                return fail(result.optString("reason","操作未取得真实状态核验")).put("status","unconfirmed").toString();
            if(isMutation(name,input)){
                try{localState.recordAction(name,result);}catch(Exception historyError){android.util.Log.w("LunaxyAgent","Unable to persist action history",historyError);}
            }
            return result.toString();
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            return fail("本轮已取消").toString();
        } catch (Exception error) {
            return fail(error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage()).toString();
        }
    }

    private static String validateArguments(JSONObject schema, JSONObject input) {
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
            case "play_music", "playback_control", "set_listening_mode", "set_sleep_timer",
                 "create_playlist", "rename_playlist", "delete_playlist", "add_songs_to_playlist",
                 "remove_songs_from_playlist", "reorder_playlist", "add_to_queue", "edit_play_queue",
                 "play_playlist", "update_taste_preference", "remember_music_preference", "forget_music_memory", "undo_last_music_action", "open_external_browser" -> true;
            default -> false;
        };
    }

    // Tool parameter schemas accept only scalars and arrays of scalars.
    static String canonicalArguments(JSONObject args) {
        java.util.TreeMap<String, Object> sorted = new java.util.TreeMap<>();
        args.keys().forEachRemaining(name -> sorted.put(name, args.opt(name)));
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
            if (value != null && value.key().equals(song.key())) {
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
        for (ImportedPlaylist p : list) if (p != null && q.equalsIgnoreCase(p.name)) return p;
        ImportedPlaylist fuzzy = null;
        String lower = q.toLowerCase(Locale.ROOT);
        for (ImportedPlaylist p : list) {
            if (p == null || p.name == null) continue;
            if (p.name.toLowerCase(Locale.ROOT).contains(lower)) {
                if (fuzzy != null) return null; // ambiguous fuzzy selector: let the model list/ask instead of guessing.
                fuzzy = p;
            }
        }
        return fuzzy;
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
