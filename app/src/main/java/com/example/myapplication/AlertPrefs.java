package com.example.myapplication;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Per-user alert settings and history, stored locally (SharedPreferences, one file per user):
 * which garages are followed, which triggers are on, the last state seen per garage, and the alert log.
 */
public final class AlertPrefs {

    public static final class Entry {
        public final String garage;
        public final String title;
        public final String detail;
        public final long time;

        Entry(String garage, String title, String detail, long time) {
            this.garage = garage;
            this.title = title;
            this.detail = detail;
            this.time = time;
        }
    }

    private static final int MAX_LOG = 30;
    private static final String KEY_FOLLOWED = "followed";
    private static final String KEY_LOG = "log";

    private final SharedPreferences sp;

    private AlertPrefs(SharedPreferences sp) {
        this.sp = sp;
    }

    public static AlertPrefs forUser(Context context, String userId) {
        return new AlertPrefs(context.getApplicationContext()
                .getSharedPreferences("alerts_user_" + userId, Context.MODE_PRIVATE));
    }

    /** How many garages this user follows. */
    public int followedCount() {
        return sp.getStringSet(KEY_FOLLOWED, new HashSet<>()).size();
    }

    /** Wipes all of this user's alert settings and history (used when an account is deleted). */
    public void clearAll() {
        sp.edit().clear().apply();
    }

    // ---- followed garages ----

    public boolean isFollowing(String code) {
        return sp.getStringSet(KEY_FOLLOWED, new HashSet<>()).contains(code);
    }

    public void setFollowing(String code, boolean follow) {
        Set<String> set = new HashSet<>(sp.getStringSet(KEY_FOLLOWED, new HashSet<>()));
        SharedPreferences.Editor e = sp.edit();
        if (follow) {
            set.add(code);
        } else {
            set.remove(code);
            // forget the last look, so following again later starts from a fresh baseline
            e.remove("bucket_" + code).remove("closed_" + code);
        }
        e.putStringSet(KEY_FOLLOWED, set).apply();
    }

    // ---- triggers (all on by default) ----

    public boolean isEnabled(AlertRules.Trigger t) {
        return sp.getBoolean("trigger_" + t.name(), true);
    }

    public void setEnabled(AlertRules.Trigger t, boolean on) {
        sp.edit().putBoolean("trigger_" + t.name(), on).apply();
    }

    public Set<AlertRules.Trigger> enabledTriggers() {
        Set<AlertRules.Trigger> out = EnumSet.noneOf(AlertRules.Trigger.class);
        for (AlertRules.Trigger t : AlertRules.Trigger.values()) if (isEnabled(t)) out.add(t);
        return out;
    }

    // ---- last state seen per garage ----

    public AlertRules.Bucket lastBucket(String code) {
        String v = sp.getString("bucket_" + code, null);
        if (v == null) return null;
        try {
            return AlertRules.Bucket.valueOf(v);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public Boolean lastClosed(String code) {
        return sp.contains("closed_" + code) ? sp.getBoolean("closed_" + code, false) : null;
    }

    public void saveState(String code, AlertRules.Bucket bucket, boolean closed) {
        SharedPreferences.Editor e = sp.edit().putBoolean("closed_" + code, closed);
        if (bucket != null) e.putString("bucket_" + code, bucket.name());
        e.apply();
    }

    // ---- alert log (newest first) ----

    public List<Entry> log() {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_LOG, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new Entry(o.getString("garage"), o.getString("title"),
                        o.getString("detail"), o.getLong("time")));
            }
        } catch (JSONException ignored) {
            // a damaged log is treated as empty
        }
        return out;
    }

    public Entry latest() {
        List<Entry> all = log();
        return all.isEmpty() ? null : all.get(0);
    }

    public void addAlert(String garage, String title, String detail) {
        try {
            JSONArray old = new JSONArray(sp.getString(KEY_LOG, "[]"));
            JSONArray fresh = new JSONArray();
            JSONObject o = new JSONObject();
            o.put("garage", garage);
            o.put("title", title);
            o.put("detail", detail);
            o.put("time", System.currentTimeMillis());
            fresh.put(o);
            for (int i = 0; i < old.length() && fresh.length() < MAX_LOG; i++) fresh.put(old.get(i));
            sp.edit().putString(KEY_LOG, fresh.toString()).apply();
        } catch (JSONException ignored) {
            // nothing sensible to do; skipping one log line is harmless
        }
    }

    public void clearLog() {
        sp.edit().remove(KEY_LOG).apply();
    }
}
