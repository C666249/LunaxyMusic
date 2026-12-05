from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/xingyu/music/ui"

with tempfile.TemporaryDirectory() as tmp:
    test = Path(tmp) / "ProfileCheck.java"
    test.write_text("""
package com.xingyu.music.ui;
final class ProfileCheck {
    public static void main(String[] args) {
        check(AgentEdgeGlassProfile.TOP, 0, .68f);
        check(AgentEdgeGlassProfile.BOTTOM, 122, 1.2f);
    }
    private static void check(AgentEdgeGlassProfile edge, int start, float saturation) {
        equal(edge.blurDp(), 28);
        equal(edge.opacity(), 1);
        equal(edge.blurMix(), .73f);
        equal(edge.saturation(), saturation);
        equal(edge.startDp(), start);
        equal(edge.endDp(), 258);
        equal(edge.smoothness(), 1);
        if (edge.tintRgb() != 0) throw new AssertionError("not black");
        equal(edge.coverageAt(0), 1);
        equal(edge.coverageAt(start), 1);
        equal(edge.coverageAt(start + (258 - start) * .25f), .84375f);
        equal(edge.coverageAt(start + (258 - start) * .5f), .5f);
        equal(edge.coverageAt(258), 0);
        equal(edge.coverageAt(300), 0);
    }
    private static void equal(float actual, float expected) {
        if (Math.abs(actual - expected) > .0001f) throw new AssertionError(actual + " != " + expected);
    }
}
""", encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", tmp,
                    str(ui / "AgentEdgeGlassProfile.java"), str(test)], check=True)
    subprocess.run(["java", "-cp", tmp, "com.xingyu.music.ui.ProfileCheck"], check=True)

print("PASS: approved Agent glass settings and edge-relative smoothstep")
