"""Prove the only Runtime changes vs V108 are the local music action gate and model instruction."""
from pathlib import Path
import hashlib
root=Path(__file__).resolve().parents[1]
s=(root/'app/src/main/java/com/xingyu/music/agent/AgentRuntime.java').read_text(encoding='utf8')
original_gate=(root/'tests/baselines/V108_RuntimeGateOriginal.txt').read_text(encoding='utf8')
start=s.index('    private static boolean sideEffectAllowed(')
end=s.index('    private static String preview(',start)
new_instruction='"用户要求创建歌单、编辑歌单、加歌、移除歌曲、调整队列或切歌时，直接调用对应本地工具，无需先询问或等待二次授权；自然语言中夹有歌名或歌单名也一样。"+ "对于没有由用户要求的删除或其他修改动作不要擅自进行。"'
old_instruction='"创建/改名/删除歌单、修改歌单内容、修改播放队列、切换播放歌单都属于副作用操作，只在用户明确要求时执行。"'
assert new_instruction in s, 'New music-permission instruction absent'
old=s[:start]+original_gate+s[end:]
old=old.replace(new_instruction,old_instruction)
assert hashlib.sha256(old.encode('utf8')).hexdigest()=='632fcbac2d5cef8a033e91575dc154d13eeb0eea59651a770715f3cde9e6ee61', 'Runtime modified beyond approved policy gate and one prompt sentence'
assert 'if (!"open_external_browser".equals(toolName)) return true;' in s
print('PASS V109 runtime main loop/network/tool flow byte-protected against V108 baseline')
