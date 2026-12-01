"""V107 regression: progressive rich-text reveal without half-Markdown parsing or Runtime changes."""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[1]
ui=(root/'app/src/main/java/com/xingyu/music/ui/AgentPanel.java').read_text(encoding='utf-8')
md=(root/'app/src/main/java/com/xingyu/music/ui/MarkdownRenderer.java').read_text(encoding='utf-8')
mirror=(root/'qa/android-project/app/src/main/java/com/xingyu/music/ui/AgentPanel.java').read_text(encoding='utf-8')
assert mirror==ui
assert 'new SpannableStringBuilder(bubble.getText())' in ui, 'parse completed Markdown once'
assert 'bubble.setText(complete.subSequence(0, end), TextView.BufferType.SPANNABLE)' in ui
assert 'MarkdownRenderer.apply(bubble, text.trim())' in ui, 'existing rich Markdown pipeline is retained'
assert ui.count('MarkdownRenderer.apply(')==1, 'incremental reveal must never reparse incomplete Markdown'
assert 'applySongLinks(bubble)' in ui, 'existing clickable Song spans are preserved'
assert 'stopAnswerReveal(false);' in ui and 'stopAnswerReveal(true);' in ui
assert 'if (sequence != revealGeneration || revealingAnswer != bubble) return;' in ui
assert 'if (followLatest) scheduleFollowLatest();' in ui, 'respect V105 reader-scrolled-away behavior'
assert 'SpringMotion.isReducedMotion()' in ui
assert '.setDuration(AgentAnswerReveal.durationMillis(complete.length()))' in ui
assert '.put("stream", false)' in (root/'app/src/main/java/com/xingyu/music/agent/AgentRuntime.java').read_text(), 'must not introduce a partial SSE transport under the toolchain'
source=root/'app/src/main/java/com/xingyu/music/ui/AgentAnswerReveal.java'
java='''import com.xingyu.music.ui.AgentAnswerReveal;
public class V107Runner {
 private static void c(boolean v){if(!v)throw new AssertionError("boundary or timing");}
 public static void main(String[] a){
   String s="**标题** 🌙🎵 e\\u0301 [歌曲](https://example.com)";
   for(int i=0;i<=s.length();i++){
      int end=AgentAnswerReveal.safeEnd(s,i);
      c(end>=i && end<=s.length());
      if(end>0 && end<s.length())c(!(Character.isHighSurrogate(s.charAt(end-1))&&Character.isLowSurrogate(s.charAt(end))));
   }
   c(AgentAnswerReveal.safeEnd(s,-2)==0);
   c(AgentAnswerReveal.safeEnd(s,9999)==s.length());
   c(AgentAnswerReveal.durationMillis(5)==620L);
   c(AgentAnswerReveal.durationMillis(100000)==3800L);
   System.out.println("PASS V107 Unicode-safe incremental boundary and Markdown-preservation contract");
 }
}'''
with tempfile.TemporaryDirectory() as d:
 p=Path(d)/'V107Runner.java';p.write_text(java,encoding='utf-8')
 compile=subprocess.run(['javac','-encoding','UTF-8','-d',d,str(source),str(p)],capture_output=True,text=True,timeout=25)
 assert compile.returncode==0,compile.stderr
 run=subprocess.run(['java','-cp',d,'V107Runner'],capture_output=True,text=True,timeout=12)
 assert run.returncode==0,run.stderr
 print(run.stdout.strip())
