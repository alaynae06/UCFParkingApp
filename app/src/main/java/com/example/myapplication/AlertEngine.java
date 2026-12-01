package com.example.myapplication;

import android.content.Context;

import java.util.List;
import java.util.Set;

/**
 * Looks at the freshly refreshed garages and records an alert for each followed garage that changed.
 * Called by the map screen after every live refresh, so alerts are generated while the app is open.
 * (Alerts while the app is closed need push notifications, which need the Firebase setup from the plan.)
 */
public final class AlertEngine {

    private AlertEngine() { }

    /** Returns how many new alerts were recorded. */
    public static int check(Context context, List<ParkingSpot> spots) {
        User user = UserRepository.get(context).currentUser();
        if (user == null) return 0;

        AlertPrefs prefs = AlertPrefs.forUser(context, user.id);
        Set<AlertRules.Trigger> enabled = prefs.enabledTriggers();
        int added = 0;

        for (ParkingSpot s : spots) {
            if (!s.isGarage() || !prefs.isFollowing(s.code)) continue;

            boolean haveCount = s.live && GarageApi.isFresh();
            AlertRules.Bucket now = haveCount ? AlertRules.bucketFor(s.percentFull) : null;
            boolean closed = ReportStore.summary(context, s.code).confirmed == ReportStore.Type.CLOSED;

            List<AlertRules.Event> events = AlertRules.evaluate(s.name, s.percentFull,
                    prefs.lastBucket(s.code), now, prefs.lastClosed(s.code), closed, enabled);
            for (AlertRules.Event e : events) {
                prefs.addAlert(s.code, e.title, e.detail);
                added++;
            }
            prefs.saveState(s.code, now, closed);
        }
        return added;
    }
}
