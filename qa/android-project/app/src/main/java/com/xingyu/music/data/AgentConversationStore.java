package com.xingyu.music.data;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** V97: local-only readable chat history. Never saves API keys or raw tool JSON. */
public final class AgentConversationStore extends SQLiteOpenHelper {
    public static final class Conversation {
        public final String id, title, preview;
        public final long updatedAt;
        public Conversation(String id, String title, String preview, long updatedAt) {
            this.id=id; this.title=title; this.preview=preview; this.updatedAt=updatedAt;
        }
    }
    public static final class Turn {
        public final String role, content;
        public Turn(String role, String content) { this.role=role; this.content=content; }
    }
    public AgentConversationStore(Context context) {
        super(context.getApplicationContext(), "lunaxy_agent_conversations_v97.db", null, 1);
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE conversations(id TEXT PRIMARY KEY,title TEXT NOT NULL,preview TEXT NOT NULL,created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE turns(id INTEGER PRIMARY KEY AUTOINCREMENT,conversation_id TEXT NOT NULL,role TEXT NOT NULL,content TEXT NOT NULL,created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX turns_session_idx ON turns(conversation_id,id)");
        db.execSQL("CREATE INDEX conversations_recent_idx ON conversations(updated_at DESC)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) { }
    public synchronized String create() {
        String id=UUID.randomUUID().toString(); long now=System.currentTimeMillis();
        android.content.ContentValues values = new android.content.ContentValues();
        values.put("id",id);values.put("title","新对话");values.put("preview","");
        values.put("created_at",now); values.put("updated_at",now);
        getWritableDatabase().insertOrThrow("conversations",null,values); return id;
    }
    public synchronized boolean exists(String id) {
        if (id==null || id.isEmpty()) return false;
        try (Cursor c=getReadableDatabase().rawQuery("SELECT 1 FROM conversations WHERE id=?",new String[]{id})) { return c.moveToFirst(); }
    }
    public synchronized void addTurn(String id,String role,String content) {
        if (!exists(id) || !("user".equals(role) || "assistant".equals(role))) return;
        String safe=content==null?"":content.trim(); if(safe.isEmpty()) return;
        if(safe.length()>24000) safe=safe.substring(0,24000);
        SQLiteDatabase db=getWritableDatabase(); long now=System.currentTimeMillis();
        db.beginTransaction();
        try {
            android.content.ContentValues turn=new android.content.ContentValues();
            turn.put("conversation_id",id); turn.put("role",role);turn.put("content",safe);turn.put("created_at",now);
            db.insertOrThrow("turns",null,turn);
            android.content.ContentValues session=new android.content.ContentValues();
            session.put("updated_at",now);session.put("preview",safe.replace('\n',' ').substring(0,Math.min(safe.length(),74)));
            if ("user".equals(role)) {
                try(Cursor c=db.rawQuery("SELECT title FROM conversations WHERE id=?",new String[]{id})) {
                    if(c.moveToFirst() && "新对话".equals(c.getString(0)))
                        session.put("title",safe.replace('\n',' ').substring(0,Math.min(safe.length(),24)));
                }
            }
            db.update("conversations",session,"id=?",new String[]{id}); db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    public synchronized List<Conversation> sessions() {
        ArrayList<Conversation> all=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,preview,updated_at FROM conversations ORDER BY updated_at DESC LIMIT 150",null)) {
            while(c.moveToNext()) all.add(new Conversation(c.getString(0),c.getString(1),c.getString(2),c.getLong(3)));
        }
        return all;
    }
    public synchronized List<Turn> turns(String id) {
        ArrayList<Turn> all=new ArrayList<>();
        if(!exists(id)) return all;
        // Show all saved turns; history never becomes Agnes context automatically.
        try(Cursor c=getReadableDatabase().rawQuery("SELECT role,content FROM (SELECT id,role,content FROM turns WHERE conversation_id=? ORDER BY id DESC LIMIT 200) ORDER BY id ASC",new String[]{id})) {
            while(c.moveToNext()) all.add(new Turn(c.getString(0),c.getString(1)));
        }
        return all;
    }
    public synchronized void rename(String id,String title) {
        if(!exists(id) || title==null || title.trim().isEmpty()) return;
        android.content.ContentValues cv=new android.content.ContentValues();cv.put("title",title.trim().substring(0,Math.min(48,title.trim().length())));
        getWritableDatabase().update("conversations",cv,"id=?",new String[]{id});
    }
    public synchronized void delete(String id) {
        SQLiteDatabase db=getWritableDatabase(); db.beginTransaction();
        try { db.delete("turns","conversation_id=?",new String[]{id});db.delete("conversations","id=?",new String[]{id});db.setTransactionSuccessful(); }
        finally { db.endTransaction(); }
    }
}
