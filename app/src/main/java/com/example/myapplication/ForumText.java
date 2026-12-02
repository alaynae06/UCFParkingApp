package com.example.myapplication;

import java.util.Locale;

/** Text helpers for the forum. Pure Java so they can be unit tested on the JVM. */
public final class ForumText {

    public static final int MAX_POST_LENGTH = 500;
    public static final int MAX_COMMENT_LENGTH = 300;

    private ForumText() { }

    /**
     * Search: true if every word in {@code query} appears somewhere in the given fields, ignoring
     * capitals. An empty query matches everything.
     */
    public static boolean matchesSearch(String query, String... fields) {
        if (query == null) return true;
        String q = query.trim().toLowerCase(Locale.US);
        if (q.isEmpty()) return true;
        StringBuilder all = new StringBuilder();
        for (String f : fields) {
            if (f != null) all.append(f.toLowerCase(Locale.US)).append(' ');
        }
        String haystack = all.toString();
        for (String term : q.split("\\s+")) {
            if (!haystack.contains(term)) return false;
        }
        return true;
    }

    /** "Maya Rivera" -> "MR", "maya" -> "MA", "" -> "?" */
    public static String initials(String name) {
        if (name == null) return "?";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) return "?";
        String out;
        if (parts.length >= 2) {
            out = parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1);
        } else {
            out = parts[0].substring(0, Math.min(2, parts[0].length()));
        }
        return out.toUpperCase(Locale.US);
    }

    /** "just now", "12 min ago", "3 hr ago", "2 d ago", "3 wk ago" */
    public static String ago(long now, long then) {
        long diff = Math.max(0, now - then);
        long min = diff / 60_000;
        if (min < 1) return "just now";
        if (min < 60) return min + " min ago";
        long hr = min / 60;
        if (hr < 24) return hr + " hr ago";
        long day = hr / 24;
        if (day < 7) return day + " d ago";
        return (day / 7) + " wk ago";
    }

    /** Trims; returns null if empty or longer than {@code max}. */
    public static String cleanBody(String raw, int max) {
        if (raw == null) return null;
        String t = raw.trim();
        return t.isEmpty() || t.length() > max ? null : t;
    }

    /** The name shown for an account that has not set a preferred name: the part of the email before "@". */
    public static String nameFromEmail(String email) {
        if (email == null) return "Knight";
        int at = email.indexOf('@');
        String local = at >= 0 ? email.substring(0, at) : email;
        return local.isEmpty() ? "Knight" : local;
    }
}
