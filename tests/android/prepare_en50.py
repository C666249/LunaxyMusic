"""QA-only adaptation of the strict Mandarin scorer to the fixed English cohort."""
import hashlib
import json
import re
import sys
from pathlib import Path

def replace_once(s, old, new):
    if s.count(old) != 1:
        raise ValueError("Unexpected upstream test instrument; refusing to modify ambiguous text")
    return s.replace(old, new, 1)

root = Path(sys.argv[1])
data = json.loads(Path(sys.argv[2]).read_text(encoding='utf-8'))
assert data['schema'] == 1 and data['cohort'] == 'en50'
tracks = [(t['title'], t['artist']) for t in data['tracks']]
assert len(tracks) == len(set(tracks)) == 50 and len({f'{t} {a}' for t,a in tracks}) == 50
assert all(re.fullmatch(r"""[A-Za-zÀ-ÖØ-öø-ÿ0-9 .,'!&()-]+""", s) for pair in tracks for s in pair)
names = tuple(f'{t} {a}' for t, a in tracks)
digests = {str(k): hashlib.sha256(('\n'.join(names[:k])+'\n').encode()).hexdigest() for k in (20,30,50)}

path = root / 'tests/android/PlaybackEvidenceInstrumentation.java'
java = path.read_text(encoding='utf-8')
decl = re.search(r'String\[\]\[\] SONGS=\{.*?\};', java, re.S).group()
playlist = ',\n'.join('        {' + json.dumps(t, ensure_ascii=False) + ',' + json.dumps(a, ensure_ascii=False) + '}' for t,a in tracks)
java = replace_once(java, decl, 'String[][] SONGS={\n' + playlist + '\n    };')
java = replace_once(java, 'if(!title.equals(candidate.title)', 'if(!title.equalsIgnoreCase(candidate.title)')
path.write_text(java, encoding='utf-8')

path = root / 'tests/android/playback_gate.py'
gate = path.read_text(encoding='utf-8')
old = re.search(r'SONGS = \(\n.*?\n\)', gate, re.S).group()
gate = replace_once(gate, old, 'TRACKS = ' + repr(tracks) + '\nSONGS = ' + repr(names))
old = re.search(r'DIGESTS = \{\n.*?\n\}', gate, re.S).group()
gate = replace_once(gate, old, 'DIGESTS = ' + repr(digests))
gate = replace_once(gate, 'title, artist = name.split()', 'title, artist = TRACKS[slot - 1]\n    token_title = "(?i:" + re.escape(title) + ")"')
gate = replace_once(gate, "'^catalog_selected ' + name +", "'^catalog_selected ' + re.escape(name) +")
gate = replace_once(gate, "'^verified_progress ' + title +", "'^verified_progress ' + token_title +")
gate = replace_once(gate, "'^PLAYBACK_STATE ' + title +", "'^PLAYBACK_STATE ' + token_title +")
gate = replace_once(gate, "if (int(number) != slot or key != f'{title}|", "title_key = ''.join(c for c in title.lower() if c not in string.punctuation and not c.isspace())\n        if (int(number) != slot or key != f'{title_key}|")
gate = replace_once(gate, "song['title'] != title", "song['title'].casefold() != title.casefold()")
# Keep the original Chinese fixture tests in the original tree. This generated
# scorer has an English fixture for multiword artist/title, punctuation and
# native identity; all remaining evidence requirements are the original ones.
i, end = gate.index('def self_test():'), gate.index("if __name__ == '__main__':")
gate = gate[:i] + '''def self_test():
    manifest()
    slot = SONGS.index("Mr. Brightside The Killers") + 1
    sample = f"""playback_entry=MainActivity.agentPlaySong_to_playPickedSong
catalog_selected Mr. Brightside The Killers sources=QQ duration_ms=222000
online_slot={slot} target_key=mrbrightside|thekillers|111
media3_live_ready duration_ms=222000
verified_progress Mr. Brightside from_ms=500 to_ms=1700
PLAYBACK_STATE Mr. Brightside elapsed_ms=1400 {{"connected":true,"playing":true,"position_ms":1700,"duration_ms":222000,"song":{{"title":"Mr. Brightside","artist":"The Killers","key":"mrbrightside|thekillers|111"}}}}
14:31:11.078  playback-ok  provider / lx-script / QQ/320k / backend=lx:qdy / confidence 100% / Media3 READY / 1201ms
online_result Mr. Brightside The Killers PLAYING_AND_ADVANCING
INSTRUMENTATION_CODE: -1"""
    assert read_slot(slot, sample)['status'] == OK
    for old,new in [('Mr.','MrX'),('The Killers','The Killer'),('Media3 READY','HTTP 200'),('1700','1000'),('222000','59000')]:
        assert read_slot(slot, sample.replace(old,new))['status'] != OK
    assert read_slot(slot-1, sample)['status'] != OK
    print('PASS: 50-track English manifest and exact Media3 evidence fixture')

''' + gate[end:]
path.write_text(gate, encoding='utf-8')
