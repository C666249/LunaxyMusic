from pathlib import Path
r=Path(__file__).resolve().parents[1]
s=r/'app/src/main/java/com/xingyu/music'
m=(s/'MainActivity.java').read_text()
g=(s/'ui/LabLiquidGlassDrawable.java').read_text()
b=(s/'ui/LabBackdropFrame.java').read_text()
q=m.split('    private void showPlaybackQueue() {',1)[1].split('\n    }',1)[0]
assert 'presetValues(2)' in q and 'Ui.labOpticalGlass' not in q
assert 'applyPreset(' not in q and 'setOption(' not in q
assert 'setQueuePlayerCapture(true)' in q
for x in ['playback.playAt(position)','playback.moveQueueItem(from, to)','QueueAdapter','presentFractionModal(card, .50f, true)']:assert x in q,x
for x in ['localPreset.clone()','localPreset==null?option','drawSource(rec,fullPlayer,3)','createChainEffect(optical,frost)','case 2:v[15]=5f;v[5]=.12f;']:assert x in g,x
assert 'setRecordingEnabled(false)' in m and 'setQueuePlayerCapture(false)' in m
assert 'recordingEnabled' in b
print('Lab5 queue light-frost optical material contract passed.')
