from pathlib import Path
r=Path(__file__).resolve().parents[1]
s=r/'app/src/main/java/com/xingyu/music'
g=(s/'ui/LabLiquidGlassDrawable.java').read_text()
m=(s/'MainActivity.java').read_text()
for x in ['"frostRadius"','createBlurEffect(fog,fog','createChainEffect(optical,frost)','else lens.setRenderEffect(optical)','current[15]*2.5f','PRESET_NAMES','applyPreset']:assert x in g,x
for x in ['背景雾化','presetScroll','applyPreset(this, target[0], preset)']:assert x in m,x
import re
for key in ['KEYS','LABELS','DEFAULT','MIN','MAX','UNIT']:
    match=re.search(r'\b'+key+r'\s*=\s*\{([^}]+)\}',g)
    assert match and len(match[1].split(','))==16,key
print('Lab4 blur and presets source checks passed; optical appearance needs device test.')
