"""Run the production playhead proof and typed observer without Android or dependencies."""
import tempfile
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PATH = ROOT / 'app/src/main/java/com/xingyu/music'
with tempfile.TemporaryDirectory() as out:
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', out,
                    PATH / 'data/ResolutionAttempt.java',
                    PATH / 'model/PlaybackResolverProgress.java',
                    ROOT / 'tests/MiniResolverProgressCases.java'], check=True, timeout=35)
    subprocess.run(['java', '-ea', '-cp', out,
                    'com.xingyu.music.data.MiniResolverProgressCases'], check=True, timeout=15)
