package com.xingyu.music.data;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * V95: Isolated READ-ONLY analytics query against the existing v2 personalization DB.
 *
 * Keep PersonalizationStore byte-for-byte identical to the playback chain baseline:
 * analytics must not change playback event writes, DB helper/version or aggregation.
 * No database migration, writes, or additional Agent model requests are performed.
 */
public final class ListeningAnalyticsReader {
    private static final String DB_NAME = "xingyu_personalization_v2.db";
    private static final long DAY_MS = 86_400_000L;
    private static final int EVENT_CAP = 12_000;

    private ListeningAnalyticsReader() { }

    public static ListeningAnalytics.Report read(Context context, int days, int limit) {
        final int windowDays = days == 30 ? 30 : 7;
        final long now = System.currentTimeMillis();
        final File path = context.getApplicationContext().getDatabasePath(DB_NAME);
        if (!path.isFile()) {
            return ListeningAnalytics.analyze(Collections.emptyList(), now, windowDays, limit, false);
        }
        final List<ListeningAnalytics.Event> events = new ArrayList<>();
        final long from = now - 2L * windowDays * DAY_MS;
        boolean truncated = false;
        try (SQLiteDatabase sql = SQLiteDatabase.openDatabase(
                path.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = sql.rawQuery(
                "SELECT event_type,track_key,title,artist,listened_delta_ms,ts "
                + "FROM interaction_event "
                + "WHERE ts>=? AND event_type IN ('play_start','progress','complete','skip','replay') "
                + "ORDER BY ts DESC LIMIT " + (EVENT_CAP + 1),
                new String[]{String.valueOf(from)})) {
            while (cursor.moveToNext()) {
                if (events.size() == EVENT_CAP) { truncated = true; break; }
                events.add(new ListeningAnalytics.Event(cursor.getString(0), cursor.getString(1),
                        cursor.getString(2), cursor.getString(3), cursor.getLong(4), cursor.getLong(5)));
            }
        }
        return ListeningAnalytics.analyze(events, now, windowDays, limit, truncated);
    }
}
