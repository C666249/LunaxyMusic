"""V119: prove that only the 2 explicitly authorized Agent setup UI insertions changed MainActivity."""
from pathlib import Path
import hashlib

APPROVED_V118_MAIN_SHA256 = '06550d50915d683a08caa401f1bd4eca3beb81f18982dccdbe48b85fde1f2d03'

def verify_main_activity_v119(path):
    text = Path(path).read_text(encoding='utf-8')
    anchor1 = '        // V119: model setup help only.'
    end1 = '        agentConfigHelp.setOnClickListener(v -> showAgnesKeyGuide());\n'
    anchor2 = '    /** V119: a local read-only onboarding guide.'
    end2 = '    private EditText agentSettingInput('
    assert text.count(anchor1) == 1 and text.count(anchor2) == 1
    a = text.index(anchor1)
    b = text.index(end1, a) + len(end1)
    text = text[:a] + text[b + 1:]  # The inserted header had its own separator newline.
    a = text.index(anchor2)
    b = text.index(end2, a)
    text = text[:a] + text[b:]
    assert hashlib.sha256(text.encode('utf-8')).hexdigest() == APPROVED_V118_MAIN_SHA256, 'MainActivity changed outside approved V119 onboarding UI'
    assert 'showAgnesKeyGuide()' in Path(path).read_text()
    return True
