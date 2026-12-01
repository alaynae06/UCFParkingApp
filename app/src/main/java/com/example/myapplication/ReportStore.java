package com.example.myapplication;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.format.DateUtils;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ReportStore {

    public static final boolean DEMO_MODE = true;
    public static final int REPORTS_NEEDED = 3;
    public static final long WINDOW_MS = 30 * DateUtils.MINUTE_IN_MILLIS;
    private static final long KEEP_MS = 2 * DateUtils.HOUR_IN_MILLIS;

    public enum Type {
        CLOSED("Closed", "Closed"),
        FULL("Full", "Full"),
        FILLING("Filling up", "Busy"),
        OPEN("Spots open", "Open"),
        BLOCKED("Blocked / event", "Event");

        public final String label;
        public final String shortLabel;

        Type(String label, String shortLabel) {
            this.label = label;
            this.shortLabel = shortLabel;
        }
    }

    public static final class Report {
        public final String garage;
        public final int floor;
        public final Type type;
        public final String user;
        public final long time;

        Report(String garage, int floor, Type type, String user, long time) {
            this.garage = garage;
            this.floor = floor;
            this.type = type;
            this.user = user;
            this.time = time;
        }
    }

    public static final class Summary {
        public Type confirmed;
        public int confirmedCount;
        public Type leading;
        public int leadingCount;
        public int total;
        public long newest;
    }

    private static final String PREFS = "garage_reports_v2";
    private static final String KEY_USER = "my_user_id";

    private ReportStore() { }

    public static void save(Context c, String garage, Type type) {
        save(c, garage, 0, type);
    }

    public static void save(Context c, String garage, int floor, Type type) {
        add(c, new Report(garage, floor, type, myUserId(c), System.currentTimeMillis()));
    }

    public static void addDemoReports(Context c, String garage, int floor, Type type, int count) {
        long now = System.currentTimeMillis();
        for (int i = 1; i <= count; i++) {
            add(c, new Report(garage, floor, type, "demo-driver-" + i, now - i * 60_000L));
        }
    }

    public static void clearAll(Context c) {
        clearCache();
        db(c).delete(UserDbHelper.REPORTS, null, null);
    }

    /** Saves a report in the reports table, replacing this user's earlier one for the same garage + floor. */
    private static void add(Context c, Report r) {
        clearCache();   // a new report changes the summaries
        SQLiteDatabase db = db(c);
        db.beginTransaction();
        try {
            // tidy up: drop reports older than KEEP_MS
            db.delete(UserDbHelper.REPORTS, UserDbHelper.R_TIME + " < ?",
                    new String[]{String.valueOf(System.currentTimeMillis() - KEEP_MS)});
            db.delete(UserDbHelper.REPORTS,
                    UserDbHelper.R_GARAGE + " = ? AND " + UserDbHelper.R_FLOOR + " = ? AND "
                            + UserDbHelper.R_USER + " = ?",
                    new String[]{r.garage, String.valueOf(r.floor), r.user});
            ContentValues v = new ContentValues();
            v.put(UserDbHelper.R_GARAGE, r.garage);
            v.put(UserDbHelper.R_FLOOR, r.floor);
            v.put(UserDbHelper.R_TYPE, r.type.name());
            v.put(UserDbHelper.R_USER, r.user);
            v.put(UserDbHelper.R_TIME, r.time);
            db.insert(UserDbHelper.REPORTS, null, v);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public static Summary summary(Context c, String garage) {
        return summary(c, garage, 0);
    }

    // Summaries are remembered for a short time so redrawing the list doesn't hit the
    // database hundreds of times (that froze the screen). Cleared whenever a report is saved.
    private static final long CACHE_MS = 30_000;
    private static final Map<String, Summary> summaryCache = new HashMap<>();
    private static final Map<String, Long> summaryCacheTime = new HashMap<>();

    public static Summary summary(Context c, String garage, int floor) {
        String key = garage + "#" + floor;
        Long cachedAt = summaryCacheTime.get(key);
        if (cachedAt != null && System.currentTimeMillis() - cachedAt < CACHE_MS) {
            return summaryCache.get(key);
        }
        Summary fresh = computeSummary(c, garage, floor);
        summaryCache.put(key, fresh);
        summaryCacheTime.put(key, System.currentTimeMillis());
        return fresh;
    }

    private static void clearCache() {
        summaryCache.clear();
        summaryCacheTime.clear();
    }

    private static Summary computeSummary(Context c, String garage, int floor) {
        long now = System.currentTimeMillis();

        Map<String, Report> byUser = new HashMap<>();
        for (Report r : load(c, garage, floor)) {
            if (!r.garage.equals(garage) || r.floor != floor || now - r.time > WINDOW_MS) continue;
            Report prev = byUser.get(r.user);
            if (prev == null || r.time > prev.time) byUser.put(r.user, r);
        }

        Map<Type, Integer> counts = new EnumMap<>(Type.class);
        Map<Type, Long> newestByType = new EnumMap<>(Type.class);
        Summary s = new Summary();
        for (Report r : byUser.values()) {
            counts.put(r.type, counts.getOrDefault(r.type, 0) + 1);
            newestByType.put(r.type, Math.max(newestByType.getOrDefault(r.type, 0L), r.time));
            s.newest = Math.max(s.newest, r.time);
        }
        s.total = byUser.size();

        for (Map.Entry<Type, Integer> e : counts.entrySet()) {
            Type t = e.getKey();
            int n = e.getValue();
            long newest = newestByType.get(t);

            if (s.leading == null || n > s.leadingCount
                    || (n == s.leadingCount && newest > newestByType.get(s.leading))) {
                s.leading = t;
                s.leadingCount = n;
            }

            if (n >= REPORTS_NEEDED && (s.confirmed == null || newest > newestByType.get(s.confirmed))) {
                s.confirmed = t;
                s.confirmedCount = n;
            }
        }
        return s;
    }

    public static String ago(long time) {
        long now = System.currentTimeMillis();
        if (now - time < DateUtils.MINUTE_IN_MILLIS) return "just now";
        return DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE).toString();
    }

    /** Recent reports for one garage + floor from the reports table (read only - this runs often). */
    private static List<Report> load(Context c, String garage, int floor) {
        List<Report> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        SQLiteDatabase db = db(c);

        try (Cursor cur = db.query(UserDbHelper.REPORTS,
                new String[]{UserDbHelper.R_TYPE, UserDbHelper.R_USER, UserDbHelper.R_TIME},
                UserDbHelper.R_GARAGE + " = ? AND " + UserDbHelper.R_FLOOR + " = ? AND "
                        + UserDbHelper.R_TIME + " >= ?",
                new String[]{garage, String.valueOf(floor), String.valueOf(now - WINDOW_MS)},
                null, null, null)) {
            while (cur.moveToNext()) {
                try {
                    out.add(new Report(garage, floor, Type.valueOf(cur.getString(0)),
                            cur.getString(1), cur.getLong(2)));
                } catch (IllegalArgumentException ignored) { }   // unknown type name
            }
        }
        return out;
    }

    private static SQLiteDatabase db(Context c) {
        return UserRepository.get(c).dbHelper().getWritableDatabase();
    }

    /** Who is reporting: the signed-in account ("user-12"), or a random guest ID if nobody is signed in. */
    public static String myUserId(Context c) {
        User user = UserRepository.get(c).currentUser();
        if (user != null) return "user-" + user.id;

        SharedPreferences p = prefs(c);
        String id = p.getString(KEY_USER, null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            p.edit().putString(KEY_USER, id).apply();
        }
        return id;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
