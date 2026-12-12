package com.xingyu.music.agent;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

/** Private, bounded Agent-only state. Never stores API keys or provider messages. */
final class AgentLocalState {
    private final SharedPreferences prefs;
    AgentLocalState(Context context){prefs=context.getApplicationContext().getSharedPreferences("lunaxy_agent_state_v151",Context.MODE_PRIVATE);}
    JSONObject object(String key){try{return new JSONObject(prefs.getString(key,"{}"));}catch(Exception e){return new JSONObject();}}
    JSONArray array(String key){try{return new JSONArray(prefs.getString(key,"[]"));}catch(Exception e){return new JSONArray();}}
    void save(String key,Object value){if(!prefs.edit().putString(key,value.toString()).commit())throw new IllegalStateException("Agent本地记录保存失败");}
    void clear(String key){if(!prefs.edit().remove(key).commit())throw new IllegalStateException("Agent本地记录清除失败");}
    synchronized void recordAction(String tool,JSONObject result) throws Exception {
        JSONArray rows=array("actions"); JSONObject row=new JSONObject().put("tool",tool).put("at",System.currentTimeMillis()).put("success",result.optBoolean("success",false)).put("verified",result.optBoolean("verified",false));
        for(String k:new String[]{"action","position","requested","added_count","removed_count","field","value","status","error"})if(result.has(k))row.put(k,result.opt(k));
        rows.put(row);while(rows.length()>60)rows.remove(0);save("actions",rows);
    }
    synchronized JSONObject remember(String note) throws Exception{
        String clean=note==null?"":note.trim();
        if(clean.isEmpty()||clean.length()>240)throw new IllegalArgumentException("请提供1到240字的明确音乐偏好");
        JSONArray rows=array("memory");
        for(int i=0;i<rows.length();i++){JSONObject item=rows.optJSONObject(i);if(item!=null&&clean.equals(item.optString("text")))return item;}
        if(rows.length()>=80)throw new IllegalStateException("音乐记忆已满，请先删除不需要的条目");
        JSONObject item=new JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("text",clean).put("at",System.currentTimeMillis()).put("source","user_explicit");
        rows.put(item);save("memory",rows);return item;
    }
    synchronized boolean forget(String id){JSONArray rows=array("memory");for(int i=0;i<rows.length();i++){JSONObject item=rows.optJSONObject(i);if(item!=null&&id.equals(item.optString("id"))){rows.remove(i);save("memory",rows);return true;}}return false;}
    synchronized JSONArray search(String query,int limit){
        JSONArray rows=array("memory");java.util.List<JSONObject> hits=new java.util.ArrayList<>();
        for(int i=0;i<rows.length();i++){JSONObject item=rows.optJSONObject(i);if(item!=null)hits.add(item);}
        String q=query==null?"":query.trim().toLowerCase(java.util.Locale.ROOT);
        hits.sort((a,b)->Integer.compare(score(q,b.optString("text")),score(q,a.optString("text"))));
        JSONArray out=new JSONArray();for(JSONObject item:hits){if(!q.isEmpty()&&score(q,item.optString("text"))==0)continue;out.put(item);if(out.length()>=limit)break;}return out;
    }
    // Offline lexical recall, not an embedding or audio-feature classifier.
    static int score(String q,String text){String s=text.toLowerCase(java.util.Locale.ROOT);if(q.isEmpty())return 1;if(s.contains(q))return 100;int n=0;for(int i=0;i+1<q.length();i++){String term=q.substring(i,i+2);if(s.contains(term))n++;}for(String term:q.split("\\s+"))if(term.length()>1&&s.contains(term))n+=3;return n;}
}
