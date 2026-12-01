package com.xingyu.music.data;

import android.content.Context;
import android.content.SharedPreferences;
/** Explicit user refresh only; avoids changes to the playback-locked V96 RecommendationEngine. */
public final class RecommendationRefreshV97 {
    private RecommendationRefreshV97() { }
    public static void invalidateDailySnapshot(Context context) {
        SharedPreferences p=context.getApplicationContext().getSharedPreferences("xingyu_recommend_v2",Context.MODE_PRIVATE);
        // The next call still runs the R13/V96 algorithm, including its novelty/exposure filter.
        p.edit().remove("daily_day").apply();
    }

    public static void invalidatePrivateSnapshot(Context context) {
        SharedPreferences p=context.getApplicationContext().getSharedPreferences("xingyu_recommend_v2",Context.MODE_PRIVATE);
        p.edit()
                .remove("private_engine")
                .remove("private_songs")
                .remove("reason_private")
                .remove("private_generated_at")
                .apply();
    }
}
