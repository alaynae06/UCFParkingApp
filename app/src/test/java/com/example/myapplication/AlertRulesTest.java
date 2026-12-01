package com.example.myapplication;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public class AlertRulesTest {

    private static final Set<AlertRules.Trigger> ALL = EnumSet.allOf(AlertRules.Trigger.class);
    private static final Set<AlertRules.Trigger> NONE = EnumSet.noneOf(AlertRules.Trigger.class);

    @Test
    public void bucketsFollowThresholds() {
        assertEquals(AlertRules.Bucket.EMPTY, AlertRules.bucketFor(0));
        assertEquals(AlertRules.Bucket.EMPTY, AlertRules.bucketFor(20));
        assertEquals(AlertRules.Bucket.NORMAL, AlertRules.bucketFor(21));
        assertEquals(AlertRules.Bucket.NORMAL, AlertRules.bucketFor(84));
        assertEquals(AlertRules.Bucket.BUSY, AlertRules.bucketFor(85));
        assertEquals(AlertRules.Bucket.BUSY, AlertRules.bucketFor(94));
        assertEquals(AlertRules.Bucket.FULL, AlertRules.bucketFor(95));
        assertEquals(AlertRules.Bucket.FULL, AlertRules.bucketFor(100));
    }

    @Test
    public void firstLookNeverAlerts() {
        List<AlertRules.Event> e = AlertRules.evaluate("Garage B", 99, null,
                AlertRules.Bucket.FULL, null, true, ALL);
        assertTrue(e.isEmpty());
    }

    @Test
    public void becomingFullAlertsOnce() {
        List<AlertRules.Event> e = AlertRules.evaluate("Garage B", 97, AlertRules.Bucket.BUSY,
                AlertRules.Bucket.FULL, false, false, ALL);
        assertEquals(1, e.size());
        assertEquals(AlertRules.Trigger.CAPACITY, e.get(0).trigger);
        assertEquals("Garage B is full", e.get(0).title);

        // still full on the next look: nothing new
        assertTrue(AlertRules.evaluate("Garage B", 98, AlertRules.Bucket.FULL,
                AlertRules.Bucket.FULL, false, false, ALL).isEmpty());
    }

    @Test
    public void gettingBusyWarnsButNotWhenCoolingFromFull() {
        List<AlertRules.Event> up = AlertRules.evaluate("Garage A", 88, AlertRules.Bucket.NORMAL,
                AlertRules.Bucket.BUSY, false, false, ALL);
        assertEquals(1, up.size());
        assertEquals(AlertRules.Trigger.FILL_SOON, up.get(0).trigger);
        assertEquals("Garage A is 88% full", up.get(0).title);

        List<AlertRules.Event> down = AlertRules.evaluate("Garage A", 90, AlertRules.Bucket.FULL,
                AlertRules.Bucket.BUSY, false, false, ALL);
        assertTrue(down.isEmpty());
    }

    @Test
    public void emptyingOut() {
        List<AlertRules.Event> e = AlertRules.evaluate("Garage I", 12, AlertRules.Bucket.NORMAL,
                AlertRules.Bucket.EMPTY, false, false, ALL);
        assertEquals(1, e.size());
        assertEquals(AlertRules.Trigger.EMPTIES, e.get(0).trigger);
    }

    @Test
    public void closeAndReopen() {
        List<AlertRules.Event> closed = AlertRules.evaluate("Garage C", 50, AlertRules.Bucket.NORMAL,
                AlertRules.Bucket.NORMAL, false, true, ALL);
        assertEquals(1, closed.size());
        assertEquals(AlertRules.Trigger.CLOSES, closed.get(0).trigger);

        List<AlertRules.Event> reopened = AlertRules.evaluate("Garage C", 50, AlertRules.Bucket.NORMAL,
                AlertRules.Bucket.NORMAL, true, false, ALL);
        assertEquals(1, reopened.size());
        assertEquals(AlertRules.Trigger.REOPENS, reopened.get(0).trigger);
    }

    @Test
    public void switchedOffTriggersStaySilent() {
        assertTrue(AlertRules.evaluate("Garage B", 97, AlertRules.Bucket.BUSY,
                AlertRules.Bucket.FULL, false, true, NONE).isEmpty());
    }

    @Test
    public void noLiveCountStillReportsClosures() {
        // now == null means no live count right now; closures come from driver reports instead
        List<AlertRules.Event> e = AlertRules.evaluate("Garage E", 0, AlertRules.Bucket.NORMAL,
                null, false, true, ALL);
        assertEquals(1, e.size());
        assertEquals(AlertRules.Trigger.CLOSES, e.get(0).trigger);
    }
}
