package com.example.myapplication;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GarageApi {

    // UCF garage status page
    public static final String URL = "https://parking.ucf.edu/resources/garage-availability/";

    // how often the map screen refreshes
    public static final long REFRESH_MS = 2 * 60 * 1000;
    private static final long TIMEOUT_MS = 30_000;

    // makes it easier checking bugs in logcat
    private static final String TAG = "GarageApi";
    private static final long CHECK_EVERY_MS = 1_000;
    private static final String READ_TABLE_JS =
            "(function(){var out=[];"
            + "document.querySelectorAll('table tr').forEach(function(tr){"
            + "var c=tr.querySelectorAll('td');"
            + "if(c.length>=3){out.push([c[0].innerText.trim(),c[1].innerText.trim(),"
            + "c[2].innerText.trim(),c.length>3?c[3].innerText.trim():'']);}"
            + "});"
            + "var t=document.body?document.body.innerText:'';"
            + "return JSON.stringify({rows:out,text:t.slice(0,8000)});})()";

    private static final Pattern TEXT_ROW =
            Pattern.compile("Garage\\s+([A-Z]|Libra)\\b[\\s:|]*(\\d[\\d,]*)\\s+(\\d[\\d,]*)");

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
        if (!ENABLED) {                 // TEST switch: live reader turned off
            lastFailed = true;
            if (callback != null) callback.onResult(false);
            return;
        }
        if (pending != null) return;   // a refresh is already running

        if (webView == null || webView.getContext() != activity) {
            release();
            webView = new WebView(activity);
            WebSettings settings = webView.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            // only the numbers are needed: skip downloading the page's pictures (saves memory and CPU)
            settings.setLoadsImagesAutomatically(false);
            settings.setBlockNetworkImage(true);
            webView.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageFinished(WebView view, String url) {
                    if (BLANK.equals(url)) return;   // the empty page it sits on between reads
                    Log.d(TAG, "page loaded: " + url);
                    main.postDelayed(GarageApi::readTable, CHECK_EVERY_MS);
                }

                @Override
                public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                    if (req.isForMainFrame()) {
                        Log.w(TAG, "page failed to load: " + err.getErrorCode() + " " + err.getDescription());
                    }
                }

                @Override
                public void onReceivedHttpError(WebView view, WebResourceRequest req, WebResourceResponse res) {
                    Log.w(TAG, "HTTP " + res.getStatusCode() + " for " + req.getUrl());
                }
            });

            ViewGroup root = activity.findViewById(android.R.id.content);
            webView.setAlpha(0f);
            webView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            // no forms to fill on this page; skipping autofill avoids a slow system check that froze the screen
            webView.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            webView.setFocusable(false);
            webView.setOnTouchListener((v, e) -> true);
            // small, phone-width page (a full-screen hidden page used too much memory and froze the app)
            int width = Math.round(360 * activity.getResources().getDisplayMetrics().density);
            root.addView(webView, 0, new ViewGroup.LayoutParams(width, width));
        }
        pending = callback;
        startedAt = System.currentTimeMillis();
        webView.setVisibility(View.VISIBLE);   // (still transparent) - only while reading
        webView.loadUrl(URL);
    }

    public static void release(Activity owner) {
        if (webView != null && webView.getContext() != owner) return;
        release();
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

    // copy of latest numbers for history
    public static Map<String, Live> snapshot() {
        return new HashMap<>(cache);
    }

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
                Log.d(TAG, "read " + rows.size() + " garages: " + rows.keySet());
                cache.putAll(rows);
                lastUpdated = System.currentTimeMillis();
                finish(true);
            } else if (System.currentTimeMillis() - startedAt > TIMEOUT_MS) {
                Log.w(TAG, "gave up after " + (TIMEOUT_MS / 1000) + " s. Page text starts with: "
                        + pageTextPreview(result));
                finish(false);
            } else {
                main.postDelayed(GarageApi::readTable, CHECK_EVERY_MS);
            }
        });
    }

    /**
     * TEST SWITCH: set to false to turn the live UCF reader off completely (garages show
     * "Unavailable"). Used to check whether the reader is what slows the app down.
     * Keep it true for the real app.
     */
    public static final boolean ENABLED = true;

    // empty page loaded between reads so UCF's page isn't left running behind the map
    private static final String BLANK = "about:blank";

    private static void finish(boolean success) {
        lastFailed = !success;
        // done reading: close UCF's page and hide the reader until the next refresh.
        // Left open, the page's scripts/animations made the map screen redraw nonstop -> "isn't responding"
        main.removeCallbacksAndMessages(null);
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl(BLANK);
            webView.setVisibility(View.GONE);
        }
        Callback cb = pending;
        pending = null;
        if (cb != null) cb.onResult(success);
    }

    // turns pages rows into numbers
    static Map<String, Live> parse(String jsResult) {
        Map<String, Live> out = new HashMap<>();
        try {
            Object value = new JSONTokener(jsResult).nextValue();
            JSONObject result = new JSONObject(value.toString());

            JSONArray rows = result.optJSONArray("rows");
            for (int i = 0; rows != null && i < rows.length(); i++) {
                JSONArray r = rows.getJSONArray(i);
                addRow(out, r.getString(0), r.getString(1), r.getString(2));
            }

            if (out.isEmpty()) {
                Matcher m = TEXT_ROW.matcher(result.optString("text", ""));
                while (m.find()) addRow(out, "Garage " + m.group(1), m.group(2), m.group(3));
            }
        } catch (Exception e) {
            out.clear();
        }
        return out;
    }

    private static void addRow(Map<String, Live> out, String name, String availText, String totalText) {
        String code = codeFor(name);
        Integer avail = number(availText);
        Integer total = number(totalText);
        if (code == null || avail == null || total == null || total <= 0) return;
        avail = Math.max(0, Math.min(avail, total));
        double percent = 100.0 * (total - avail) / total;
        out.put(code, new Live(total, avail, percent));
    }

    private static String pageTextPreview(String jsResult) {
        try {
            Object value = new JSONTokener(jsResult).nextValue();
            String text = new JSONObject(value.toString()).optString("text", "");
            text = text.replaceAll("\\s+", " ").trim();
            return text.isEmpty() ? "(empty page)" : text.substring(0, Math.min(300, text.length()));
        } catch (Exception e) {
            return "(couldn't read page: " + jsResult + ")";
        }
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
