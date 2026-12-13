package com.xingyu.music.data;

import com.xingyu.music.agent.AgentEnvironment.CategoryTracks;
import com.xingyu.music.model.Song;
import com.xingyu.music.model.SourceVariant;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Optional metadata-only fallback for the Agent. Never imports the source
 * playlist or requests streams. A playlist's category is not a track tag.
 */
public final class AgentGenreCatalog {
    private AgentGenreCatalog(){}
    private static final String ROOT="https://music.163.com/api/playlist/";
    @FunctionalInterface public interface Reader {JSONObject read(String url)throws Exception;}

    public static CategoryTracks read(String style,Set<String> known)throws Exception{
        long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(8000);
        return read(style,known,url->fetch(url,end));
    }

    // The legacy audio transport follows redirects and reads the whole body.
    // Keep this optional metadata request separate, capped and credential-free.
    private static JSONObject fetch(String url,long end)throws Exception{
        long left=TimeUnit.NANOSECONDS.toMillis(end-System.nanoTime());
        if(left<600||Thread.currentThread().isInterrupted())return null;
        HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();
        try{
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout((int)Math.min(2400,left/2));
            connection.setReadTimeout((int)Math.min(3800,left/2));
            connection.setRequestProperty("User-Agent","LunaxyMusic/160 (https://github.com/C666249/LunaxyMusic)");
            connection.setRequestProperty("Accept","application/json");
            if(connection.getResponseCode()!=200||connection.getContentLength()>512000)return null;
            try(InputStream input=connection.getInputStream();ByteArrayOutputStream body=new ByteArrayOutputStream()){
                byte[] bytes=new byte[8192];
                for(int n;(n=input.read(bytes))!=-1;){
                    if(body.size()+n>512000||System.nanoTime()>=end||Thread.currentThread().isInterrupted())return null;
                    body.write(bytes,0,n);
                }
                return new JSONObject(body.toString("UTF-8"));
            }
        }finally{connection.disconnect();}
    }

    /** One directory and at most one matching playlist, both bound by public
     * numeric IDs. Only a canonical supported category leaves the device. */
    public static CategoryTracks read(String style,Set<String> known,Reader reader)throws Exception{
        String category=MusicStyleEvidence.catalogCategory(style);
        if(category.isEmpty()||Thread.currentThread().isInterrupted())return null;
        JSONObject page=reader.read(ROOT+"list?cat="+URLEncoder.encode(category,"UTF-8")+"&order=hot&limit=5&offset=0");
        if(page==null||page.optInt("code")!=200||!category.equals(page.optString("cat","")))return null;
        JSONArray candidates=page.optJSONArray("playlists");
        if(candidates==null)return null;
        String id="";
        for(int i=0;i<Math.min(5,candidates.length());i++){
            JSONObject list=candidates.optJSONObject(i);
            if(list==null||list.optBoolean("subscribedOnly")||list.optInt("privacy")!=0)continue;
            String next=list.optString("id","");
            if(!next.matches("[1-9][0-9]{0,18}"))continue;
            if(id.isEmpty())id=next;
            if(MusicStyleEvidence.normalizeTag(style).equals(MusicStyleEvidence.normalizeTag(list.optString("name","")))){
                id=next;break;
            }
        }
        if(id.isEmpty()||Thread.currentThread().isInterrupted())return null;
        JSONObject detail=reader.read(ROOT+"detail?id="+id+"&n=20");
        if(detail==null||detail.optInt("code")!=200)return null;
        JSONObject list=detail.optJSONObject("result");
        if(list==null||!id.equals(list.optString("id",""))||list.optInt("privacy")!=0)return null;
        JSONArray tracks=list.optJSONArray("tracks");
        if(tracks==null)return null;
        Set<String> seen=new HashSet<>(known),ids=new HashSet<>();
        List<Song> songs=new ArrayList<>();
        for(int i=0;i<Math.min(20,tracks.length());i++){
            Song song=decode(tracks.optJSONObject(i));
            if(song==null||DiscoveryIdentity.isBadDiscoveryVersion(song)||seen.contains(DiscoveryIdentity.key(song))
                    ||!ids.add(song.sourceId))continue;
            seen.add(DiscoveryIdentity.key(song));songs.add(song);
        }
        return new CategoryTracks(category,id,songs);
    }
    private static Song decode(JSONObject value)throws Exception{
        if(value==null||!(value.opt("name") instanceof String title)||title.trim().isEmpty())return null;
        String id=value.optString("id","");
        if(!id.matches("[1-9][0-9]{0,18}"))return null;
        JSONArray artists=value.optJSONArray("artists");
        if(artists==null)artists=value.optJSONArray("ar");
        if(artists==null)return null;
        StringBuilder credit=new StringBuilder();
        for(int i=0;i<Math.min(10,artists.length());i++){
            JSONObject artist=artists.optJSONObject(i);
            if(artist==null||!(artist.opt("name") instanceof String name)||name.trim().isEmpty())continue;
            if(credit.length()>0)credit.append(" / ");
            credit.append(name.trim());
        }
        if(credit.length()==0||credit.length()>240||title.length()>240
                ||title.matches("(?s).*\\p{Cntrl}.*")||credit.toString().matches("(?s).*\\p{Cntrl}.*"))return null;
        JSONObject album=value.optJSONObject("album");
        if(album==null)album=value.optJSONObject("al");
        return new Song(title.trim(),credit.toString(),album==null?"":album.optString("name",""),
                album==null?"":album.optString("picUrl",""),value.optLong("duration",value.optLong("dt",0)),
                Collections.singletonList(new SourceVariant("wy",id,true,true,value)));
    }
}
