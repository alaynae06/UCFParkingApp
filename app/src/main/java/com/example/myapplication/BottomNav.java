package com.example.myapplication;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

/** Click handling for the shared bottom bar (include_bottom_nav_*.xml) on Map, Forum and Alerts. */
final class BottomNav {

    enum Tab { MAP, FORUM, ALERTS }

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
        activity.findViewById(R.id.nav_profile).setOnClickListener(v ->
                Toast.makeText(activity, "Profile coming soon", Toast.LENGTH_SHORT).show());
    }

    private static void switchTo(Activity activity, Tab current, Tab target) {
        if (current == target) return;
        Class<?> cls = target == Tab.FORUM ? ForumActivity.class : AlertsActivity.class;
        activity.startActivity(new Intent(activity, cls));
        // Forum <-> Alerts replace each other; Back from either one returns to the map.
        if (current != Tab.MAP) activity.finish();
    }
}
