"""Immutable playback baseline from the user-supplied Stable archive."""
import hashlib
import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

def method_body(source, name):
    match = re.search(r'(?:private|public|protected)\s+(?:static\s+)?[\w<>]+\s+' + name + r'\(', source)
    start = source.index('{', match.start())
    end, depth = start + 1, 1
    while depth:
        depth += (source[end] == '{') - (source[end] == '}')
        end += 1
    return source[start:end].replace('\r\n', '\n').encode('utf-8')

class PlaybackChainLockTest(unittest.TestCase):
    def test_original_playback_chain_is_locked(self):
        lock = json.loads((ROOT / 'tests/playback-chain-lock.json').read_text(encoding='utf-8'))
        for key, expected in lock.items():
            with self.subTest(protected=key):
                path, _, method = key.partition('#')
                data = (ROOT / path).read_bytes()
                if method:
                    data = method_body(data.decode('utf-8'), method)
                self.assertEqual(hashlib.sha256(data).hexdigest(), expected, 'Playback baseline changed')

if __name__ == '__main__':
    unittest.main()
