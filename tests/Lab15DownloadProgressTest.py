from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = root / "app/src/main/java/com/xingyu/music/update/UpdateDownloadProgress.java"

with tempfile.TemporaryDirectory() as tmp:
    test = Path(tmp) / "ProgressCheck.java"
    test.write_text("""
package com.xingyu.music.update;
final class ProgressCheck {
    public static void main(String[] args) {
        check(0, 10000, "0.0%");
        check(9560, 10000, "95.6%");
        check(959, 1000, "95.9%");
        check(99999, 100000, "99.9%");
        check(100000, 100000, "100.0%");
        check(262144000 - 1, 262144000, "99.9%");
    }
    private static void check(long received, long total, String expected) {
        String actual = UpdateDownloadProgress.label(UpdateDownloadProgress.inTenths(received, total));
        if (!actual.equals(expected)) throw new AssertionError(actual + " != " + expected);
    }
}
""", encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", tmp, str(source), str(test)], check=True)
    subprocess.run(["java", "-cp", tmp, "com.xingyu.music.update.ProgressCheck"], check=True)

print("PASS: download percentages are byte-based and retain one decimal")
