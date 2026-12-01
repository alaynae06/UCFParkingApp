package com.example.myapplication;

import android.content.Context;

import androidx.core.content.ContextCompat;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class GarageStatus {

    public static final Set<String> UCF_TRACKED =
            new HashSet<>(Arrays.asList("A", "B", "C", "D", "H", "I"));

    public final String label;
    public final String bigText;
    public final String smallText;
    public final String source;
    public final String reportNote;
    public final int strong;
    public final int soft;
    public final int level;
    public final int sortKey;
    public final boolean hasCount;

    private GarageStatus(String label, String bigText, String smallText, String source, String reportNote,
                         int strong, int soft, int level, int sortKey, boolean hasCount) {
        this.label = label;
        this.bigText = bigText;
        this.smallText = smallText;
        this.source = source;
        this.reportNote = reportNote;
        this.strong = strong;
        this.soft = soft;
        this.level = level;
        this.sortKey = sortKey;
        this.hasCount = hasCount;
    }

    public static boolean isTracked(ParkingSpot s) {
        return UCF_TRACKED.contains(s.code);
    }

    public static GarageStatus of(Context c, ParkingSpot s) {
        ReportStore.Summary sum = ReportStore.summary(c, s.code);
        return isTracked(s) ? fromCount(c, s, sum) : fromReports(c, sum, false);
    }

    //status of one floor - from driver reports
    public static GarageStatus ofFloor(Context c, ParkingSpot s, int floor) {
        return fromReports(c, ReportStore.summary(c, s.code, floor), true);
    }

    private static GarageStatus fromCount(Context c, ParkingSpot s, ReportStore.Summary sum) {
        boolean liveOk = s.live && GarageApi.isFresh();

        // enough drivers agree, that trumps UCF count
        if (sum.confirmed != null) {
            String ucf = liveOk ? s.percentFull + "% per UCF" : "per drivers";
            String source = "Drivers report " + sum.confirmed.label + " · " + ReportStore.ago(sum.newest)
                    + (liveOk ? " · UCF count says " + s.percentFull + "% full" : "");
            return confirmed(c, sum.confirmed, ucf, source, liveOk);
        }

        String note = null;
        if (sum.total > 0) {
            note = "Some drivers say " + sum.leading.label + " · " + ReportStore.ago(sum.newest);
        }

        if (!liveOk) {
            int[] col = grey(c);
            boolean loading = GarageApi.isLoading();
            return new GarageStatus(loading ? "Loading…" : "Unavailable", "—",
                    loading ? "loading" : "no live data",
                    loading ? "Loading live count from parking.ucf.edu…"
                            : "Live count unavailable · can't reach parking.ucf.edu",
                    note, col[0], col[1], 0, 140, false);
        }

        int p = s.percentFull;
        String label = p >= 95 ? "Full" : p >= 80 ? "Filling fast" : "Open";
        int[] col = p >= 95 ? red(c) : p >= 80 ? orange(c) : green(c);
        return new GarageStatus(label,
                p >= 100 ? "Full" : p + "%",
                String.format(Locale.US, "%,d left", s.spacesLeft()),
                "● Live count from parking.ucf.edu",
                note, col[0], col[1], p, p, true);
    }

    private static GarageStatus fromReports(Context c, ReportStore.Summary sum, boolean isFloor) {
        if (sum.confirmed != null) {
            return confirmed(c, sum.confirmed, "per drivers",
                    "Drivers report " + sum.confirmed.label + " · " + ReportStore.ago(sum.newest), false);
        }

        int[] col = grey(c);
        if (sum.total == 0) {
            return new GarageStatus("No recent reports", "—", "No reports",
                    isFloor ? "No reports yet" : "No recent driver reports · UCF doesn't count this garage",
                    null, col[0], col[1], 0, 150, false);
        }
        return new GarageStatus("Unconfirmed", "—", "unconfirmed",
                "Some drivers say " + sum.leading.label + " · not confirmed yet",
                null, col[0], col[1], 0, 150, false);
    }

    private static GarageStatus confirmed(Context c, ReportStore.Type t, String smallText, String source,
                                          boolean hasCount) {
        int[] col;
        int level, sortKey;
        switch (t) {
            case OPEN:    col = green(c);  level = 25;  sortKey = 25;  break;
            case FILLING: col = orange(c); level = 70;  sortKey = 70;  break;
            case FULL:    col = red(c);    level = 100; sortKey = 101; break;
            case CLOSED:  col = red(c);    level = 100; sortKey = 102; break;
            default:      col = grey(c);   level = 100; sortKey = 102; break;   // BLOCKED
        }
        return new GarageStatus(t.label, t.shortLabel, smallText, source,
                null, col[0], col[1], level, sortKey, hasCount);
    }

    public static boolean reportedUnusable(Context c, ParkingSpot s) {
        ReportStore.Type t = ReportStore.summary(c, s.code).confirmed;
        return t == ReportStore.Type.FULL || t == ReportStore.Type.CLOSED || t == ReportStore.Type.BLOCKED;
    }

    public static boolean hasConfirmedReport(Context c, ParkingSpot s) {
        return ReportStore.summary(c, s.code).confirmed != null;
    }

    private static int[] red(Context c)    { return pair(c, R.color.ucf_red, R.color.ucf_red_soft); }
    private static int[] orange(Context c) { return pair(c, R.color.ucf_orange, R.color.ucf_orange_soft); }
    private static int[] green(Context c)  { return pair(c, R.color.ucf_green, R.color.ucf_green_soft); }
    private static int[] grey(Context c)   { return pair(c, R.color.ucf_grey, R.color.ucf_grey_soft); }

    private static int[] pair(Context c, int strong, int soft) {
        return new int[]{ContextCompat.getColor(c, strong), ContextCompat.getColor(c, soft)};
    }
}
