"""Real registry, native plan/commit/readback and V106 bridge coordinator, synthetic player ports."""
from pathlib import Path
from tempfile import TemporaryDirectory
from v152_registry_fixture import fixture, put, run, ROOT

with TemporaryDirectory() as directory:
    d=Path(directory)
    sources,jar=fixture(d)
    put(d,'QueuePosition154.java', (ROOT/'tests/QueuePosition154.java').read_text())
    run(d,sources+[ROOT/'tests/FakeMusicEnv.java'],jar,'com.xingyu.music.agent.QueuePosition154')
