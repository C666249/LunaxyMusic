"""CI only: replace the fetched body in an isolated debug build, not in release source."""
from pathlib import Path
p = Path("app/src/main/java/com/xingyu/music/update/LabUpdater.java")
s = p.read_text()
old = '                JSONObject m=new JSONObject(readText(selected.manifest));'
assert s.count(old) == 1
s = s.replace(old, '''                String mode;
                try (InputStream in = new FileInputStream(new File(a.getFilesDir(),"update-qa-mode"))) {
                    mode = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
                }
                android.util.Log.i("LunaxyUpdaterQA", "manifest request " + mode);
                if ("offline".equals(mode)) throw new java.net.SocketTimeoutException("QA offline");
                int qCode = "old".equals(mode) ? 1732 : 1742;
                PackageInfo qa = a.getPackageManager().getPackageInfo(selected.packageName,signFlags());
                JSONObject m=new JSONObject().put("versionCode",qCode)
                  .put("versionName",("old".equals(mode) ? "173" : "174")+"-stable")
                  .put("apkUrl",selected.apk(qCode)).put("sha256","a".repeat(64))
                  .put("certificateSha256",cert(qa)).put("sizeBytes",90L*1024*1024)
                  .put("packageName",selected.packageName).put("channel",selected.id)
                  .put("sourceBranch",selected.id).put("sourceCommit","a".repeat(40))
                  .put("releaseNotes","Android QA fixture only");''')
p.write_text(s)
