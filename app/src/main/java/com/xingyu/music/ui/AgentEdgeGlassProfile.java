package com.xingyu.music.ui;

/** Edge distances are measured inward from the screen or the visible dock edge during IME motion. */
record AgentEdgeGlassProfile(int blurDp, float opacity, float blurMix, float saturation,
                             int startDp, int endDp, float smoothness, int tintRgb) {
    static final AgentEdgeGlassProfile TOP = new AgentEdgeGlassProfile(28, 1f, .73f, .68f, 0, 258, 1f, 0x000000);
    static final AgentEdgeGlassProfile BOTTOM = new AgentEdgeGlassProfile(28, 1f, .73f, 1.20f, 122, 258, 1f, 0x000000);

    float coverageAt(float distanceDp) {
        float t = Math.max(0f, Math.min(1f, (distanceDp - startDp) / (endDp - startDp)));
        float smoothstep = t * t * (3f - 2f * t);
        return 1f - (t + (smoothstep - t) * smoothness);
    }
}
