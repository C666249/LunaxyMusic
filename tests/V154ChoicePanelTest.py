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
material=(src/'ui/LabLiquidGlassDrawable.java').read_text().split('Drawable lightMistPanel(',1)[1].split('// Pixel coordinates',1)[0]
for recipe in ('24f','presetValues(2)','Ui.transientGlass(24f','Ui.functionalGlass(24f'):
    assert recipe in material, recipe
assert 'applyPageMistGlass(card, modalOverlay)' in upd and 'LabLiquidGlassDrawable.lightMistPanel(' in upd
assert 'applyMistGlass(choicePanel, null)' in choice and 'bottomDock.addView(choicePanel,0' in choice
agent_mist=panel.split('void applyMistGlass(',1)[1].split('public void setCallbacks',1)[0]
assert 'LabLiquidGlassDrawable.lightMistPanel(panel, agentStars, null, transcript, null, dim)' in agent_mist
assert 'messages.addView' not in choice and 'RenderEffect' not in native
assert all(x not in native for x in ('showSoftInput','requestFocus()','hideSoftInput','setInputText('))
assert all(x in native for x in ('setOnItemClickListener','settled=true;','submit.send(indices','submit.send(null','SpringMotion.isReducedMotion()','length.getSegment('))
assert 'agentRuntime.choose(form,indices,listener)' in activity and 'agentRuntime.ownsChoice(next)' in activity
assert '其他' in native and 'edit.run()' in native
assert 'setInputText(form.originalRequest)' in choice and 'callbacks.onChoiceSurfaceClosed()' in choice
assert 'updateLatestJumpVisibility()' in choice
assert 'syncChoicePosition()' in panel.split('private void syncKeyboardInset()',1)[1].split('updateFogBounds(paddingTop',1)[0]
assert 'choiceOffset' in panel and 'setPadding(' not in native.split('void applyReveal(',1)[1].split('void enter(',1)[0]
assert 'waiting_confirmation' in panel.split('public void appendAssistant(',1)[1].split('private void revealAssistantAnswer(',1)[0]
print('PASS choice surface contract: identical updater lens preset/fallback, nonrecursive Agent backdrop, sharp foreground, inert option toggles, composer, native typed callbacks; not a pixel test')
