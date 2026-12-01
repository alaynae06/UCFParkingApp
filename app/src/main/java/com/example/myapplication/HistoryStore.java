package com.example.myapplication;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.format.DateUtils;

import java.util.Calendar;
import java.util.Map;

public final class HistoryStore {

    // keeps from saving info too often
    private static final long SAVE_EVERY_MS = 10 * DateUtils.MINUTE_IN_MILLIS;

    // keeps about of semesters time worth of history
    private static final long KEEP_MS = 16 * DateUtils.WEEK_IN_MILLIS;
    public static final int FIRST_HOUR = 7;
    public static final int HOURS = 15;

    private HistoryStore() { }

    public static void record(Context c, Map<String, GarageApi.Live> latest) {
        if (latest.isEmpty()) return;
        long now = System.currentTimeMillis();
        Calendar cal = Calendar.getInstance();
        int dayKey = cal.get(Calendar.YEAR) * 10000 + (cal.get(Calendar.MONTH) + 1) * 100
                + cal.get(Calendar.DAY_OF_MONTH);

        SQLiteDatabase db = db(c);
        db.beginTransaction();
        try {
            db.delete(UserDbHelper.HISTORY, UserDbHelper.H_TIME + " < ?",
                    new String[]{String.valueOf(now - KEEP_MS)});

            for (Map.Entry<String, GarageApi.Live> e : latest.entrySet()) {
                if (lastSaved(db, e.getKey()) > now - SAVE_EVERY_MS) continue;
                ContentValues v = new ContentValues();
                v.put(UserDbHelper.H_GARAGE, e.getKey());
                v.put(UserDbHelper.H_PERCENT, e.getValue().percentFull);
                v.put(UserDbHelper.H_LEFT, e.getValue().spacesLeft);
                v.put(UserDbHelper.H_TIME, now);
                v.put(UserDbHelper.H_DAY, dayKey);
                v.put(UserDbHelper.H_WEEKDAY, cal.get(Calendar.DAY_OF_WEEK));
                v.put(UserDbHelper.H_HOUR, cal.get(Calendar.HOUR_OF_DAY));
                db.insert(UserDbHelper.HISTORY, null, v);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static long lastSaved(SQLiteDatabase db, String garage) {
        try (Cursor cur = db.query(UserDbHelper.HISTORY, new String[]{"MAX(" + UserDbHelper.H_TIME + ")"},
                UserDbHelper.H_GARAGE + " = ?", new String[]{garage}, null, null, null)) {
            return cur.moveToFirst() && !cur.isNull(0) ? cur.getLong(0) : 0;
        }
    }

    public static final class BusyTimes {
        public final double[] percent = new double[HOURS];
        public int days;
        public boolean sameWeekday;

        public boolean hasData() {
            return days > 0;
        }
    }

    public static BusyTimes busyTimes(Context c, String garage) {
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

        String where = UserDbHelper.H_GARAGE + " = ?"
                + (weekday > 0 ? " AND " + UserDbHelper.H_WEEKDAY + " = ?" : "");
        String[] args = weekday > 0
                ? new String[]{garage, String.valueOf(weekday)}
                : new String[]{garage};

        SQLiteDatabase db = db(c);
        try (Cursor cur = db.query(UserDbHelper.HISTORY,
                new String[]{UserDbHelper.H_HOUR, "AVG(" + UserDbHelper.H_PERCENT + ")"},
                where, args, UserDbHelper.H_HOUR, null, null)) {
            while (cur.moveToNext()) {
                int i = cur.getInt(0) - FIRST_HOUR;
                if (i >= 0 && i < HOURS) out.percent[i] = cur.getDouble(1);
            }
        }
        try (Cursor cur = db.query(UserDbHelper.HISTORY,
                new String[]{"COUNT(DISTINCT " + UserDbHelper.H_DAY + ")"},
                where, args, null, null, null)) {
            if (cur.moveToFirst()) out.days = cur.getInt(0);
        }
        return out;
    }

    public static double fillRatePerMinute(Context c, String garage) {
        long now = System.currentTimeMillis();
        try (Cursor cur = db(c).query(UserDbHelper.HISTORY,
                new String[]{UserDbHelper.H_PERCENT, UserDbHelper.H_TIME},
                UserDbHelper.H_GARAGE + " = ? AND " + UserDbHelper.H_TIME + " >= ?",
                new String[]{garage, String.valueOf(now - 40 * DateUtils.MINUTE_IN_MILLIS)},
                null, null, UserDbHelper.H_TIME + " ASC")) {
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
        return UserRepository.get(c).dbHelper().getWritableDatabase();
    }
}
