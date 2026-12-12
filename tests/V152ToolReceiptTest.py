"""Run real Tool Outcome JVM tests with the pinned org.json dependency."""
from pathlib import Path
from urllib.request import urlopen
import hashlib
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
expected = "3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed"
with tempfile.TemporaryDirectory() as directory:
    dst = Path(directory)
    jar = Path(os.environ["LUNAXY_TRACE_JSON_JAR"]) if "LUNAXY_TRACE_JSON_JAR" in os.environ else dst / "org-json.jar"
    if not jar.exists():
        with urlopen("https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar", timeout=30) as response:
            jar.write_bytes(response.read(128 * 1024))
    if hashlib.sha256(jar.read_bytes()).hexdigest() != expected:
        raise SystemExit("Unexpected org.json test dependency digest")
    source = root / "app/src/main/java/com/xingyu/music/ui/AgentToolOutcome.java"
    test = root / "tests/V152ToolReceiptTest.java"
    subprocess.run(["javac", "-encoding", "UTF-8", "-cp", str(jar), "-d", str(dst), str(source), str(test)], check=True)
    subprocess.run(["java", "-cp", os.pathsep.join((str(dst), str(jar))), "com.xingyu.music.ui.V152ToolReceiptTest"], check=True)
