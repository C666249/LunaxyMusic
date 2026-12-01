"""Runnable Java checks for explicit follow-up consent and exact artist/title matching."""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java/com/xingyu/music/agent'
code='''import com.xingyu.music.agent.*;
public class CheckV99 {
 static void ok(boolean v,String msg){if(!v)throw new AssertionError(msg);}
 public static void main(String[] args){
  String suggestion="已找到林俊杰《冻结》和郑润泽《如果呢》，加入歌单「网易+QQ」前，请确认。回复“确认加入”。";
  String expanded=AgentFollowUpAuthorization.contextualRequest("确认",suggestion);
  ok(expanded.contains("加入歌单")&&expanded.contains("add_songs_to_playlist"),"confirmation did not supply precise scope");
  ok("确认".equals(AgentFollowUpAuthorization.contextualRequest("确认","我能找到这些音乐")),"unrelated confirmation authorized");
  ok("确认".equals(AgentFollowUpAuthorization.contextualRequest("确认","是否删除整个歌单？")),"deletion scope authorized");
  ok("再试试".equals(AgentFollowUpAuthorization.contextualRequest("再试试",suggestion)),"ordinary conversation rewritten");
  ok(AgentTrackMatcher.matches("林俊杰《冻结》","冻结","林俊杰"),"quoted exact rejected");
  ok(AgentTrackMatcher.matches("郑润泽 - 如果呢","如果呢","郑润泽"),"hyphen exact rejected");
  ok(!AgentTrackMatcher.matches("林俊杰 - 冻结","冻结 Live","林俊杰"),"live variant allowed");
  ok(!AgentTrackMatcher.matches("林俊杰 - 冻结","冻结","翻唱歌手"),"wrong artist allowed");
  ok(!AgentTrackMatcher.matches("冻结","冻结","林俊杰"),"ambiguous title-only allowed");
  System.out.println("PASS V99 scoped confirmation + catalog identity: 9 assertions");
 }
}'''
with tempfile.TemporaryDirectory() as d:
    codefile=Path(d)/'CheckV99.java';codefile.write_text(code,encoding='utf-8')
    r=subprocess.run(['javac','-encoding','UTF-8','-d',d,str(codefile),str(src/'AgentFollowUpAuthorization.java'),str(src/'AgentTrackMatcher.java')],capture_output=True,text=True,timeout=25)
    assert r.returncode==0,r.stderr
    r=subprocess.run(['java','-cp',d,'CheckV99'],capture_output=True,text=True,timeout=12)
    assert r.returncode==0,r.stderr
    print(r.stdout.strip())
