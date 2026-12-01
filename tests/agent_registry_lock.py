"""Keep all historic Agent tools byte-frozen except the explicitly upgraded playlist add tool.
The baseline fragment is from V98.2, before V99's verified one-shot catalog write.
"""
from pathlib import Path
import hashlib

EXPECTED = "dfbdb17ded2991c9cc5d94cd7a6ed68fbd0915c055365901c647141586a1c2d9"

def assert_legacy_tail_unchanged(registry, root):
    needle = '        add("add_songs_to_playlist",'
    after = '        add("remove_songs_from_playlist",'
    end = '        add("reorder_playlist",'
    assert registry.count(needle) == 1 and registry.count(after) == 1 and registry.count(end) == 1
    base = Path(root) / "tests/baselines"
    add_baseline = (base / "V98_2_add_songs_to_playlist.javafrag").read_text(encoding="utf-8")
    remove_baseline = (base / "V98_2_remove_songs_from_playlist.javafrag").read_text(encoding="utf-8")
    restored = registry[:registry.index(needle)] + add_baseline + remove_baseline + registry[registry.index(end, registry.index(after)):]
    # V106 explicitly upgrades queue placement. Restore only these two owned tool blocks
    # to the V105 bytes before comparing the rest of the historical registry lock.
    for start, end, fixture in [
        ('add_to_queue','edit_play_queue','V105_add_to_queue.javafrag'),
        ('build_smart_queue','audit_playlist','V105_build_smart_queue.javafrag')]:
        a=restored.index('        add("'+start+'",')
        z=restored.index('        add("'+end+'",',a)
        restored=restored[:a]+(base/fixture).read_text(encoding="utf-8")+restored[z:]
    tail = restored[restored.index('        add("get_personalized_recommendations",'):]
    assert hashlib.sha256(tail.encode("utf-8")).hexdigest() == EXPECTED, "An unrelated legacy Agent tool was changed"
