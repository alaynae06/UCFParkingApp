package com.example.myapplication;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptor;
import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.example.myapplication.ParkingSpot.Permit;

public class MapHomeActivity extends AppCompatActivity implements OnMapReadyCallback {

    public static final String EXTRA_REPORT_GARAGE = "report_garage";

    // data
    private final List<ParkingSpot> allSpots = ParkingData.all();
    private Permit selectedPermit = null;          // null = "All permits"
    private String searchQuery = "";

    // views
    private BottomSheetBehavior<LinearLayout> sheetBehavior;
    private LinearLayout bottomSheet;
    private View mapButtons;
    private View btnSeeAll;
    private View sheetScroll;
    private LinearLayout listGarages;
    private TextView txtSheetTitle, txtNoResults, txtLastUpdated;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private boolean lastFetchFailed = false;
    private final Runnable refreshTask = new Runnable() {
        @Override
        public void run() {
            GarageApi.refresh(MapHomeActivity.this, success -> {
                lastFetchFailed = !success;
                if (success) HistoryStore.record(MapHomeActivity.this, GarageApi.snapshot());   // build busy-times history
                GarageApi.applyTo(allSpots);
                render();
            });
            refreshHandler.postDelayed(this, GarageApi.REFRESH_MS);
        }
    };
    private View bannerPrediction;
    private EditText inputSearch;
    private ImageView btnClearSearch;
    private final Map<TextView, Permit> chipPermits = new HashMap<>();

    // center the map on UCF main campus
    private static final LatLng UCF_CENTER = new LatLng(28.6024, -81.2001);
    private static final float CAMPUS_ZOOM = 15.5f;

    private GoogleMap map;
    private boolean userMovedMap = false;
    private List<ParkingSpot> shownSpots = new ArrayList<>();
    private View searchArea;
    private boolean centerAfterPermission = false;
    private static boolean askedForLocation = false;
    private final ActivityResultLauncher<String[]> locationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (hasLocationPermission()) {
                    enableMyLocationDot();
                    startLocationUpdates();
                    if (centerAfterPermission) centerOnMyLocation();
                } else if (centerAfterPermission) {
                    Toast.makeText(this, "Location permission is needed to find you", Toast.LENGTH_SHORT).show();
                }
                centerAfterPermission = false;
            });

    // live distance of user from garages
    private LocationManager locationManager;
    private final android.location.LocationListener locationListener = this::onLocationChanged;

    // ----- rotation: what to put back after the screen is rebuilt -----
    private static final String KEY_PERMIT = "permit";
    private static final String KEY_SHEET = "sheet_state";
    private static final String KEY_CAMERA = "camera";
    private static final String KEY_USER_MOVED = "user_moved_map";
    private static final String KEY_REPORT_OPEN = "report_open";
    private static final String KEY_REPORT_GARAGE = "report_garage";
    private static final String KEY_REPORT_FLOOR = "report_floor";
    private static final String KEY_REPORT_TYPE = "report_type";

    private CameraPosition restoredCamera;      // map view from before the rotation (null = fresh start)
    private BottomSheetDialog reportDialog;     // the open report sheet, if any
    private int lastStableSheetState = BottomSheetBehavior.STATE_HALF_EXPANDED;

    /** True when the phone is sideways. */
    private boolean isLandscape() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (sheetBehavior == null) return;   // never finished setting up (e.g. sent to login)
        out.putString(KEY_PERMIT, selectedPermit == null ? "ALL" : selectedPermit.name());
        out.putInt(KEY_SHEET, lastStableSheetState);
        if (map != null) out.putParcelable(KEY_CAMERA, map.getCameraPosition());
        out.putBoolean(KEY_USER_MOVED, userMovedMap);
        boolean reportOpen = reportDialog != null && reportDialog.isShowing();
        out.putBoolean(KEY_REPORT_OPEN, reportOpen);
        if (reportOpen && reportGarage != null) {
            out.putString(KEY_REPORT_GARAGE, reportGarage.code);
            out.putInt(KEY_REPORT_FLOOR, reportFloor);
            out.putString(KEY_REPORT_TYPE, reportType.name());
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (UserRepository.get(this).currentUser() == null) { // not signed in: go to login
            startActivity(new android.content.Intent(this, LoginActivity.class));
            finish();
            return;
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_map_home);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        listGarages = findViewById(R.id.list_garages);
        txtSheetTitle = findViewById(R.id.txt_sheet_title);
        txtNoResults = findViewById(R.id.txt_no_results);
        txtLastUpdated = findViewById(R.id.txt_last_updated);
        bannerPrediction = findViewById(R.id.banner_prediction);

        searchArea = findViewById(R.id.search_bar).getParent() instanceof View
                ? (View) findViewById(R.id.search_bar).getParent() : null;

        if (isLandscape()) useSidePanelLayout();
        setUpBottomSheet();
        setUpSearch();
        setUpChips();
        selectedPermit = userPermit();   // start filtered to the permit chosen during onboarding
        if (savedInstanceState != null) restoreState(savedInstanceState);
        setUpMapButtons();
        setUpBottomNav();
        showUserAvatar();

        if (!hasLocationPermission() && !askedForLocation) {
            askedForLocation = true;
            locationPermission.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION});
        }

        render();

        SupportMapFragment mapFragment =
                (SupportMapFragment) getSupportFragmentManager().findFragmentById(R.id.map_fragment);
        if (mapFragment != null) mapFragment.getMapAsync(this);
    }

    /** Puts back the chip, sheet, map view and open report sheet after a rotation. */
    @SuppressWarnings("deprecation")   // getParcelable(String) is fine here
    private void restoreState(Bundle in) {
        String permit = in.getString(KEY_PERMIT, "ALL");
        selectedPermit = "ALL".equals(permit) ? null : Permit.valueOf(permit);

        int state = in.getInt(KEY_SHEET, BottomSheetBehavior.STATE_HALF_EXPANDED);
        lastStableSheetState = state;
        sheetBehavior.setState(state);

        restoredCamera = in.getParcelable(KEY_CAMERA);
        userMovedMap = in.getBoolean(KEY_USER_MOVED, false);

        if (in.getBoolean(KEY_REPORT_OPEN, false)) {
            String garage = in.getString(KEY_REPORT_GARAGE);
            int floor = in.getInt(KEY_REPORT_FLOOR, 0);
            String type = in.getString(KEY_REPORT_TYPE, ReportStore.Type.CLOSED.name());
            // reopen once the screen is up
            bottomSheet.post(() -> showReportSheet(garage, floor, ReportStore.Type.valueOf(type)));
        }
    }

    /**
     * Sideways: the garage list becomes a panel on the left (about half the width) instead of
     * a sheet across the whole bottom, so the map stays visible on the right.
     */
    private void useSidePanelLayout() {
        View sheet = findViewById(R.id.bottom_sheet);
        androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams lp =
                (androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams) sheet.getLayoutParams();
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        lp.width = Math.min(Math.round(dp(420)), screenWidth / 2);
        lp.gravity = android.view.Gravity.START;
        sheet.setLayoutParams(lp);

        // flag + locate buttons: pin them to the bottom-right of the map (above the tab bar)
        // instead of riding on top of the panel, so they're always visible sideways
        View buttons = findViewById(R.id.map_buttons);
        androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams blp =
                (androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams) buttons.getLayoutParams();
        blp.setAnchorId(View.NO_ID);
        blp.anchorGravity = android.view.Gravity.NO_GRAVITY;
        blp.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.END;
        blp.setMarginEnd(Math.round(dp(16)));
        blp.bottomMargin = Math.round(dp(100));
        buttons.setLayoutParams(blp);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        refreshHandler.post(refreshTask);
        startLocationUpdates();
    }

    @Override
    protected void onPause() {
        super.onPause();
        refreshHandler.removeCallbacks(refreshTask);
        stopLocationUpdates();
    }

    @Override
    protected void onDestroy() {
        if (reportDialog != null) reportDialog.dismiss();   // avoid a leaked window on rotation
        GarageApi.release(this);
        super.onDestroy();
    }

    private void updateDataSourceText() {
        String text;
        if (GarageApi.isFresh()) {
            String ago = DateUtils.getRelativeTimeSpanString(GarageApi.lastUpdated(),
                    System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString();
            if (System.currentTimeMillis() - GarageApi.lastUpdated() < DateUtils.MINUTE_IN_MILLIS) ago = "just now";
            text = "● Live from parking.ucf.edu · updated " + ago + " · E, F, G, Libra from driver reports";
            if (lastFetchFailed) text += " · last refresh failed";
        } else if (GarageApi.hasLiveData()) {
            text = "Live counts unavailable · last update over "
                    + (GarageApi.STALE_MS / 60000) + " min ago";
        } else {
            text = lastFetchFailed
                    ? "Live counts unavailable · couldn't reach parking.ucf.edu"
                    : "Loading live counts…";
        }
        txtLastUpdated.setText(text);
    }

    /**
     * The yellow banner above the garage list. Picks the most useful message for right now:
     *  0. the user's followed garages ("Notify me") first - if one is reported closed/full,
     *     is full, will be full soon, or usually fills up in the next hour, say so and suggest
     *     another garage the user can park in
     *  1. a garage filling fast enough to be full within the hour (rate from saved history)
     *  2. a garage that usually gets nearly full in the next hour (past same weekdays)
     *  3. a garage that's full right now
     *  4. followed garages are all fine -> say so; otherwise "plenty of space"
     * Steps 1-4 only use garages the selected permit chip allows.
     * Hidden while searching or when the live numbers aren't available.
     */
    private void updatePredictionBanner(boolean searching) {
        if (searching || !GarageApi.isFresh()) {
            bannerPrediction.setVisibility(View.GONE);
            return;
        }

        // garages with live numbers that the current permit filter allows
        List<ParkingSpot> garages = new ArrayList<>();
        for (ParkingSpot s : allSpots) {
            if (s.isGarage() && s.live && GarageStatus.isTracked(s) && s.allows(selectedPermit)
                    && !GarageStatus.reportedUnusable(this, s)) garages.add(s);   // skip ones drivers say are full/closed
        }
        if (garages.isEmpty()) {
            bannerPrediction.setVisibility(View.GONE);
            return;
        }

        ParkingSpot leastFull = null;
        for (ParkingSpot s : garages) {
            if (leastFull == null || s.percentFull < leastFull.percentFull) leastFull = s;
        }

        TextView title = findViewById(R.id.txt_prediction_title);
        TextView detail = findViewById(R.id.txt_prediction_detail);
        String tryAlt = "Try " + leastFull.name + " · " + leastFull.percentFull + "% full";

        // 0. the user's followed garages come first
        if (showFollowedGarageWarning(title, detail)) {
            bannerPrediction.setVisibility(View.VISIBLE);
            return;
        }

        // 1. filling fast right now
        ParkingSpot soonest = null;
        double soonestMinutes = Double.MAX_VALUE;
        for (ParkingSpot s : garages) {
            if (s.percentFull >= 95) continue;
            double rate = HistoryStore.fillRatePerMinute(this, s.code);   // % per minute
            if (rate <= 0) continue;
            double minutes = (100 - s.percentFull) / rate;
            if (minutes <= 60 && minutes < soonestMinutes) {
                soonest = s;
                soonestMinutes = minutes;
            }
        }
        if (soonest != null) {
            long rounded = Math.max(5, Math.round(soonestMinutes / 5.0) * 5);
            title.setText(soonest.name + " likely full in ~" + rounded + " min");
            detail.setText(soonest == leastFull ? soonest.percentFull + "% full and filling" : tryAlt);
            bannerPrediction.setVisibility(View.VISIBLE);
            return;
        }

        // 2. usually gets busy in the next hour (from past same weekdays, else all days)
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int nextIndex = hour + 1 - HistoryStore.FIRST_HOUR;
        if (nextIndex >= 0 && nextIndex < HistoryStore.HOURS) {
            ParkingSpot busiest = null;
            double busiestPct = 0;
            boolean sameWeekday = false;
            for (ParkingSpot s : garages) {
                if (s.percentFull >= 95) continue;   // already full - handled below
                HistoryStore.BusyTimes h = HistoryStore.busyTimes(this, s.code);
                double pct = h.hasData() ? h.percent[nextIndex] : -1;
                if (pct >= 90 && pct > busiestPct && pct > s.percentFull) {
                    busiest = s;
                    busiestPct = pct;
                    sameWeekday = h.sameWeekday;
                }
            }
            if (busiest != null) {
                String day = Calendar.getInstance().getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.US);
                title.setText(busiest.name + " usually fills up by " + hourText(hour + 1));
                detail.setText((sameWeekday ? "Based on past " + day + "s" : "Based on past days")
                        + (busiest == leastFull ? "" : " · " + tryAlt));
                bannerPrediction.setVisibility(View.VISIBLE);
                return;
            }
        }

        // 3. something is already full
        for (ParkingSpot s : garages) {
            if (s.percentFull >= 95) {
                title.setText(s.name + " is full right now");
                detail.setText(tryAlt);
                bannerPrediction.setVisibility(View.VISIBLE);
                return;
            }
        }

        // 4. all good - mention followed garages if there are any
        List<ParkingSpot> mine = new ArrayList<>();
        for (ParkingSpot s : followedGarages()) {
            if (GarageStatus.isTracked(s) && s.live) mine.add(s);   // only garages with a real %
        }
        if (!mine.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(2, mine.size()); i++) {
                ParkingSpot s = mine.get(i);
                if (sb.length() > 0) sb.append(" · ");
                sb.append(s.name).append(" ").append(s.percentFull).append("%");
            }
            title.setText(mine.size() == 1 ? "Your garage has space" : "Your garages have space");
            detail.setText(sb.toString());
            bannerPrediction.setVisibility(View.VISIBLE);
            return;
        }
        title.setText("Plenty of space right now");
        detail.setText("Least full: " + leastFull.name + " · "
                + String.format(Locale.US, "%,d spaces open", leastFull.spacesLeft()));
        bannerPrediction.setVisibility(View.VISIBLE);
    }

    /** Followed garages with live numbers, least full first. */
    private List<ParkingSpot> followedGarages() {
        List<ParkingSpot> out = new ArrayList<>();
        for (ParkingSpot s : allSpots) {
            if (s.isGarage() && GarageDetailActivity.isFollowing(this, s.code)) out.add(s);
        }
        out.sort(Comparator.comparingInt(s -> s.percentFull));
        return out;
    }

    /**
     * Step 0: checks each followed garage, most urgent problem first. Returns true if it set the banner.
     */
    private boolean showFollowedGarageWarning(TextView title, TextView detail) {
        List<ParkingSpot> mine = followedGarages();
        if (mine.isEmpty()) return false;

        // a) drivers confirmed it's full / closed / blocked
        for (ParkingSpot s : mine) {
            if (GarageStatus.reportedUnusable(this, s)) {
                ReportStore.Type t = ReportStore.summary(this, s.code).confirmed;
                title.setText("Your " + s.name + ": drivers report " + t.label);
                detail.setText(alternativeText(s));
                return true;
            }
        }
        // the rest need UCF's live count
        List<ParkingSpot> counted = new ArrayList<>();
        for (ParkingSpot s : mine) if (GarageStatus.isTracked(s) && s.live) counted.add(s);

        // b) full right now
        for (ParkingSpot s : counted) {
            if (s.percentFull >= 95) {
                title.setText("Your " + s.name + " is full right now");
                detail.setText(alternativeText(s));
                return true;
            }
        }
        // c) will be full within the hour at the rate it's filling
        for (ParkingSpot s : counted) {
            double rate = HistoryStore.fillRatePerMinute(this, s.code);
            if (rate <= 0) continue;
            double minutes = (100 - s.percentFull) / rate;
            if (minutes <= 60) {
                long rounded = Math.max(5, Math.round(minutes / 5.0) * 5);
                title.setText("Your " + s.name + " likely full in ~" + rounded + " min");
                detail.setText(alternativeText(s));
                return true;
            }
        }
        // d) history says it usually fills up in the next hour
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int next = hour + 1 - HistoryStore.FIRST_HOUR;
        if (next >= 0 && next < HistoryStore.HOURS) {
            for (ParkingSpot s : counted) {
                HistoryStore.BusyTimes h = HistoryStore.busyTimes(this, s.code);
                if (h.hasData() && h.percent[next] >= 90 && h.percent[next] > s.percentFull) {
                    String day = Calendar.getInstance().getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.US);
                    title.setText("Your " + s.name + " usually fills up by " + hourText(hour + 1));
                    detail.setText((h.sameWeekday ? "Based on past " + day + "s · " : "")
                            + alternativeText(s));
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * "Try Garage A · 30% full" - a garage the user can park in instead of `busy`.
     * Prefers another followed garage under 80%, otherwise the least full usable garage
     * that takes the user's permit (or, with no permit chosen, one of `busy`'s permits).
     */
    private String alternativeText(ParkingSpot busy) {
        Permit mine = userPermit();
        ParkingSpot bestFollowed = null, best = null;
        for (ParkingSpot s : allSpots) {
            if (!s.isGarage() || s.code.equals(busy.code)) continue;
            if (!GarageStatus.isTracked(s) || !s.live || GarageStatus.reportedUnusable(this, s)) continue;
            if (s.percentFull >= 95) continue;
            boolean permitOk = false;
            if (mine != null) permitOk = s.permits.contains(mine);
            else for (Permit p : busy.permits) if (s.permits.contains(p)) permitOk = true;
            if (!permitOk) continue;

            if (GarageDetailActivity.isFollowing(this, s.code) && s.percentFull < 80
                    && (bestFollowed == null || s.percentFull < bestFollowed.percentFull)) bestFollowed = s;
            if (best == null || s.percentFull < best.percentFull) best = s;
        }
        ParkingSpot pick = bestFollowed != null ? bestFollowed : best;
        if (pick == null) return "No other garages with space for your permit right now";
        return "Try " + pick.name + " · " + pick.percentFull + "% full";
    }

    /** 13 -> "1 PM" */
    private static String hourText(int hour) {
        int h12 = hour % 12 == 0 ? 12 : hour % 12;
        return h12 + (hour < 12 || hour == 24 ? " AM" : " PM");
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        String code = intent.getStringExtra(EXTRA_REPORT_GARAGE);
        if (code != null) showReportSheet(code);
    }

    @Override
    public void onMapReady(@NonNull GoogleMap googleMap) {
        map = googleMap;

        map.getUiSettings().setMyLocationButtonEnabled(false);
        map.getUiSettings().setMapToolbarEnabled(false);
        map.getUiSettings().setZoomControlsEnabled(false);
        map.getUiSettings().setRotateGesturesEnabled(false);
        map.getUiSettings().setTiltGesturesEnabled(false);

        updateMapPadding();
        if (restoredCamera != null) {
            // after a rotation: keep looking at the same spot
            map.moveCamera(CameraUpdateFactory.newCameraPosition(restoredCamera));
        } else {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(UCF_CENTER, CAMPUS_ZOOM));
            map.setOnMapLoadedCallback(() -> showAllGarages(false));
        }
        map.setOnCameraMoveStartedListener(reason -> {
            if (reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) userMovedMap = true;
        });

        map.setOnMarkerClickListener(marker -> {
            Object tag = marker.getTag();
            if (tag instanceof ParkingSpot) {
                openSpot((ParkingSpot) tag);
                return true;
            }
            return false;
        });

        if (hasLocationPermission()) enableMyLocationDot();

        updateMarkers();
    }

    private void updateMarkers() {
        if (map == null) return;
        map.clear();
        for (ParkingSpot spot : shownSpots) {
            String snippet;
            if (!spot.isGarage()) {
                snippet = spot.permitLabel;
            } else {
                GarageStatus st = GarageStatus.of(this, spot);
                snippet = st.hasCount ? st.bigText + " full · " + st.smallText : st.label;
            }
            Marker marker = map.addMarker(new MarkerOptions()
                    .position(new LatLng(spot.lat, spot.lng))
                    .title(spot.name)
                    .snippet(snippet)
                    .icon(pinIcon(spot))
                    .anchor(0.5f, 0.5f));
            if (marker != null) marker.setTag(spot);
        }
    }

    // pin images already drawn, reused instead of redrawing them on every update
    private final Map<String, BitmapDescriptor> pinCache = new HashMap<>();

    private BitmapDescriptor pinIcon(ParkingSpot spot) {
        boolean garage = spot.isGarage();
        int size = Math.round(dp(garage ? 30 : 22));
        int fill = garage ? GarageStatus.of(this, spot).strong : permitColor(spot.permits.iterator().next());

        String key = spot.badge() + "|" + fill + "|" + size;
        BitmapDescriptor cached = pinCache.get(key);
        if (cached != null) return cached;

        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        float r = size / 2f;
        paint.setColor(0xFFFFFFFF);
        canvas.drawCircle(r, r, r, paint);
        paint.setColor(fill);
        canvas.drawCircle(r, r, r - dp(2), paint);

        paint.setColor(0xFFFFFFFF);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(dp(garage ? 13 : 10));
        float textY = r - (paint.descent() + paint.ascent()) / 2f;
        canvas.drawText(spot.badge(), r, textY, paint);

        BitmapDescriptor icon = BitmapDescriptorFactory.fromBitmap(bitmap);
        pinCache.put(key, icon);
        return icon;
    }

    private void showAllGarages(boolean animate) {
        if (map == null) return;
        userMovedMap = false;
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        for (ParkingSpot s : allSpots) {
            if (s.isGarage()) bounds.include(new LatLng(s.lat, s.lng));
        }
        int edge = Math.round(dp(40));
        try {
            if (animate) {
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), edge));
            } else {
                map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), edge));
            }
        } catch (IllegalStateException e) {
            // map not measured yet - fall back to the campus center
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(UCF_CENTER, CAMPUS_ZOOM));
        }
    }

    private void zoomToResults() {
        if (map == null || shownSpots.isEmpty()) return;
        if (shownSpots.size() == 1) {
            ParkingSpot s = shownSpots.get(0);
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(s.lat, s.lng), 17f));
            return;
        }
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        for (ParkingSpot s : shownSpots) bounds.include(new LatLng(s.lat, s.lng));
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), Math.round(dp(48))));
    }

    private void updateMapPadding() {
        if (map == null) return;
        View parent = (View) bottomSheet.getParent();
        int top = searchArea != null ? searchArea.getBottom() : 0;
        if (isLandscape()) {
            // panel on the left: keep the map's center and Google logo in the open area on the right
            map.setPadding(bottomSheet.getWidth(), top, 0, Math.round(dp(90)));
            return;
        }
        int bottom = Math.max(0, parent.getHeight() - bottomSheet.getTop());
        map.setPadding(0, top, 0, bottom);
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressWarnings("MissingPermission")
    private void enableMyLocationDot() {
        if (map != null && hasLocationPermission()) map.setMyLocationEnabled(true);
    }

    private void onLocateClicked() {
        if (hasLocationPermission()) {
            centerOnMyLocation();
        } else {
            centerAfterPermission = true;
            locationPermission.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION});
        }
    }

    @SuppressWarnings("MissingPermission")
    private void startLocationUpdates() {
        if (!hasLocationPermission()) return;
        if (locationManager == null) locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (locationManager == null) return;

        Location last = lastKnownLocation();
        if (last != null) onLocationChanged(last);

        stopLocationUpdates();
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            if (locationManager.isProviderEnabled(provider)) {
                locationManager.requestLocationUpdates(provider, 15_000, 20f, locationListener, Looper.getMainLooper());
            }
        }
    }

    private void stopLocationUpdates() {
        if (locationManager != null) locationManager.removeUpdates(locationListener);
    }

    private void onLocationChanged(@NonNull Location location) {
        ParkingData.setUserLocation(location.getLatitude(), location.getLongitude());
        ParkingData.updateDistances(allSpots);
        render();
    }

    @SuppressWarnings("MissingPermission")
    private Location lastKnownLocation() {
        if (!hasLocationPermission()) return null;
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        Location best = null;
        if (lm != null) {
            for (String provider : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
        }
        return best;
    }

    @SuppressWarnings("MissingPermission")
    private void centerOnMyLocation() {
        enableMyLocationDot();
        if (map == null) return;

        Location best = lastKnownLocation();
        if (best != null) {
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(
                    new LatLng(best.getLatitude(), best.getLongitude()), 17f));
        } else {
            Toast.makeText(this, "Couldn't find your location yet - showing campus", Toast.LENGTH_SHORT).show();
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(UCF_CENTER, CAMPUS_ZOOM));
        }
    }

    private void setUpBottomSheet() {
        bottomSheet = findViewById(R.id.bottom_sheet);
        mapButtons = findViewById(R.id.map_buttons);
        btnSeeAll = findViewById(R.id.btn_see_all);
        sheetScroll = findViewById(R.id.sheet_scroll);
        sheetBehavior = BottomSheetBehavior.from(bottomSheet);
        if (isLandscape()) {
            // short screen: open the panel further and keep a smaller collapsed header
            sheetBehavior.setHalfExpandedRatio(0.7f);
            sheetBehavior.setPeekHeight(Math.round(dp(150)));
        }
        sheetBehavior.setState(BottomSheetBehavior.STATE_HALF_EXPANDED);

        sheetBehavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
            @Override
            public void onStateChanged(@NonNull View sheet, int newState) {
                if (newState == BottomSheetBehavior.STATE_COLLAPSED
                        || newState == BottomSheetBehavior.STATE_HALF_EXPANDED
                        || newState == BottomSheetBehavior.STATE_EXPANDED) {
                    lastStableSheetState = newState;   // saved for rotation
                }
                updateSheetUi();
                if (searchQuery.isEmpty() && !userMovedMap
                        && (newState == BottomSheetBehavior.STATE_COLLAPSED
                        || newState == BottomSheetBehavior.STATE_HALF_EXPANDED)) {
                    showAllGarages(true);
                }
            }

            @Override
            public void onSlide(@NonNull View sheet, float slideOffset) {
                updateSheetUi();
            }
        });

        btnSeeAll.setOnClickListener(v ->
                sheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED));

        bottomSheet.post(this::updateSheetUi);
    }

    private void updateSheetUi() {
        updateMapPadding();
        updateMapButtons();
        updateSeeAll();
        updateListScrollArea();
    }

    private void updateSeeAll() {
        boolean fullScreen = bottomSheet.getTop() <= sheetBehavior.getExpandedOffset() + dp(8);
        btnSeeAll.setVisibility(fullScreen ? View.INVISIBLE : View.VISIBLE);
    }

    private void updateListScrollArea() {
        View parent = (View) bottomSheet.getParent();
        int hidden = Math.max(0, bottomSheet.getBottom() - parent.getHeight());
        if (sheetScroll.getPaddingBottom() != hidden) {
            sheetScroll.setPadding(0, 0, 0, hidden);
        }
    }

    private void updateMapButtons() {
        if (isLandscape()) {
            // sideways the buttons sit on the map, beside the panel - always shown
            mapButtons.setAlpha(1f);
            mapButtons.setVisibility(View.VISIBLE);
            return;
        }
        // fade out as the sheet's top gets close to the search bar + chips
        float overlayBottom = searchArea != null ? searchArea.getBottom() : dp(120);
        float fadeEnd = overlayBottom + dp(100);    // fully gone here
        float fadeStart = fadeEnd + dp(80);         // starts fading here
        float top = bottomSheet.getTop();
        float alpha = Math.max(0f, Math.min(1f, (top - fadeEnd) / (fadeStart - fadeEnd)));
        mapButtons.setAlpha(alpha);
        mapButtons.setVisibility(alpha == 0f ? View.INVISIBLE : View.VISIBLE);
    }

    private void setUpSearch() {
        inputSearch = findViewById(R.id.input_search);
        btnClearSearch = findViewById(R.id.btn_clear_search);

        inputSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                searchQuery = s.toString().trim();
                btnClearSearch.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);

                if (!searchQuery.isEmpty()
                        && sheetBehavior.getState() == BottomSheetBehavior.STATE_COLLAPSED) {
                    sheetBehavior.setState(BottomSheetBehavior.STATE_HALF_EXPANDED);
                }
                render();
            }
        });

        inputSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard();
                zoomToResults();
                return true;
            }
            return false;
        });

        btnClearSearch.setOnClickListener(v -> {
            inputSearch.setText("");
            hideKeyboard();
            showAllGarages(true);
        });
    }

    private void hideKeyboard() {
        inputSearch.clearFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(inputSearch.getWindowToken(), 0);
    }

    private void setUpChips() {
        chipPermits.put(findViewById(R.id.chip_all), null);
        chipPermits.put(findViewById(R.id.chip_commuter), Permit.COMMUTER);
        chipPermits.put(findViewById(R.id.chip_resident), Permit.RESIDENT);
        chipPermits.put(findViewById(R.id.chip_faculty), Permit.FACULTY);

        for (TextView chip : chipPermits.keySet()) {
            chip.setOnClickListener(v -> {
                selectedPermit = chipPermits.get((TextView) v);
                render();
            });
        }
    }

    private int permitColor(Permit permit) {
        if (permit == null) return color(R.color.ucf_ink);
        switch (permit) {
            case RESIDENT: return color(R.color.ucf_grey);
            case FACULTY:  return color(R.color.ucf_faculty);
            default:       return color(R.color.ucf_ink);
        }
    }

    private void updateChips() {
        for (Map.Entry<TextView, Permit> entry : chipPermits.entrySet()) {
            TextView chip = entry.getKey();
            Permit permit = entry.getValue();
            boolean selected = (permit == selectedPermit);
            int permitColor = permitColor(permit);

            if (selected) {
                chip.setBackgroundTintList(ColorStateList.valueOf(permitColor));
                chip.setTextColor(0xFFFFFFFF);
                chip.setText(chip.getText().toString());
            } else {
                chip.setBackgroundTintList(null);
                chip.setTextColor(color(R.color.ucf_ink));
                String text = chip.getText().toString();
                SpannableString styled = new SpannableString(text);
                int dot = text.indexOf('●');
                if (dot >= 0) {
                    styled.setSpan(new ForegroundColorSpan(permitColor), dot, dot + 1,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                chip.setText(styled);
            }
        }
    }

    private void render() {
        updateChips();

        boolean searching = !searchQuery.isEmpty();
        List<ParkingSpot> shown = new ArrayList<>();
        for (ParkingSpot spot : allSpots) {
            if (!spot.allows(selectedPermit)) continue;
            if (searching) {
                if (spot.matches(searchQuery)) shown.add(spot);
            } else if (spot.isGarage()) {
                shown.add(spot);
            }
        }

        final String q = searchQuery;
        // garages with "Notify me" turned on float to the top (after the best search matches)
        Comparator<ParkingSpot> order = Comparator
                .comparingInt((ParkingSpot s) -> searching ? -s.matchScore(q) : 0)
                .thenComparing(s -> !GarageDetailActivity.isFollowing(this, s.code))
                .thenComparing(s -> !s.isGarage())
                .thenComparingInt(s -> s.isGarage() ? GarageStatus.of(this, s).sortKey : 0)
                .thenComparingDouble(s -> s.distanceMiles);
        shown.sort(order);

        txtSheetTitle.setText(searching
                ? "Results for “" + searchQuery + "”"
                : "Garages near you");
        updatePredictionBanner(searching);
        txtNoResults.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);

        listGarages.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (ParkingSpot spot : shown) {
            View card = inflater.inflate(R.layout.item_parking, listGarages, false);
            bindCard(card, spot);
            listGarages.addView(card);
        }

        shownSpots = shown;
        updateMarkers();
        updateDataSourceText();
    }

    private void bindCard(View card, ParkingSpot spot) {
        TextView badge = card.findViewById(R.id.txt_badge);
        TextView name = card.findViewById(R.id.txt_name);
        TextView status = card.findViewById(R.id.txt_status);
        TextView subtitle = card.findViewById(R.id.txt_subtitle);
        View bar = card.findViewById(R.id.bar_container);
        View barFill = card.findViewById(R.id.bar_fill);
        View barEmpty = card.findViewById(R.id.bar_empty);
        View colPercent = card.findViewById(R.id.col_percent);
        TextView percent = card.findViewById(R.id.txt_percent);
        TextView left = card.findViewById(R.id.txt_left);

        name.setText(spot.name);

        // bell next to the name for garages the user gets alerts for
        View followBell = card.findViewById(R.id.img_following);
        followBell.setVisibility(spot.isGarage() && GarageDetailActivity.isFollowing(this, spot.code)
                ? View.VISIBLE : View.GONE);
        badge.setText(spot.badge());

        if (spot.isGarage()) {
            GarageStatus st = GarageStatus.of(this, spot);

            badge.setBackgroundTintList(ColorStateList.valueOf(st.soft));
            badge.setTextColor(st.strong);

            status.setVisibility(View.VISIBLE);
            status.setText("● " + st.label);
            status.setBackgroundTintList(ColorStateList.valueOf(st.soft));
            status.setTextColor(st.strong);

            String info = GarageStatus.isTracked(spot) && !GarageStatus.hasConfirmedReport(this, spot)
                    ? spot.permitLabel
                    : (st.label.equals("No recent reports") ? "Status from driver reports" : st.source);
            subtitle.setText(info + " · " + spot.distanceText());

            bar.setVisibility(View.VISIBLE);
            barFill.setBackgroundTintList(ColorStateList.valueOf(st.strong));
            setWeight(barFill, st.level);
            setWeight(barEmpty, 100 - st.level);

            colPercent.setVisibility(View.VISIBLE);
            percent.setText(st.bigText);
            left.setText(st.smallText);

            card.setOnClickListener(v -> openSpot(spot));
        } else {
            badge.setBackgroundTintList(ColorStateList.valueOf(color(R.color.ucf_grey_soft)));
            badge.setTextColor(permitColor(spot.permits.iterator().next()));
            status.setVisibility(View.GONE);
            subtitle.setText("Surface lot · " + spot.permitLabel + " · " + spot.distanceText());
            bar.setVisibility(View.GONE);
            colPercent.setVisibility(View.GONE);

            card.setOnClickListener(v -> openSpot(spot));
        }
    }

    private void setWeight(View view, float weight) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) view.getLayoutParams();
        lp.weight = weight;
        view.setLayoutParams(lp);
    }

    private String statusText(int percent) {
        if (percent >= 95) return "Full";
        if (percent >= 80) return "Filling fast";
        return "Open";
    }

    private int statusColor(int percent) {
        if (percent >= 95) return color(R.color.ucf_red);
        if (percent >= 80) return color(R.color.ucf_orange);
        return color(R.color.ucf_green);
    }

    private int statusSoftColor(int percent) {
        if (percent >= 95) return color(R.color.ucf_red_soft);
        if (percent >= 80) return color(R.color.ucf_orange_soft);
        return color(R.color.ucf_green_soft);
    }

    private void openSpot(ParkingSpot spot) {
        if (spot.isGarage()) openGarage(spot.code);
        else showLotInfo(spot);
    }

    private void openGarage(String code) {
        Intent intent = new Intent(this, GarageDetailActivity.class);
        intent.putExtra(GarageDetailActivity.EXTRA_GARAGE, code);
        startActivity(intent);
    }

    private void showLotInfo(ParkingSpot lot) {
        String message = lot.permitLabel
                + "\n" + lot.distanceText() + (ParkingData.hasUserLocation() ? " away" : " from the Student Union")
                + (lot.note.isEmpty() ? "" : "\n\n" + lot.note);
        new AlertDialog.Builder(this)
                .setTitle(lot.name)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    private ParkingSpot reportGarage;
    private ReportStore.Type reportType = ReportStore.Type.CLOSED;
    private int reportFloor = 0;
    private boolean reportGarageIsHere = false;

    private void showReportSheet(String presetCode) {
        showReportSheet(presetCode, 0, ReportStore.Type.CLOSED);
    }

    /** Opens the report sheet; floor + type are put back after a rotation. */
    private void showReportSheet(String presetCode, int presetFloor, ReportStore.Type presetType) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        reportDialog = dialog;
        dialog.setOnDismissListener(d -> { if (reportDialog == dialog) reportDialog = null; });
        View sheet = LayoutInflater.from(this).inflate(R.layout.sheet_report, null);
        dialog.setContentView(sheet);

        pickDefaultReportGarage();
        if (presetCode != null) {
            for (ParkingSpot s : allSpots) {
                if (s.isGarage() && s.code.equals(presetCode)) {
                    reportGarageIsHere = (s == reportGarage) && reportGarageIsHere;
                    reportGarage = s;
                }
            }
        }
        reportType = presetType;
        reportFloor = Math.max(0, Math.min(presetFloor, reportGarage.levels));
        LinearLayout floorChips = sheet.findViewById(R.id.floor_chips);

        TextView txtGarage = sheet.findViewById(R.id.txt_pick_garage);
        TextView btnSubmit = sheet.findViewById(R.id.btn_submit_report);
        TextView txtHint = sheet.findViewById(R.id.txt_report_hint);
        Map<View, ReportStore.Type> options = new HashMap<>();
        options.put(sheet.findViewById(R.id.option_closed), ReportStore.Type.CLOSED);
        options.put(sheet.findViewById(R.id.option_full), ReportStore.Type.FULL);
        options.put(sheet.findViewById(R.id.option_filling), ReportStore.Type.FILLING);
        options.put(sheet.findViewById(R.id.option_open), ReportStore.Type.OPEN);
        options.put(sheet.findViewById(R.id.option_blocked), ReportStore.Type.BLOCKED);

        Runnable[] refreshRef = new Runnable[1];
        Runnable refresh = () -> {
            buildFloorChips(floorChips, refreshRef[0]);
            txtGarage.setText(reportGarage.name + (reportGarageIsHere ? " · you’re here" : ""));
            btnSubmit.setText("Report \u201C" + reportType.label + "\u201D"
                    + (reportFloor > 0 ? " · " + reportGarage.floorName(reportFloor) : ""));
            txtHint.setText("Status updates once several drivers report the same thing");
            for (Map.Entry<View, ReportStore.Type> e : options.entrySet()) {
                boolean selected = e.getValue() == reportType;
                e.getKey().setBackground(optionBackground(e.getValue(), selected));
            }
        };

        refreshRef[0] = refresh;

        for (Map.Entry<View, ReportStore.Type> e : options.entrySet()) {
            e.getKey().setOnClickListener(v -> {
                reportType = e.getValue();
                refresh.run();
            });
        }

        sheet.findViewById(R.id.btn_pick_garage).setOnClickListener(v -> {
            List<ParkingSpot> garages = new ArrayList<>();
            for (ParkingSpot s : allSpots) if (s.isGarage()) garages.add(s);
            String[] names = new String[garages.size()];
            int checked = 0;
            for (int i = 0; i < garages.size(); i++) {
                names[i] = garages.get(i).name;
                if (garages.get(i) == reportGarage) checked = i;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Which garage?")
                    .setSingleChoiceItems(names, checked, (d, which) -> {
                        reportGarage = garages.get(which);
                        reportGarageIsHere = false;
                        reportFloor = 0;
                        refresh.run();
                        d.dismiss();
                    })
                    .show();
        });

        btnSubmit.setOnClickListener(v -> {
            ReportStore.save(this, reportGarage.code, reportFloor, reportType);
            dialog.dismiss();
            render();
            Toast.makeText(this, reportThanks(reportGarage, reportFloor, reportType), Toast.LENGTH_LONG).show();
        });

        if (ReportStore.DEMO_MODE) {
            btnSubmit.setOnLongClickListener(v -> {
                ReportStore.save(this, reportGarage.code, reportFloor, reportType);
                ReportStore.addDemoReports(this, reportGarage.code, reportFloor, reportType,
                        ReportStore.REPORTS_NEEDED - 1);
                dialog.dismiss();
                render();
                Toast.makeText(this, "Demo: added " + (ReportStore.REPORTS_NEEDED - 1)
                        + " pretend reports from other drivers", Toast.LENGTH_LONG).show();
                return true;
            });
            sheet.findViewById(R.id.txt_report_title).setOnLongClickListener(v -> {
                ReportStore.clearAll(this);
                dialog.dismiss();
                render();
                Toast.makeText(this, "Demo: all reports cleared", Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        refresh.run();

        dialog.setOnShowListener(d -> {
            View container = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (container != null) container.setBackgroundColor(Color.TRANSPARENT);
            dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
            dialog.getBehavior().setSkipCollapsed(true);
        });
        dialog.show();
    }

    private void buildFloorChips(LinearLayout container, Runnable onChange) {
        container.removeAllViews();
        for (int floor = 0; floor <= reportGarage.levels; floor++) {
            TextView chip = new TextView(this);
            chip.setText(floor == 0 ? "Whole garage" : reportGarage.floorName(floor));
            chip.setTextSize(12);
            chip.setTypeface(Typeface.DEFAULT_BOLD);
            chip.setGravity(android.view.Gravity.CENTER);
            int padH = Math.round(dp(14));
            chip.setPadding(padH, 0, padH, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, Math.round(dp(32)));
            lp.setMarginEnd(Math.round(dp(8)));
            chip.setLayoutParams(lp);

            boolean selected = floor == reportFloor;
            chip.setBackgroundResource(selected ? R.drawable.bg_pill : R.drawable.bg_pill_outline);
            chip.setBackgroundTintList(selected ? ColorStateList.valueOf(color(R.color.ucf_ink)) : null);
            chip.setTextColor(selected ? 0xFFFFFFFF : color(R.color.ucf_ink));

            final int f = floor;
            chip.setOnClickListener(v -> {
                reportFloor = f;
                if (onChange != null) onChange.run();
            });
            container.addView(chip);
        }
    }

    private String reportThanks(ParkingSpot garage, int floor, ReportStore.Type type) {
        String where = floor > 0 ? garage.name + " " + garage.floorName(floor) : garage.name;
        ReportStore.Summary sum = ReportStore.summary(this, garage.code, floor);
        if (sum.confirmed == type) {
            return "Thanks! " + where + " is now showing " + type.label + ".";
        }
        return "Thanks! " + where + " will show " + type.label + " once more drivers say the same.";
    }

    private void pickDefaultReportGarage() {
        reportGarageIsHere = false;
        Location here = lastKnownLocation();
        if (here != null) {
            ParkingSpot nearest = nearestGarage(here.getLatitude(), here.getLongitude());
            if (nearest != null && ParkingData.milesBetween(here.getLatitude(), here.getLongitude(),
                    nearest.lat, nearest.lng) < 0.1) {
                reportGarage = nearest;
                reportGarageIsHere = true;
                return;
            }
        }
        LatLng center = map != null ? map.getCameraPosition().target : UCF_CENTER;
        reportGarage = nearestGarage(center.latitude, center.longitude);
    }

    private ParkingSpot nearestGarage(double lat, double lng) {
        ParkingSpot best = null;
        double bestDist = Double.MAX_VALUE;
        for (ParkingSpot s : allSpots) {
            if (!s.isGarage()) continue;
            double d = ParkingData.milesBetween(lat, lng, s.lat, s.lng);
            if (d < bestDist) {
                bestDist = d;
                best = s;
            }
        }
        return best;
    }

    private GradientDrawable optionBackground(ReportStore.Type type, boolean selected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(color(R.color.ucf_bg));
        if (selected) {
            bg.setStroke(Math.round(dp(2)), optionColor(type));
        } else {
            bg.setStroke(Math.round(dp(1)), color(R.color.ucf_line));
        }
        return bg;
    }

    private int optionColor(ReportStore.Type type) {
        switch (type) {
            case FULL:    return color(R.color.ucf_orange);
            case FILLING: return color(R.color.ucf_gold);
            case OPEN:    return color(R.color.ucf_green);
            case BLOCKED: return color(R.color.ucf_grey);
            default:      return color(R.color.ucf_red);
        }
    }

    private void setUpMapButtons() {
        findViewById(R.id.btn_avatar).setOnClickListener(v -> openProfile());
        findViewById(R.id.btn_report).setOnClickListener(v -> showReportSheet(null));
        findViewById(R.id.btn_locate).setOnClickListener(v -> onLocateClicked());
    }

    /** The signed-in user's permit as a map filter (null = All permits / not chosen). */
    private Permit userPermit() {
        User user = UserRepository.get(this).currentUser();
        if (user == null || user.permit == null) return null;
        switch (user.permit) {
            case COMMUTER: return Permit.COMMUTER;
            case RESIDENT: return Permit.RESIDENT;
            case FACULTY:  return Permit.FACULTY;
            default:       return null;   // NONE
        }
    }

    /** Initials in the search bar circle ("Alayna Edwards" -> "AE"); person icon if no name yet. */
    private void showUserAvatar() {
        TextView initials = findViewById(R.id.txt_avatar_initials);
        View icon = findViewById(R.id.img_avatar_icon);
        User user = UserRepository.get(this).currentUser();
        String text = user != null ? initialsFor(user.preferredName) : "";
        initials.setText(text);
        initials.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        icon.setVisibility(text.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private static String initialsFor(String name) {
        if (name == null || name.trim().isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String part : name.trim().split("\\s+")) {
            if (!part.isEmpty() && sb.length() < 2) sb.append(Character.toUpperCase(part.charAt(0)));
        }
        return sb.toString();
    }

    /** Profile popup: name, email, permit, with Change permit and Log out. */
    private void openProfile() {
        UserRepository users = UserRepository.get(this);
        User user = users.currentUser();
        if (user == null) {
            goToLogin();
            return;
        }
        String name = user.preferredName != null ? user.preferredName : "No name set";
        String permit = permitLabel(user.permit);
        new AlertDialog.Builder(this)
                .setTitle(name)
                .setMessage(user.email + "\n\nPermit: " + permit)
                .setPositiveButton("Close", null)
                .setNeutralButton("Change permit", (d, w) ->
                        startActivity(new Intent(this, OnboardingPermitActivity.class)))
                .setNegativeButton("Log out", (d, w) -> {
                    users.logout();
                    goToLogin();
                })
                .show();
    }

    private static String permitLabel(User.Permit p) {
        if (p == null) return "Not chosen";
        switch (p) {
            case COMMUTER: return "Commuter";
            case RESIDENT: return "Resident";
            case FACULTY:  return "Faculty & Staff";
            default:       return "No permit";
        }
    }

    /** Back to login with nothing left behind it (so Back can't return to the map). */
    private void goToLogin() {
        Intent i = new Intent(this, LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    private void setUpBottomNav() {
        // nav_map: already here
        findViewById(R.id.nav_forum).setOnClickListener(v -> comingSoon("Forum"));
        findViewById(R.id.nav_alerts).setOnClickListener(v -> comingSoon("Alerts"));
        findViewById(R.id.nav_profile).setOnClickListener(v -> openProfile());
    }

    private void comingSoon(String name) {
        Toast.makeText(this, name + " coming soon", Toast.LENGTH_SHORT).show();
    }

    private int color(int resId) {
        return ContextCompat.getColor(this, resId);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
