package com.example.myapplication;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.example.myapplication.ParkingSpot.Permit;


public class GarageDetailActivity extends AppCompatActivity {

    public static final String EXTRA_GARAGE = "garage";

    private static final String FOLLOW_PREFS = "followed_garages";
    private static final String FOLLOW_KEY = "codes";

    private ParkingSpot garage;
    private final List<ParkingSpot> allSpots = ParkingData.all();

    private TextView tabOverview, tabFloors;
    private View sectionOverview, sectionFloors;
    private TextView btnNotify;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_garage_detail);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        garage = findGarage(getIntent().getStringExtra(EXTRA_GARAGE));
        if (garage == null) {
            Toast.makeText(this, "Garage not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setUpTopBar();
        setUpTabs();
        setUpActionBar();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (garage == null) return;
        GarageApi.applyTo(allSpots);
        showHeader();
        showOverview();
        showFloors();
        updateNotifyButton();
    }

    private void setUpTopBar() {
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        findViewById(R.id.btn_more).setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(this, v);
            menu.getMenu().add(0, 1, 0, "Report what’s happening");
            menu.getMenu().add(0, 2, 1, "Share");
            menu.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == 1) {
                    openReportOnMap();
                } else {
                    shareGarage();
                }
                return true;
            });
            menu.show();
        });
    }

    private void openReportOnMap() {
        Intent intent = new Intent(this, MapHomeActivity.class);
        intent.putExtra(MapHomeActivity.EXTRA_REPORT_GARAGE, garage.code);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void shareGarage() {
        GarageStatus st = GarageStatus.of(this, garage);
        String text = st.hasCount
                ? garage.name + " at UCF is " + percentText(garage) + " right now ("
                    + String.format(Locale.US, "%,d", garage.spacesLeft()) + " spaces left)."
                : garage.name + " at UCF: " + st.label + " (" + st.source + ").";
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, "Share " + garage.name));
    }

    private void showHeader() {
        GarageStatus st = GarageStatus.of(this, garage);

        TextView tag = findViewById(R.id.txt_garage_tag);
        tag.setText("● " + st.label);
        tag.setBackgroundTintList(ColorStateList.valueOf(st.soft));
        tag.setTextColor(st.strong);

        ((TextView) findViewById(R.id.txt_garage_name)).setText(garage.name);
        ((TextView) findViewById(R.id.txt_garage_permits))
                .setText(garage.permitLabel + " · " + garage.distanceText());
        ((TextView) findViewById(R.id.txt_garage_note)).setText(garage.note);

        CircularProgressIndicator ring = findViewById(R.id.ring_capacity);
        ring.setIndicatorColor(st.strong);
        ring.setTrackColor(st.soft);
        ring.setProgressCompat(st.level, false);
        ((TextView) findViewById(R.id.txt_ring_percent)).setText(st.bigText);
        // under the ring: "full" for counted garages, "per drivers" / "unconfirmed" for the others
        ((TextView) findViewById(R.id.txt_ring_caption)).setText(st.hasCount ? "full" : st.smallText);
    }

    private void setUpTabs() {
        tabOverview = findViewById(R.id.tab_overview);
        tabFloors = findViewById(R.id.tab_floors);
        sectionOverview = findViewById(R.id.section_overview);
        sectionFloors = findViewById(R.id.section_floors);

        tabOverview.setOnClickListener(v -> selectTab(false));
        tabFloors.setOnClickListener(v -> selectTab(true));
        selectTab(false);
    }

    private void selectTab(boolean floors) {
        sectionOverview.setVisibility(floors ? View.GONE : View.VISIBLE);
        sectionFloors.setVisibility(floors ? View.VISIBLE : View.GONE);
        styleTab(tabOverview, !floors);
        styleTab(tabFloors, floors);
    }

    private void styleTab(TextView tab, boolean selected) {
        if (selected) {
            tab.setBackgroundResource(R.drawable.bg_pill);
            tab.setBackgroundTintList(ColorStateList.valueOf(color(R.color.ucf_ink)));
            tab.setTextColor(0xFFFFFFFF);
        } else {
            tab.setBackground(null);
            tab.setTextColor(color(R.color.ucf_ink_2));
        }
    }

    private void showOverview() {
        GarageStatus st = GarageStatus.of(this, garage);
        TextView spacesLeft = findViewById(R.id.txt_spaces_left);
        TextView filledText = findViewById(R.id.txt_filled);

        if (st.hasCount) {
            int left = garage.spacesLeft();
            spacesLeft.setText(String.format(Locale.US, "%,d", left));
            filledText.setText(String.format(Locale.US, "%,d", garage.capacity - left));
        } else {
            spacesLeft.setText("—");
            filledText.setText("—");
        }
        spacesLeft.setTextColor(st.strong);
        ((TextView) findViewById(R.id.txt_total)).setText(String.format(Locale.US, "%,d", garage.capacity));
        ((TextView) findViewById(R.id.txt_data_source)).setText(st.source);

        TextView reportNote = findViewById(R.id.txt_report_note);
        if (st.reportNote != null) {
            reportNote.setVisibility(View.VISIBLE);
            reportNote.setText(st.reportNote);
        } else {
            reportNote.setVisibility(View.GONE);
        }

        showPrediction();
        showBusyTimes();
    }

    private void showPrediction() {
        TextView title = findViewById(R.id.txt_prediction_title);
        TextView detail = findViewById(R.id.txt_prediction_detail);
        ParkingSpot alt = leastFullAlternative();
        String tryAlt = alt != null ? "Try " + alt.name + " (" + alt.percentFull + "% full)" : "";

        if (!GarageStatus.isTracked(garage)) {
            showReportPrediction(title, detail, tryAlt);
            return;
        }

        if (!GarageStatus.of(this, garage).hasCount) {   // live numbers unavailable
            title.setText(GarageApi.isLoading() ? "Loading live count…" : "Live count unavailable");
            detail.setText("Seen it? Tap ⋮ → Report what's happening");
            return;
        }

        int p = garage.percentFull;
        if (p >= 95) {
            title.setText("Full right now");
            detail.setText(tryAlt.isEmpty() ? "Check back later" : tryAlt);
        } else if (p >= 80) {
            int minutes = Math.max(5, (100 - p) * 2);   // rough sample estimate
            title.setText("Likely full in ~" + minutes + " min");
            detail.setText(tryAlt.isEmpty() ? "Filling fast" : "Filling fast · " + tryAlt);
        } else {
            title.setText("Plenty of space right now");
            detail.setText(String.format(Locale.US, "About %,d spaces open", garage.spacesLeft()));
        }
    }

    // banner for garages with no live count
    private void showReportPrediction(TextView title, TextView detail, String tryAlt) {
        ReportStore.Summary sum = ReportStore.summary(this, garage.code);
        if (sum.confirmed == null) {
            title.setText(sum.total == 0 ? "No recent reports" : "Waiting for more reports");
            detail.setText("Seen it? Tap ⋮ → Report what's happening");
            return;
        }
        switch (sum.confirmed) {
            case OPEN:    title.setText("Drivers say there are spots"); break;
            case FILLING: title.setText("Drivers say it's filling up"); break;
            case FULL:    title.setText("Drivers say it's full"); break;
            case CLOSED:  title.setText("Drivers say it's closed"); break;
            default:      title.setText("Drivers say it's blocked for an event"); break;
        }
        boolean bad = sum.confirmed != ReportStore.Type.OPEN;
        detail.setText(bad && !tryAlt.isEmpty() ? tryAlt
                : "Reported by drivers · " + ReportStore.ago(sum.newest));
    }

    private ParkingSpot leastFullAlternative() {
        if (!GarageApi.isFresh()) return null;
        ParkingSpot best = null;
        for (ParkingSpot s : allSpots) {
            if (!s.isGarage() || s == garage || s.code.equals(garage.code)) continue;
            boolean samePermit = false;
            for (Permit p : garage.permits) if (s.permits.contains(p)) samePermit = true;
            if (!GarageStatus.isTracked(s)) continue;
            if (!samePermit || (GarageStatus.isTracked(garage) && s.percentFull >= garage.percentFull)) continue;
            if (best == null || s.percentFull < best.percentFull) best = s;
        }
        return best;
    }

    private void showBusyTimes() {
        int[] heights = busyCurve();
        LinearLayout chart = findViewById(R.id.chart_bars);
        chart.removeAllViews();

        int hourIndex = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) - 7;

        for (int i = 0; i < heights.length; i++) {
            View bar = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.round(dp(heights[i])), 1f);
            lp.setMarginStart(Math.round(dp(3)));
            lp.setMarginEnd(Math.round(dp(3)));
            bar.setLayoutParams(lp);
            bar.setBackgroundResource(R.drawable.bg_bar);

            int c;
            if (i == hourIndex) c = color(R.color.ucf_ink);
            else if (i < hourIndex) c = color(R.color.ucf_gold);
            else c = color(R.color.ucf_gold_soft);
            bar.setBackgroundTintList(ColorStateList.valueOf(c));
            chart.addView(bar);
        }

        String day = Calendar.getInstance().getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.US);
        ((TextView) findViewById(R.id.txt_chart_day)).setText(day + "s");

        TextView summary = findViewById(R.id.txt_busy_summary);
        if (garage.permits.contains(Permit.RESIDENT)) {
            summary.setText("Residents' garage · busiest overnight, emptiest midday");
        } else if (garage.code.equals("F")) {
            summary.setText("Events garage · busiest during arena and stadium events");
        } else {
            summary.setText("Usually busiest 10 AM–1 PM · Emptiest after 6 PM");
        }
    }

    private int[] busyCurve() {
        if (garage.permits.contains(Permit.RESIDENT)) {
            return new int[]{80, 74, 64, 58, 55, 55, 57, 60, 64, 68, 74, 80, 85, 88, 90};
        }
        if (garage.code.equals("F")) {
            return new int[]{15, 20, 25, 30, 30, 28, 25, 22, 20, 25, 30, 30, 28, 25, 20};
        }

        boolean busiest = garage.code.equals("C") || garage.code.equals("D") || garage.code.equals("H");
        int[] base = {30, 55, 85, 92, 95, 93, 85, 78, 68, 60, 48, 38, 30, 22, 14};
        if (!busiest) {
            for (int i = 0; i < base.length; i++) base[i] = Math.round(base[i] * 0.85f);
        }
        return base;
    }

    private void showFloors() {
        LinearLayout list = findViewById(R.id.list_floors);
        list.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);

        int bestFloor = -1;
        int bestRank = Integer.MAX_VALUE;
        int busiestFloor = -1;
        int busiestRank = Integer.MAX_VALUE;

        for (int floor = 1; floor <= garage.levels; floor++) {
            GarageStatus st = GarageStatus.ofFloor(this, garage, floor);
            ReportStore.Summary sum = ReportStore.summary(this, garage.code, floor);

            if (floor > 1) {
                View divider = new View(this);
                divider.setLayoutParams(new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Math.round(dp(1))));
                divider.setBackgroundColor(color(R.color.ucf_line));
                list.addView(divider);
            }

            View row = inflater.inflate(R.layout.item_floor, list, false);
            ((TextView) row.findViewById(R.id.txt_floor_name)).setText(garage.floorName(floor));
            ((TextView) row.findViewById(R.id.txt_floor_mix)).setText(floorDetail(sum));

            TextView status = row.findViewById(R.id.txt_floor_percent);
            status.setText(sum.confirmed != null ? sum.confirmed.label : st.bigText);
            status.setTextColor(sum.confirmed != null ? st.strong : color(R.color.ucf_ink_3));

            LinearLayout bar = row.findViewById(R.id.bar_floor);
            bar.setBackgroundResource(R.drawable.bg_pill);
            bar.setBackgroundTintList(ColorStateList.valueOf(color(R.color.ucf_track)));
            View fill = new View(this);
            fill.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, st.level));
            fill.setBackgroundResource(R.drawable.bg_pill);
            fill.setBackgroundTintList(ColorStateList.valueOf(st.strong));
            View empty = new View(this);
            empty.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 100 - st.level));
            bar.addView(fill);
            bar.addView(empty);

            // tap a floor to report it
            final int f = floor;
            row.setOnClickListener(v -> showFloorReportDialog(f));
            row.setForeground(ContextCompat.getDrawable(this, android.R.drawable.list_selector_background));
            list.addView(row);

            // best bet / busiest from confirmed floors
            if (sum.confirmed == ReportStore.Type.OPEN && bestRank > 0) { bestFloor = floor; bestRank = 0; }
            else if (sum.confirmed == ReportStore.Type.FILLING && bestRank > 1) { bestFloor = floor; bestRank = 1; }
            if (sum.confirmed == ReportStore.Type.FULL && busiestRank > 0) { busiestFloor = floor; busiestRank = 0; }
            else if (sum.confirmed == ReportStore.Type.FILLING && busiestRank > 1) { busiestFloor = floor; busiestRank = 1; }
        }

        // banner
        TextView bestBet = findViewById(R.id.txt_best_bet);
        View banner = findViewById(R.id.banner_best_bet);
        if (bestFloor > 0) {
            bestBet.setText("Best bet: " + garage.floorName(bestFloor)
                    + (busiestFloor > 0 ? " · Busiest: " + garage.floorName(busiestFloor) : ""));
            banner.setBackgroundTintList(ColorStateList.valueOf(color(R.color.ucf_green_soft)));
        } else if (busiestFloor > 0) {
            bestBet.setText("Busiest: " + garage.floorName(busiestFloor) + " · no open floors reported");
            banner.setBackgroundTintList(ColorStateList.valueOf(color(R.color.ucf_orange_soft)));
        } else {
            bestBet.setText("No floor reports yet");
            banner.setBackgroundTintList(ColorStateList.valueOf(color(R.color.ucf_grey_soft)));
        }
    }

    private String floorDetail(ReportStore.Summary sum) {
        if (sum.confirmed != null) {
            return "Drivers report · " + ReportStore.ago(sum.newest);
        }
        if (sum.total == 0) return "No reports";
        return "Some drivers say " + sum.leading.label;
    }

    // tap a floor to quick report
    private void showFloorReportDialog(int floor) {
        String[] choices = {
                "I just parked here",
                "Spots open",
                "Filling up",
                "Full"
        };
        ReportStore.Type[] types = {
                ReportStore.Type.OPEN,      // parking here means there were spots
                ReportStore.Type.OPEN,
                ReportStore.Type.FILLING,
                ReportStore.Type.FULL
        };
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(garage.name + " · " + garage.floorName(floor))
                .setItems(choices, (d, which) -> {
                    ReportStore.save(this, garage.code, floor, types[which]);
                    ReportStore.Summary sum = ReportStore.summary(this, garage.code, floor);
                    String msg = sum.confirmed == types[which]
                            ? garage.floorName(floor) + " is now showing " + types[which].label
                            : "Thanks! It'll show once more drivers say the same";
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    showFloors();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void setUpActionBar() {
        btnNotify = findViewById(R.id.btn_notify);
        btnNotify.setOnClickListener(v -> {
            boolean nowFollowing = !isFollowing(garage.code);
            setFollowing(garage.code, nowFollowing);
            updateNotifyButton();
            Toast.makeText(this, nowFollowing
                    ? "You'll get alerts for " + garage.name
                    : "Alerts off for " + garage.name, Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.btn_directions).setOnClickListener(v -> openDirections());
    }

    private void updateNotifyButton() {
        boolean following = isFollowing(garage.code);
        btnNotify.setText(following ? "✓ Notifying" : "Notify me");
        btnNotify.setBackgroundTintList(following
                ? ColorStateList.valueOf(color(R.color.ucf_gold_soft)) : null);
    }

    // followed garages are saved on the phone
    public static boolean isFollowing(android.content.Context c, String code) {
        return c.getSharedPreferences(FOLLOW_PREFS, MODE_PRIVATE)
                .getStringSet(FOLLOW_KEY, new HashSet<>()).contains(code);
    }

    private boolean isFollowing(String code) {
        return isFollowing(this, code);
    }

    private void setFollowing(String code, boolean follow) {
        SharedPreferences prefs = getSharedPreferences(FOLLOW_PREFS, MODE_PRIVATE);
        Set<String> codes = new HashSet<>(prefs.getStringSet(FOLLOW_KEY, new HashSet<>()));
        if (follow) codes.add(code); else codes.remove(code);
        prefs.edit().putStringSet(FOLLOW_KEY, codes).apply();
    }

    private void openDirections() {
        String latLng = garage.lat + "," + garage.lng;
        Intent nav = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + latLng));
        nav.setPackage("com.google.android.apps.maps");
        try {
            startActivity(nav);
        } catch (ActivityNotFoundException e) {
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://www.google.com/maps/dir/?api=1&destination=" + latLng));
            startActivity(web);
        }
    }

    private int statusColor(int percent) {
        if (percent >= 95) return color(R.color.ucf_red);
        if (percent >= 80) return color(R.color.ucf_orange);
        return color(R.color.ucf_green);
    }

    private String percentText(ParkingSpot s) {
        return s.percentFull >= 100 ? "full" : s.percentFull + "% full";
    }

    private ParkingSpot findGarage(String code) {
        if (code == null) return null;
        for (ParkingSpot s : allSpots) {
            if (s.isGarage() && s.code.equals(code)) return s;
        }
        return null;
    }

    private int color(int resId) {
        return ContextCompat.getColor(this, resId);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
