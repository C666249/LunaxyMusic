"""Run the real V106 queue placement/insertion Java code with a player-API simulator."""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[1]
agent=root/'app/src/main/java/com/xingyu/music/agent'
src=r'''
import java.util.*;
import com.xingyu.music.agent.*;
public class CheckQueue106 {
 static void ck(boolean value, String msg) { if (!value) throw new AssertionError(msg); }
 static class Port implements AgentQueueInsertion.Port<String> {
   List<String> songs; int current;
   Port(int i, String... values) { current=i; songs=new ArrayList<>(Arrays.asList(values)); }
   public List<String> snapshot() { return new ArrayList<>(songs); }
   public int currentIndex(){return current;}
   public String key(String s){return s;}
   public void enqueueEnd(String s){
     if(songs.isEmpty()){ songs.add(s);current=0;return; }
     int old=songs.indexOf(s);
     if(old==current)return;
     if(old>=0){songs.remove(old);if(old<current)current--;}
     songs.add(s);
   }
   public void move(int from,int to){
     String playing=songs.get(current);
     songs.add(to,songs.remove(from));
     current=songs.indexOf(playing);
   }
   void inserted(int slot,String... added) {AgentQueueInsertion.insert(Arrays.asList(added),slot,this);}
   void same(String...expected){ck(songs.equals(Arrays.asList(expected)),songs+" != "+Arrays.toString(expected));}
 }
 public static void main(String[]args){
   ck(AgentQueuePlacement.resolve("next",-1,0,0,5)==-1,"default next");
   ck(AgentQueuePlacement.resolve("end",-1,0,0,5)==-2,"end");
   ck(AgentQueuePlacement.resolve("next",-1,3,0,5)==3,"third after");
   ck(AgentQueuePlacement.resolve("next",-1,0,3,5)==2,"third before");
   ck(AgentQueuePlacement.resolve("index",0,0,0,5)==0,"head");
   ck(AgentQueuePlacement.resolve("index",5,0,0,5)==5,"tail");
   boolean invalid=false;try{AgentQueuePlacement.resolve("index",6,0,0,5);}catch(IllegalArgumentException e){invalid=true;}ck(invalid,"reject out of bounds");
   invalid=false;try{AgentQueuePlacement.resolve("index",2,3,0,5);}catch(IllegalArgumentException e){invalid=true;}ck(invalid,"reject ambiguous");
   Port p=new Port(0,"A","B","C","D");p.inserted(2,"X","Y");p.same("A","B","X","Y","C","D");ck(p.current==0,"current unchanged");
   Port q=new Port(2,"A","B","C","D");q.inserted(0,"X","Y");q.same("X","Y","A","B","C","D");ck(q.current==4,"playing anchor preserved");
   Port r=new Port(0,"A","B","C","D");r.inserted(4,"B","X");r.same("A","C","D","B","X");ck(r.current==0,"existing relocates without duplicate");
   Port t=new Port(0,"A","B","C");t.inserted(1,"X","X","Y");t.same("A","X","Y","B","C");
   Port z=new Port(1,"A","B","C");invalid=false;try{z.inserted(0,"X","B");}catch(IllegalArgumentException e){invalid=true;}ck(invalid,"reject playing track");z.same("A","B","C");
   Port v=new Port(0,"A","B","C");v.inserted(3,"X","Y");v.same("A","B","C","X","Y");
   System.out.println("PASS V106 queue planner + multi-track stable insertion: 17 checks");
 }
}
'''
with tempfile.TemporaryDirectory() as d:
 p=Path(d)/'CheckQueue106.java';p.write_text(src)
 cmd=['javac','-encoding','UTF-8','-d',d,str(p),str(agent/'AgentQueueInsertion.java'),str(agent/'AgentQueuePlacement.java')]
 result=subprocess.run(cmd,capture_output=True,text=True,timeout=25)
 assert result.returncode==0,result.stderr
 result=subprocess.run(['java','-cp',d,'CheckQueue106'],capture_output=True,text=True,timeout=10)
 assert result.returncode==0,result.stderr
 print(result.stdout.strip())
