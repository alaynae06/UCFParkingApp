package com.example.myapplication;

import java.util.EnumSet;
import java.util.Locale;

public class ParkingSpot {

    public enum Type { GARAGE, LOT }

    public enum Permit { COMMUTER, RESIDENT, FACULTY }

    public final String code;
    public final String name;
    public final Type type;
    public final EnumSet<Permit> permits;
    public final String permitLabel;
    public int capacity;
    public int percentFull;
    public boolean live = false;
    private int liveSpacesLeft = -1;
    public final double lat;
    public final double lng;
    public final String note;
    public double distanceMiles;
    public int levels = 6;

    public ParkingSpot(String code, String name, Type type, EnumSet<Permit> permits,
                       String permitLabel, int capacity, int percentFull,
                       double lat, double lng, String note) {
        this.code = code;
        this.name = name;
        this.type = type;
        this.permits = permits;
        this.permitLabel = permitLabel;
        this.capacity = capacity;
        this.percentFull = percentFull;
        this.lat = lat;
        this.lng = lng;
        this.note = note;
    }

    public String floorName(int floor) {
        return floor >= levels ? "Roof" : "Floor " + floor;
    }

    public boolean isGarage() {
        return type == Type.GARAGE;
    }

    public String badge() {
        if (!isGarage()) return "P";
        return code.substring(0, 1).toUpperCase(Locale.US);
    }

    public void setLive(int maxSpaces, int spacesLeft, double percent) {
        this.capacity = maxSpaces;
        this.liveSpacesLeft = Math.max(0, spacesLeft);
        this.percentFull = (int) Math.max(0, Math.min(100, Math.round(percent)));
        this.live = true;
    }

    public int spacesLeft() {
        if (liveSpacesLeft >= 0) return liveSpacesLeft;
        if (capacity <= 0 || percentFull < 0) return 0;
        return Math.round(capacity * (100 - percentFull) / 100f);
    }

    public String distanceText() {
        if (distanceMiles < 0.19) {
            long feet = Math.round(distanceMiles * 5280 / 50.0) * 50;
            return Math.max(50, feet) + " ft";
        }
        if (distanceMiles < 10) return String.format(Locale.US, "%.1f mi", distanceMiles);
        return String.format(Locale.US, "%.0f mi", distanceMiles);
    }

    public int matchScore(String query) {
        String q = normalize(query);
        if (q.isEmpty()) return 0;

        String c = normalize(code);
        String n = normalize(name);
        String prefix = isGarage() ? "garage " : "lot ";

        if (q.equals(c) || q.equals(prefix + c) || q.equals(n)) return 100;
        if (n.startsWith(q) || c.startsWith(q) || (prefix + c).startsWith(q)) return 80;
        if (allWordsMatch(q, n + " " + c)) return 60;
        if (allWordsMatch(q, n + " " + c + " " + normalize(permitLabel) + " " + normalize(note))) return 30;
        return 0;
    }

    public boolean matches(String query) {
        return matchScore(query) > 0;
    }

    private static String normalize(String text) {
        // lowercase, turn punctuation into spaces, collapse spaces
        return text.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static boolean allWordsMatch(String query, String text) {
        String[] words = text.split(" ");
        for (String q : query.split(" ")) {
            boolean found = false;
            for (String w : words) {
                if (w.startsWith(q)) { found = true; break; }
            }
            if (!found) return false;
        }
        return true;
    }

    public boolean allows(Permit permit) {
        return permit == null || permits.contains(permit);
    }
}
