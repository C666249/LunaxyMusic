from pathlib import Path
root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java/com/xingyu/music'
glass=(src/'ui/LabLiquidGlassDrawable.java').read_text()
main=(src/'MainActivity.java').read_text()
stars=(src/'ui/StarfieldView.java').read_text()
page=(src/'ui/LabBackdropFrame.java').read_text()
for t in ['createRuntimeShaderEffect(shader,"backdrop")','backdrop.eval','asin','tan(ti-tt)','drawSource(rec,stars,0)','drawSource(rec,page,2)','AppearanceSystem.reduceTransparency()']:
    assert t in glass,t
assert 'applyLabGlass(navHost, 36f)' in main
assert 'applyLabGlass(miniBar, 23f)' in main
assert 'drawLabCapturedFrame' in stars and 'drawCaptured' in page
assert 'applicationId = "com.xingyu.music.lab"' in (root/'app/build.gradle.kts').read_text()
print('Lab 2 native glass source contract verified; runtime shader and visual result require Android device.')
