from pathlib import Path
import hashlib
root=Path(__file__).resolve().parents[1]
new=root/'app/src/main/java/com/xingyu/music'
expected = {
    'agent/AgentRuntime.java': 'a3b7ebf1b13cb08d10cecc8585531c442bfd04405fe53c7c1012e3541ab22f9c',
    'data/LibraryStore.java': '679bae99e6dbeb2a56511380da7422f07198406f4b4dd4d67cc393fc83dce15a',
    'ui/AgentFogBackdrop.java': 'ae935b537b49899802b23b16f0e064637ac391c34a49a479da9d0c582adc38cb',
}
for rel, digest in expected.items():
    assert hashlib.sha256((new/rel).read_bytes()).hexdigest() == digest, f'V101 core drift: {rel}'
assert 'getWidth() / 3f' in (new/'ui/AgentPanel.java').read_text()
assert 'float threshold=width*.23f;' in (new/'ui/AgentPanel.java').read_text()
assert 'new android.view.animation.PathInterpolator' in (new/'ui/AgentSessionDrawer.java').read_text()
assert 'startToolStep(name, friendly, args);' in (new/'ui/AgentPanel.java').read_text()
assert 'finishToolStep(name, success, preview);' in (new/'ui/AgentPanel.java').read_text()
trace=(new/'ui/AgentTraceCard.java').read_text()
assert 'timelineHost.addView(row, lp);' in trace and 'toolSteps.size() - 1' in trace
row=(new/'ui/AgentToolTimelineRow.java').read_text()
for symbol in ('setExpanded(!expanded)','statusIcon.finish(success)','addCodeRow("调用工具"','addCodeRow("调用参数"','addCodeRow("返回结果"','CREDENTIALS.matcher','BEARER.matcher','durationLabel.setText','details.measure','heightAnimation = ValueAnimator.ofInt'):
    assert symbol in row, symbol
for rel in ['ui/AgentPanel.java','ui/AgentSessionDrawer.java','ui/AgentTraceCard.java','ui/AgentToolTimelineRow.java','ui/AgentStatusMorphView.java']:
    assert (new/rel).read_bytes()==(root/'qa/android-project/app/src/main/java/com/xingyu/music'/rel).read_bytes(), f'QA mismatch: {rel}'
print('PASS V103 strict V101 preservation, half-travel drawer, real event timeline, private values masking, dual-code mirrors')
