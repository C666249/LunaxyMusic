"""Supplement the JVM's *executed* V154 choice/withdrawal tests with a cross-file contract
on visual hosting and Android's adapter, where no renderer is available in the GitHub JVM.
tests/android/V154ChoiceInstrumentation.java exercises the real views on an emulator.
"""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
src = root/'app/src/main/java/com/xingyu/music'
panel=(src/'ui/AgentPanel.java').read_text()
native=(src/'ui/AgentChoicePanel.java').read_text()
activity=(src/'MainActivity.java').read_text()
upd=activity.split('void presentLabUpdatePanel(View card)',1)[1].split('void dismissLabUpdatePanel(',1)[0]
choice=panel.split('void showChoice(',1)[1].split('    private void clearChoice(',1)[0]
for recipe in ('24f','LabLiquidGlassDrawable.presetValues(2)','Ui.transientGlass(24f'):
    assert recipe in upd and recipe in choice, recipe
assert 'agentStars,null,transcript,null,null' in choice and 'bottomDock.addView(choicePanel,0' in choice
assert 'messages.addView' not in choice and 'RenderEffect' not in native
assert all(x not in native for x in ('showSoftInput','requestFocus()','hideSoftInput','setInputText('))
assert all(x in native for x in ('setOnItemClickListener','settled=true;','submit.send(indices','submit.send(null','SpringMotion.isReducedMotion()','length.getSegment('))
assert 'agentRuntime.choose(form,indices,listener)' in activity and 'agentRuntime.ownsChoice(next)' in activity
print('PASS choice surface contract: identical updater lens preset/fallback, nonrecursive Agent backdrop, sharp foreground, inert option toggles, composer, native typed callbacks; not a pixel test')
