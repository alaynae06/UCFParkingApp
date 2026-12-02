package com.example.myapplication;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.format.DateUtils;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

/**
 * Saves the live garage numbers over time (garage_history table) and turns them into the
 * "Busy times" chart and the "likely full in ~X min" estimate.
 *
 * UCF's page only shows the current numbers, so history builds up from the day the app is used:
 * a row is saved each time the map screen reads parking.ucf.edu (at most every SAVE_EVERY_MS per garage).
 */
public final class HistoryStore {

    /** Don't save the same garage more often than this. */
    private static final long SAVE_EVERY_MS = 10 * DateUtils.MINUTE_IN_MILLIS;

    /** Keep about a semester of history. */
    private static final long KEEP_MS = 16 * DateUtils.WEEK_IN_MILLIS;

    /** The chart shows 7 AM to 9 PM. */
    public static final int FIRST_HOUR = 7;
    public static final int HOURS = 15;

    private HistoryStore() { }

    // =====================================================================
    // Saving
    // =====================================================================

    /** Saves the latest live numbers for every garage (skips garages saved in the last 10 min). */
    // Results are remembered for a while so redrawing screens doesn't re-query the database
    // over and over (that froze the screen). Cleared whenever new numbers are saved.
    private static final long BUSY_CACHE_MS = 5 * DateUtils.MINUTE_IN_MILLIS;
    private static final long RATE_CACHE_MS = DateUtils.MINUTE_IN_MILLIS;
    private static final Map<String, BusyTimes> busyCache = new HashMap<>();
    private static final Map<String, Double> rateCache = new HashMap<>();
    private static final Map<String, Long> busyCacheTime = new HashMap<>();
    private static final Map<String, Long> rateCacheTime = new HashMap<>();

    private static void clearCache() {
        busyCache.clear();
        rateCache.clear();
        busyCacheTime.clear();
        rateCacheTime.clear();
    }

    public static void record(Context c, Map<String, GarageApi.Live> latest) {
        if (latest.isEmpty()) return;
        clearCache();
        long now = System.currentTimeMillis();
        Calendar cal = Calendar.getInstance();
        int dayKey = cal.get(Calendar.YEAR) * 10000 + (cal.get(Calendar.MONTH) + 1) * 100
                + cal.get(Calendar.DAY_OF_MONTH);

        SQLiteDatabase db = db(c);
        db.beginTransaction();
        try {
            db.delete(HistoryDbHelper.HISTORY, HistoryDbHelper.H_TIME + " < ?",
                    new String[]{String.valueOf(now - KEEP_MS)});

            for (Map.Entry<String, GarageApi.Live> e : latest.entrySet()) {
                if (lastSaved(db, e.getKey()) > now - SAVE_EVERY_MS) continue;
                ContentValues v = new ContentValues();
                v.put(HistoryDbHelper.H_GARAGE, e.getKey());
                v.put(HistoryDbHelper.H_PERCENT, e.getValue().percentFull);
                v.put(HistoryDbHelper.H_LEFT, e.getValue().spacesLeft);
                v.put(HistoryDbHelper.H_TIME, now);
                v.put(HistoryDbHelper.H_DAY, dayKey);
                v.put(HistoryDbHelper.H_WEEKDAY, cal.get(Calendar.DAY_OF_WEEK));
                v.put(HistoryDbHelper.H_HOUR, cal.get(Calendar.HOUR_OF_DAY));
                db.insert(HistoryDbHelper.HISTORY, null, v);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static long lastSaved(SQLiteDatabase db, String garage) {
        try (Cursor cur = db.query(HistoryDbHelper.HISTORY, new String[]{"MAX(" + HistoryDbHelper.H_TIME + ")"},
                HistoryDbHelper.H_GARAGE + " = ?", new String[]{garage}, null, null, null)) {
            return cur.moveToFirst() && !cur.isNull(0) ? cur.getLong(0) : 0;
        }
    }

    // =====================================================================
    // Busy times chart
    // =====================================================================

    /** Average % full per hour (7 AM - 9 PM) and how many different days it's based on. */
    public static final class BusyTimes {
        public final double[] percent = new double[HOURS];   // -1 = no data for that hour
        public int days;                                     // different days with data
        public boolean sameWeekday;                          // true = only today's weekday was used

        public boolean hasData() {
            return days > 0;
        }
    }

    /**
     * Uses only today's weekday (e.g. past Tuesdays) if there is any; otherwise every day
     * recorded so far. Returns days == 0 if there's no history for this garage yet.
     */
    public static BusyTimes busyTimes(Context c, String garage) {
        Long at = busyCacheTime.get(garage);
        if (at != null && System.currentTimeMillis() - at < BUSY_CACHE_MS) return busyCache.get(garage);
        BusyTimes result = computeBusyTimes(c, garage);
        busyCache.put(garage, result);
        busyCacheTime.put(garage, System.currentTimeMillis());
        return result;
    }

    private static BusyTimes computeBusyTimes(Context c, String garage) {
        int weekday = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        BusyTimes sameDay = query(c, garage, weekday);
        if (sameDay.hasData()) {
            sameDay.sameWeekday = true;
            return sameDay;
        }
        return query(c, garage, -1);
    }

    private static BusyTimes query(Context c, String garage, int weekday) {
        BusyTimes out = new BusyTimes();
        for (int i = 0; i < HOURS; i++) out.percent[i] = -1;

        String where = HistoryDbHelper.H_GARAGE + " = ?"
                + (weekday > 0 ? " AND " + HistoryDbHelper.H_WEEKDAY + " = ?" : "");
        String[] args = weekday > 0
                ? new String[]{garage, String.valueOf(weekday)}
                : new String[]{garage};

        SQLiteDatabase db = db(c);
        try (Cursor cur = db.query(HistoryDbHelper.HISTORY,
                new String[]{HistoryDbHelper.H_HOUR, "AVG(" + HistoryDbHelper.H_PERCENT + ")"},
                where, args, HistoryDbHelper.H_HOUR, null, null)) {
            while (cur.moveToNext()) {
                int i = cur.getInt(0) - FIRST_HOUR;
                if (i >= 0 && i < HOURS) out.percent[i] = cur.getDouble(1);
            }
        }
        try (Cursor cur = db.query(HistoryDbHelper.HISTORY,
                new String[]{"COUNT(DISTINCT " + HistoryDbHelper.H_DAY + ")"},
                where, args, null, null, null)) {
            if (cur.moveToFirst()) out.days = cur.getInt(0);
        }
        return out;
    }

    // =====================================================================
    // "Likely full in ~X min"
    // =====================================================================

    /**
     * How fast the garage has been filling over the last ~40 minutes, in % per minute
     * (0 if not enough recent history or it isn't filling).
     */
    public static double fillRatePerMinute(Context c, String garage) {
        Long at = rateCacheTime.get(garage);
        if (at != null && System.currentTimeMillis() - at < RATE_CACHE_MS) return rateCache.get(garage);
        double result = computeFillRate(c, garage);
        rateCache.put(garage, result);
        rateCacheTime.put(garage, System.currentTimeMillis());
        return result;
    }

    private static double computeFillRate(Context c, String garage) {
        long now = System.currentTimeMillis();
        try (Cursor cur = db(c).query(HistoryDbHelper.HISTORY,
                new String[]{HistoryDbHelper.H_PERCENT, HistoryDbHelper.H_TIME},
                HistoryDbHelper.H_GARAGE + " = ? AND " + HistoryDbHelper.H_TIME + " >= ?",
                new String[]{garage, String.valueOf(now - 40 * DateUtils.MINUTE_IN_MILLIS)},
                null, null, HistoryDbHelper.H_TIME + " ASC")) {
            if (!cur.moveToFirst()) return 0;
            double firstPct = cur.getDouble(0);
            long firstTime = cur.getLong(1);
            if (!cur.moveToLast()) return 0;
            double lastPct = cur.getDouble(0);
            long lastTime = cur.getLong(1);

            double minutes = (lastTime - firstTime) / 60000.0;
            if (minutes < 10) return 0;                 // need at least 10 minutes between readings
            double rate = (lastPct - firstPct) / minutes;
            return rate > 0 ? rate : 0;
        }
    }

    private static SQLiteDatabase db(Context c) {
        return HistoryDbHelper.get(c).getWritableDatabase();
    }
}
