package com.example.myapplication;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateUtils;

import org.json.JSONArray;
import org.json.JSONObject;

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
    private static final String KEY_REPORTS = "reports";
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
        prefs(c).edit().remove(KEY_REPORTS).apply();
    }

    private static void add(Context c, Report r) {
        List<Report> all = load(c);
        // one report per user per garage + floor
        for (int i = all.size() - 1; i >= 0; i--) {
            Report old = all.get(i);
            if (old.garage.equals(r.garage) && old.floor == r.floor && old.user.equals(r.user)) all.remove(i);
        }
        all.add(r);
        store(c, all);
    }

    public static Summary summary(Context c, String garage) {
        return summary(c, garage, 0);
    }

    public static Summary summary(Context c, String garage, int floor) {
        long now = System.currentTimeMillis();

        Map<String, Report> byUser = new HashMap<>();
        for (Report r : load(c)) {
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

    private static List<Report> load(Context c) {
        List<Report> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString(KEY_REPORTS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                long time = o.getLong("time");
                if (now - time > KEEP_MS) continue;   // too old
                out.add(new Report(o.getString("garage"), o.optInt("floor", 0),
                        Type.valueOf(o.getString("type")), o.getString("user"), time));
            }
        } catch (Exception e) { }
        return out;
    }

    private static void store(Context c, List<Report> reports) {
        JSONArray arr = new JSONArray();
        try {
            for (Report r : reports) {
                JSONObject o = new JSONObject();
                o.put("garage", r.garage);
                o.put("floor", r.floor);
                o.put("type", r.type.name());
                o.put("user", r.user);
                o.put("time", r.time);
                arr.put(o);
            }
        } catch (Exception ignored) { }
        prefs(c).edit().putString(KEY_REPORTS, arr.toString()).apply();
    }

    public static String myUserId(Context c) {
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
