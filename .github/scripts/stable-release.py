"""Write the Stable channel manifest from the verified APK."""
import hashlib
import json
import os
from pathlib import Path
import re

package = os.environ["RELEASE_PACKAGE"]
app = os.environ["RELEASE_APP"]
slug = os.environ["RELEASE_SLUG"]
repo = os.environ["GITHUB_REPOSITORY"]
commit = os.environ["GITHUB_SHA"]
pin = os.environ["SIGNER_SHA256"]
out = Path("stable-out")
identity = re.search(
    r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'",
    (out / "badging.txt").read_text(encoding="utf-8"), re.M,
)
signers = re.findall(
    r"^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-f]{64})$",
    (out / "signer.txt").read_text(encoding="utf-8"), re.M,
)
if repo != f"C666249/{app}" or os.environ["GITHUB_REF"] != "refs/heads/stable":
    raise SystemExit("Invalid Stable release ref")
if not re.fullmatch(r"[0-9a-f]{40}", commit) or signers != [pin]:
    raise SystemExit("Invalid release commit or signing certificate")
if not identity or identity[1] != package:
    raise SystemExit("Unexpected APK package")
code, name = int(identity[2]), identity[3]
if code <= int(os.environ["BASE_VERSION_CODE"]):
    raise SystemExit("Stable version must be newer than the migration baseline")
pattern = r"[0-9]+-stable" if slug == "lunaxy" else r"[0-9]+\.[0-9]+\.[0-9]+"
if not re.fullmatch(pattern, name):
    raise SystemExit("Unexpected Stable version name")
apk = out / f"{app}-Stable-{code}.apk"
(out / "signed.apk").rename(apk)
size = apk.stat().st_size
limit_mb = 250 if slug == "lunaxy" else 160
if not 0 < size <= limit_mb * 1024 * 1024:
    raise SystemExit("Installer exceeds app update size limit")
with apk.open("rb") as stream:
    digest = hashlib.file_digest(stream, "sha256").hexdigest()
manifest = dict(
    channel="stable", sourceBranch="stable", sourceCommit=commit,
    packageName=package, versionCode=code, versionName=name,
    certificateSha256=pin, sha256=digest, sizeBytes=size,
    apkUrl=f"https://github.com/{repo}/releases/download/{slug}-stable-{code}/{apk.name}",
)
# Only the public, user-facing section belongs in the update sheet.
if slug == "lunaxy":
    notes = Path(f"RELEASE_NOTES_V{name.split('-')[0]}.md")
    if notes.is_file():
        body = notes.read_text(encoding="utf-8")
        section = re.search(r"^## 本次更新[ \t]*\n(.*?)(?=^#{1,2} |\Z)", body, re.M | re.S)
        if section:
            lines = [line[2:].strip() for line in section[1].splitlines() if line.startswith("- ") and line[2:].strip()]
            if lines:
                manifest["releaseNotes"] = "\n".join("• " + line for line in lines[:8])[:1000]
(out / "stable-update.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
