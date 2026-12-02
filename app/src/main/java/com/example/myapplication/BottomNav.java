package com.example.myapplication;

import android.app.Activity;
import android.content.Intent;

/** Click handling for the shared bottom bar (include_bottom_nav_*.xml) on Map, Forum, Alerts and Profile. */
final class BottomNav {

    enum Tab { MAP, FORUM, ALERTS, PROFILE }

    private BottomNav() { }

    static void setUp(Activity activity, Tab current) {
        activity.findViewById(R.id.nav_map).setOnClickListener(v -> {
            if (current != Tab.MAP) {
                // The map is always at the bottom of the stack, so go back to that instance.
                Intent i = new Intent(activity, MapHomeActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                activity.startActivity(i);
            }
        });
        activity.findViewById(R.id.nav_forum).setOnClickListener(v -> switchTo(activity, current, Tab.FORUM));
        activity.findViewById(R.id.nav_alerts).setOnClickListener(v -> switchTo(activity, current, Tab.ALERTS));
        activity.findViewById(R.id.nav_profile).setOnClickListener(v -> switchTo(activity, current, Tab.PROFILE));
    }

    private static void switchTo(Activity activity, Tab current, Tab target) {
        if (current == target) return;
        Class<?> cls;
        switch (target) {
            case FORUM: cls = ForumActivity.class; break;
            case ALERTS: cls = AlertsActivity.class; break;
            default: cls = ProfileActivity.class;
        }
        activity.startActivity(new Intent(activity, cls));
        // Forum, Alerts and Profile replace each other; Back from any of them returns to the map.
        if (current != Tab.MAP) activity.finish();
    }
}
