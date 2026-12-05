from pathlib import Path

root = Path(__file__).resolve().parents[1]
source = root / "app/src/main/java/com/xingyu/music"
transfer = (source / "data/PortableBackup.java").read_text(encoding="utf-8")
for store in ("xingyu_library_v3", "xingyu_personalization_v2.db", "source_health_v8",
              "lunaxy_track_routes_v1", "lunaxy_search_perf_v2", "lunaxy_agent_conversations_v97.db"):
    assert store in transfer, store
assert "record.startsWith" not in transfer
assert "assertEntry" in transfer and "validateDatabase" in transfer and "getNoBackupFilesDir()" in transfer
assert "api_key" not in transfer and "wake_templates" not in transfer
assert "applyPending(this)" in (source / "LunaxyApplication.java").read_text(encoding="utf-8")
assert "HORIZONTAL_DRAWER" in (source / "ui/FluidToolDock.java").read_text(encoding="utf-8")
print("PASS: portable data families, cold restore and horizontal home drawer")
