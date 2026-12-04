from pathlib import Path
r=Path(__file__).resolve().parents[1]
s=r/'app/src/main/java/com/xingyu/music'
g=(s/'ui/LabLiquidGlassDrawable.java').read_text()
m=(s/'MainActivity.java').read_text()
u=(s/'update/LabUpdater.java').read_text()
for x in ['rimWidth','fresnelPower','cos(angle)','dyeColor','darkEdge','glintPower','KEYS.length','asin','backdrop.eval']:assert x in g,x
for x in ['homeTools.addAction(IconView.Type.LAYERS','液态玻璃调控室','检查 Lab 更新']:assert x in m,x
assert '经典厚边' in g or '经典厚边' in m
for x in ['lunaxy-lab-channel/lab-update.json','cert(next)','cert(old)','SHA-256','getPackageArchiveInfo','canRequestPackageInstalls','apk.delete()','USER_ACTION_REQUIRED']:assert x in u,x
print('Lab3 glass and updater source contract passed.')
