"""Exercise Stable manifest gate without production keys or GitHub mutations."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

script = Path(__file__).resolve().parents[1] / ".github/scripts/stable-release.py"
pin = "57ad983bf70aec4d668d2a0e6f7ea850afd0f0724f021f926372bf27b28eeddb"
head = "a" * 40
default_package = "com.xingyu.music"
payload = b"manifest regression fixture; not a signed APK"

def scenario(*, code=1522, package=default_package, signers=(pin,), ref="refs/heads/stable", notes=False, success=False):
    env = dict(os.environ, RELEASE_PACKAGE=default_package, RELEASE_APP="LunaxyMusic",
               RELEASE_SLUG="lunaxy", GITHUB_REPOSITORY="C666249/LunaxyMusic",
               GITHUB_SHA=head, SIGNER_SHA256=pin, GITHUB_REF=ref, BASE_VERSION_CODE="1512")
    with tempfile.TemporaryDirectory() as temp:
        out = Path(temp) / "stable-out"
        out.mkdir()
        if notes:
            (Path(temp)/"RELEASE_NOTES_V152.md").write_text("# V152\n\n## 本次更新\n\n- 优化播放\n- 更多选择\n\n## 验收\n- Internal\n", encoding="utf-8")
        (out / "signed.apk").write_bytes(payload)
        (out / "badging.txt").write_text(f"package: name='{package}' versionCode='{code}' versionName='152-stable'\n")
        (out / "signer.txt").write_text("".join(
            f"Signer #{index} certificate SHA-256 digest: {digest}\n"
            for index, digest in enumerate(signers, 1)
        ))
        run = subprocess.run([sys.executable, str(script)], cwd=temp, env=env, capture_output=True, text=True)
        path = out / "stable-update.json"
        if not success:
            assert run.returncode != 0 and not path.exists(), (run.returncode, run.stderr)
            return
        assert run.returncode == 0, run.stderr
        manifest = json.loads(path.read_text())
        if notes:
            assert manifest.pop("releaseNotes", None) == "• 优化播放\n• 更多选择", manifest
        assert manifest == dict(channel="stable", sourceBranch="stable", sourceCommit=head, packageName=default_package,
                                versionCode=1522, versionName="152-stable", certificateSha256=pin,
                                sha256=hashlib.sha256(payload).hexdigest(), sizeBytes=len(payload),
                                apkUrl="https://github.com/C666249/LunaxyMusic/releases/download/lunaxy-stable-1522/LunaxyMusic-Stable-1522.apk")
        assert (out / "LunaxyMusic-Stable-1522.apk").read_bytes() == payload

scenario(success=True)
scenario(success=True, notes=True)
scenario(signers=("b" * 64,))
scenario(signers=(pin, pin))
scenario(package="com.xingyu.music.animationqa")
scenario(code=1512)
scenario(ref="refs/heads/v152-integration")
print("PASS: seven Stable package, certificate, version, branch and manifest integrity cases")
