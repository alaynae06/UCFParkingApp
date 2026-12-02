package com.example.myapplication;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Decides when a followed garage deserves an alert. Pure Java so it can be unit tested on the JVM.
 *
 * Alerts fire on CHANGES between two looks at a garage (never on the first look), so following a
 * garage that is already full doesn't immediately buzz you.
 */
public final class AlertRules {

    /** The five triggers on the alerts screen. */
    public enum Trigger { CAPACITY, FILL_SOON, CLOSES, REOPENS, EMPTIES }

    /** How full a garage is, in coarse steps so small wobbles don't cause alerts. */
    public enum Bucket { EMPTY, NORMAL, BUSY, FULL }

    public static final int FULL_AT = 95;
    public static final int BUSY_AT = 85;
    public static final int EMPTY_AT = 20;

    public static final class Event {
        public final Trigger trigger;
        public final String title;
        public final String detail;

        Event(Trigger trigger, String title, String detail) {
            this.trigger = trigger;
            this.title = title;
            this.detail = detail;
        }
    }

    private AlertRules() { }

    public static Bucket bucketFor(int percentFull) {
        if (percentFull >= FULL_AT) return Bucket.FULL;
        if (percentFull >= BUSY_AT) return Bucket.BUSY;
        if (percentFull <= EMPTY_AT) return Bucket.EMPTY;
        return Bucket.NORMAL;
    }

    /**
     * @param prev       bucket at the last look, or null if this is the first look
     * @param now        bucket now, or null if there is no live count right now
     * @param prevClosed whether it was closed at the last look, or null if this is the first look
     * @param enabled    which triggers the user has switched on
     */
    public static List<Event> evaluate(String garageName, int percentFull, Bucket prev, Bucket now,
                                       Boolean prevClosed, boolean nowClosed, Set<Trigger> enabled) {
        List<Event> out = new ArrayList<>();

        if (prev != null && now != null && prev != now) {
            if (now == Bucket.FULL && enabled.contains(Trigger.CAPACITY)) {
                out.add(new Event(Trigger.CAPACITY, garageName + " is full",
                        "Reached capacity · " + percentFull + "% full"));
            } else if (now == Bucket.BUSY && prev != Bucket.FULL && enabled.contains(Trigger.FILL_SOON)) {
                out.add(new Event(Trigger.FILL_SOON, garageName + " is " + percentFull + "% full",
                        "Likely to fill soon"));
            } else if (now == Bucket.EMPTY && enabled.contains(Trigger.EMPTIES)) {
                out.add(new Event(Trigger.EMPTIES, garageName + " is emptying out",
                        "Now " + percentFull + "% full"));
            }
        }

        if (prevClosed != null && prevClosed != nowClosed) {
            if (nowClosed && enabled.contains(Trigger.CLOSES)) {
                out.add(new Event(Trigger.CLOSES, garageName + " closed",
                        "Confirmed by driver reports"));
            } else if (!nowClosed && enabled.contains(Trigger.REOPENS)) {
                out.add(new Event(Trigger.REOPENS, garageName + " reopened",
                        "Closure is no longer reported"));
            }
        }
        return out;
    }
}
