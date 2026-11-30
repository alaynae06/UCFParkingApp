package com.example.myapplication;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONTokener;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class GarageApi {

    // UCF garage status page
    public static final String URL = "https://parking.ucf.edu/resources/garage-availability/";

    // how often the map screen refreshes
    public static final long REFRESH_MS = 2 * 60 * 1000;
    private static final long TIMEOUT_MS = 20_000;
    private static final long CHECK_EVERY_MS = 1_000;

    private static final String READ_TABLE_JS =
            "(function(){var out=[];"
            + "document.querySelectorAll('table tr').forEach(function(tr){"
            + "var c=tr.querySelectorAll('td');"
            + "if(c.length>=3){out.push([c[0].innerText.trim(),c[1].innerText.trim(),"
            + "c[2].innerText.trim(),c.length>3?c[3].innerText.trim():'']);}"
            + "});return JSON.stringify(out);})()";

    // live info for one garage
    public static final class Live {
        public final int maxSpaces;
        public final int spacesLeft;
        public final double percentFull;

        Live(int maxSpaces, int spacesLeft, double percentFull) {
            this.maxSpaces = maxSpaces;
            this.spacesLeft = spacesLeft;
            this.percentFull = percentFull;
        }
    }

    public interface Callback {
        void onResult(boolean success);
    }

    private static final Handler main = new Handler(Looper.getMainLooper());

    private static final Map<String, Live> cache = new HashMap<>();
    private static long lastUpdated = 0;

    private static WebView webView;          // reused between refreshes
    private static Callback pending;         // callback for the refresh in progress
    private static long startedAt;

    private GarageApi() { }

    // loads page and reads table
    @SuppressLint("SetJavaScriptEnabled")
    public static void refresh(Activity activity, Callback callback) {
        if (pending != null) return;   // a refresh is already running

        if (webView == null || webView.getContext() != activity) {
            release();
            webView = new WebView(activity);
            WebSettings settings = webView.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            webView.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageFinished(WebView view, String url) {
                    main.postDelayed(GarageApi::readTable, CHECK_EVERY_MS);
                }
            });

            webView.setAlpha(0f);
            webView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            ViewGroup root = activity.findViewById(android.R.id.content);
            root.addView(webView, new ViewGroup.LayoutParams(1, 1));
        }
        pending = callback;
        startedAt = System.currentTimeMillis();
        webView.loadUrl(URL);
    }

    public static void release() {
        main.removeCallbacksAndMessages(null);
        if (webView != null) {
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) parent.removeView(webView);
            webView.destroy();
            webView = null;
        }
        pending = null;
    }

    // copies last live numbers onto the matching garages
    public static void applyTo(List<ParkingSpot> spots) {
        for (ParkingSpot s : spots) {
            if (!s.isGarage()) continue;
            Live live = cache.get(s.code);
            if (live != null) s.setLive(live.maxSpaces, live.spacesLeft, live.percentFull);
        }
    }

    // numbers older than count below are grayed out
    public static final long STALE_MS = 10 * 60 * 1000;

    private static boolean lastFailed = false;

    public static boolean hasLiveData() {
        return lastUpdated > 0;
    }

    public static boolean isFresh() {
        return lastUpdated > 0 && System.currentTimeMillis() - lastUpdated < STALE_MS;
    }
    public static boolean isLoading() {
        return lastUpdated == 0 && !lastFailed;
    }

    public static long lastUpdated() {
        return lastUpdated;
    }
    private static void readTable() {
        if (webView == null || pending == null) return;
        webView.evaluateJavascript(READ_TABLE_JS, result -> {
            Map<String, Live> rows = parse(result);
            if (!rows.isEmpty()) {
                cache.putAll(rows);
                lastUpdated = System.currentTimeMillis();
                finish(true);
            } else if (System.currentTimeMillis() - startedAt > TIMEOUT_MS) {
                finish(false);
            } else {
                main.postDelayed(GarageApi::readTable, CHECK_EVERY_MS);
            }
        });
    }

    private static void finish(boolean success) {
        lastFailed = !success;
        Callback cb = pending;
        pending = null;
        if (cb != null) cb.onResult(success);
    }

    // turns pages rows into numbers
    static Map<String, Live> parse(String jsResult) {
        Map<String, Live> out = new HashMap<>();
        try {
            Object value = new JSONTokener(jsResult).nextValue();
            JSONArray rows = new JSONArray(value.toString());
            for (int i = 0; i < rows.length(); i++) {
                JSONArray r = rows.getJSONArray(i);
                String code = codeFor(r.getString(0));
                Integer avail = number(r.getString(1));
                Integer total = number(r.getString(2));
                if (code == null || avail == null || total == null || total <= 0) continue;

                avail = Math.max(0, Math.min(avail, total));
                double percent = 100.0 * (total - avail) / total;
                out.put(code, new Live(total, avail, percent));
            }
        } catch (Exception e) {
            out.clear();
        }
        return out;
    }

    private static Integer number(String text) {
        String digits = text.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return null;
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String codeFor(String pageName) {
        String n = pageName.trim().toLowerCase(Locale.US);
        if (n.contains("libra")) return "Libra";
        if (n.startsWith("garage ")) {
            String letter = n.substring(7).trim();
            if (letter.length() == 1) return letter.toUpperCase(Locale.US);
        }
        return null;
    }
}
