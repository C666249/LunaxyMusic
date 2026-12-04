from pathlib import Path

root = Path(__file__).resolve().parents[1] / "app/src/main/java/com/xingyu/music"
activity = (root / "MainActivity.java").read_text(encoding="utf-8")
glass = (root / "ui/LabLiquidGlassDrawable.java").read_text(encoding="utf-8")
flight = (root / "ui/PlayerSurfaceMorphView.java").read_text(encoding="utf-8")
updater = (root / "update/LabUpdater.java").read_text(encoding="utf-8")
assert 'MINI_PLAYER("mini.")' in glass and 'RECOMMENDATIONS("recommendations.")' in glass
assert 'if (!prefs.contains(key)) edit.putFloat(key, prefs.getFloat(KEYS[i], DEFAULT[i]));' in glass
assert 'option(owner.getContext(),surface,i)' in glass
assert 'setOption(MainActivity.this,surface,index,next)' in activity
assert 'Surface.RECOMMENDATIONS' in activity and 'Surface.MINI_PLAYER' in flight
assert 'ProgressDialog' not in updater and 'AlertDialog' not in updater
assert 'cancelOnDismiss' in updater and 'session.commit' in updater
assert 'modalOverlay, LabLiquidGlassDrawable.presetValues(2)' in activity
print("Lab 9 profile isolation and light-frost update surfaces verified.")
