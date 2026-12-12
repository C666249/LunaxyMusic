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
        for(String k:new String[]{"edit_id","object_id","undo_of","undone_tool","changed","action","position","requested","added_count","removed_count","field","value","status","error"})if(result.has(k))row.put(k,result.opt(k));
        rows.put(row);while(rows.length()>60)rows.remove(0);save("actions",rows);
    }
    private JSONArray musicRows() throws Exception {
        // Never silently overwrite malformed older data with a blank array.
        return new JSONArray(prefs.getString("memory","[]"));
    }
    synchronized JSONObject replace(String id,String note,String previous) throws Exception {
        String clean=AgentMusicMemory.clean(note);
        JSONArray rows=musicRows();
        for(int i=0;i<rows.length();i++){
            JSONObject item=rows.getJSONObject(i);
            if(!item.getString("id").equals(id))continue;
            if(!"user_explicit".equals(item.optString("source")) || !item.optString("text").equals(previous))
                throw new IllegalStateException("记忆内容已变化，请重新核对");
            item.put("text",clean).put("topics",new JSONArray(AgentMusicMemory.facets(clean))).put("edited_at",System.currentTimeMillis());
            save("memory",rows);
            return verifyNote(id,clean);
        }
        throw new IllegalArgumentException("找不到这条音乐记忆");
    }
    private JSONObject verifyNote(String id,String text)throws Exception{
        JSONArray rows=musicRows();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row!=null&&id.equals(row.optString("id"))&&text.equals(row.optString("text")))return row;
        }
        throw new IllegalStateException("音乐记忆未通过回读核验");
    }
    synchronized JSONObject remember(String note) throws Exception{
        String clean=AgentMusicMemory.clean(note);
        if(clean.isEmpty()||clean.length()>240)throw new IllegalArgumentException("请提供1到240字的明确音乐偏好");
        JSONArray rows=musicRows();
        for(int i=0;i<rows.length();i++){JSONObject item=rows.optJSONObject(i);if(item!=null&&clean.equals(item.optString("text")))return item;}
        if(rows.length()>=80)throw new IllegalStateException("音乐记忆已满，请先删除不需要的条目");
        JSONObject item=new JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("text",clean).put("at",System.currentTimeMillis()).put("source","user_explicit").put("topics",new JSONArray(AgentMusicMemory.facets(clean)));
        rows.put(item);save("memory",rows);return verifyNote(item.getString("id"),clean);
    }
    synchronized boolean forget(String id,String previous) throws Exception {
        JSONArray rows=musicRows();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null || !id.equals(row.optString("id"))) continue;
            if(!previous.equals(row.optString("text")) || !"user_explicit".equals(row.optString("source")))return false;
            rows.remove(i);save("memory",rows);
            JSONArray after=musicRows();
            for(int j=0;j<after.length();j++)if(id.equals(after.getJSONObject(j).optString("id")))return false;
            return true;
        }
        return false;
    }
    synchronized JSONArray search(String query,int limit)throws Exception {
        return AgentMusicMemory.search(musicRows(),query,limit);
    }
    /** A completed independent turn must not overwrite an earlier interrupted job. */
    synchronized void checkpoint(JSONObject job)throws Exception {
        String id=job.getString("id");
        JSONArray pending=new JSONArray(prefs.getString("pending_v152","[]"));
        for(int i=pending.length()-1;i>=0;i--)if(id.equals(pending.getJSONObject(i).optString("id")))pending.remove(i);
        if(!"done".equals(job.optString("phase"))&&job.optBoolean("resumable"))pending.put(job);
        while(pending.length()>4)pending.remove(0);
        if(!prefs.edit().putString("task",job.toString()).putString("pending_v152",pending.toString()).commit())
            throw new IllegalStateException("无法保存任务断点，已停止新操作");
    }
    synchronized JSONObject pending() {
        JSONArray rows=array("pending_v152");
        if(rows.length()>0)return rows.optJSONObject(rows.length()-1);
        return null;
    }
}
