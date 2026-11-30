package com.example.myapplication;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import com.example.myapplication.ParkingSpot.Permit;
import com.example.myapplication.ParkingSpot.Type;

public final class ParkingData {


    public static final double REF_LAT = 28.601908;
    public static final double REF_LNG = -81.200568;
    private static Double userLat = null;
    private static Double userLng = null;

    private ParkingData() { }

    public static void setUserLocation(double lat, double lng) {
        userLat = lat;
        userLng = lng;
    }

    public static boolean hasUserLocation() {
        return userLat != null;
    }
    public static void updateDistances(List<ParkingSpot> list) {
        withDistances(list);
    }

    public static List<ParkingSpot> all() {
        List<ParkingSpot> list = new ArrayList<>();

        // ===== GARAGES =====
        // code, name, permits, label, capacity, SAMPLE % full, lat, lng, note
        list.add(garage("A", "Garage A", commuterAndStaff(), "Commuter · Faculty & Staff", 1647, 30,
                28.599843, -81.205647, "Usually has spaces 9 AM-noon. 12491 University Blvd."));
        list.add(garage("B", "Garage B", commuterAndStaff(), "Commuter · Faculty & Staff", 1289, 88,
                28.596898, -81.200507, "Parking & Transportation Services main office."));
        list.add(garage("C", "Garage C", commuterAndStaff(), "Commuter · Faculty & Staff", 1852, 93,
                28.602342, -81.195910, "Largest garage on campus. One of the first to fill, often by 9 AM."));
        list.add(garage("D", "Garage D", commuterAndStaff(), "Commuter · Faculty & Staff", 1279, 45,
                28.604809, -81.197028, "Often full by 9 AM. No overnight parking 12-6 AM."));
        list.add(garage("E", "Garage E", EnumSet.of(Permit.RESIDENT), "Resident · Towers", 697, 70,
                28.606520, -81.195230, "Towers at Knights Plaza residents (KP permit)."));
        list.add(garage("F", "Garage F", EnumSet.of(Permit.COMMUTER), "Commuter · Events garage", 678, 20,
                28.608674, -81.196537, "Events garage for the arena and stadium. No overnight parking 12-6 AM."));
        list.add(garage("G", "Garage G", EnumSet.of(Permit.RESIDENT), "Resident · Towers", 697, 75,
                28.608820, -81.197711, "Towers 1 & 2 residents (KP permit)."));
        list.add(garage("H", "Garage H", commuterAndStaff(), "Commuter · Faculty & Staff", 1340, 100,
                28.605035, -81.201205, "On Gemini Blvd near Knights Plaza and the Psychology Building. Often full by 9 AM. No overnight parking 12-6 AM."));
        list.add(garage("I", "Garage I", commuterAndStaff(), "Commuter · Faculty & Staff", 1270, 62,
                28.601155, -81.204896, "Usually has spaces 9 AM-noon."));
        list.add(garage("Libra", "Libra Garage", EnumSet.of(Permit.RESIDENT), "Resident · R permit", 1039, 55,
                28.596068, -81.196644, "Residents of Apollo, Libra and Academic Village (Hercules, Neptune, Nike)."));

        list.add(lot("B1", "Lot B1", 'B', 28.599230, -81.203038, ""));
        list.add(lot("B2", "Lot B2", 'B', 28.598582, -81.201756, ""));
        list.add(lot("B3", "Lot B3", 'C', 28.598308, -81.203849, ""));
        list.add(lot("B4", "Lot B4", 'D', 28.597507, -81.202259, "Has short-term (3 hr) spaces."));
        list.add(lot("B5", "Lot B5", 'D', 28.597384, -81.204404, ""));
        list.add(lot("B6", "Lot B6", 'D', 28.596530, -81.202837, "Visitor & Parking Information Center, 1-2 hr visitor spaces."));
        list.add(lot("B7", "Lot B7 (Faculty & Staff)", 'C', 28.595298, -81.203397, ""));
        list.add(lot("B7", "Lot B7 (Residents)", 'R', 28.596018, -81.201998, "R permit residents, where signed."));
        list.add(lot("B7", "Lot B7 (Students)", 'D', 28.595247, -81.201974, ""));
        list.add(lot("B8", "Lot B8 (Faculty & Staff)", 'C', 28.595102, -81.200716, ""));
        list.add(lot("B8", "Lot B8 (Residents)", 'R', 28.593773, -81.201369, "R permit residents."));
        list.add(lot("B9", "Lot B9", 'D', 28.596980, -81.198930, ""));
        list.add(lot("B10", "Lot B10", 'C', 28.596472, -81.198096, ""));
        list.add(lot("B11", "Lot B11", 'C', 28.597254, -81.197355, ""));
        list.add(lot("B15", "Lot B15", 'R', 28.594334, -81.196573, "R permit residents."));
        list.add(lot("B16", "Lot B16", 'C', 28.592245, -81.196895, ""));
        list.add(lot("B17", "Lot B17", 'C', 28.591808, -81.195769, ""));
        list.add(lot("B18", "Lot B18", 'C', 28.590807, -81.196929, ""));
        list.add(lot("C2", "Lot C2", 'C', 28.601343, -81.196133, ""));
        list.add(lot("C3", "Lot C3", 'D', 28.599331, -81.197597, ""));
        list.add(lot("D1", "Lot D1", 'C', 28.603912, -81.197597, ""));
        list.add(lot("D2", "Lot D2", 'D', 28.603923, -81.196396, ""));
        list.add(lot("E1", "Lot E1", 'C', 28.606013, -81.194426, ""));
        list.add(lot("E2", "Lot E2", 'D', 28.606810, -81.193640, ""));
        list.add(lot("E4", "Lot E4", 'D', 28.604232, -81.189985, ""));
        list.add(lot("H2", "Lot H2", 'C', 28.602284, -81.203242, ""));
        list.add(lot("H3", "Lot H3", 'D', 28.601837, -81.204999, ""));
        list.add(lot("H4", "Lot H4 (Faculty & Staff)", 'C', 28.603007, -81.204310, ""));
        list.add(lot("H4", "Lot H4 (Students)", 'D', 28.602875, -81.205149, ""));
        list.add(lot("H5", "Lot H5", 'R', 28.603726, -81.203977, "Lake Claire residents (LC permit)."));
        list.add(lot("H6", "Lot H6", 'R', 28.604580, -81.203421, "Lake Claire residents (LC permit)."));
        list.add(lot("H7", "Lot H7", 'R', 28.605205, -81.202456, "Lake Claire residents (LC permit)."));
        list.add(lot("H8", "Lot H8", 'R', 28.604387, -81.204703, "Lake Claire residents (LC permit)."));
        list.add(lot("H9", "Lot H9", 'R', 28.604982, -81.204014, "Lake Claire residents (LC permit)."));
        list.add(lot("H10", "Lot H10", 'D', 28.606506, -81.203007, ""));
        list.add(lot("UCFPD", "UCF Police Lot", 'D', 28.592649, -81.196369, "Next to UCF Police."));

        for (ParkingSpot s : list) {
            if (s.code.equals("H")) s.levels = 4;
            else if (s.code.equals("Libra")) s.levels = 6;
        }

        withDistances(list);
        GarageApi.applyTo(list);
        return list;
    }

    private static EnumSet<Permit> commuterAndStaff() {
        return EnumSet.of(Permit.COMMUTER, Permit.FACULTY);
    }

    private static ParkingSpot garage(String code, String name, EnumSet<Permit> permits, String label,
                                      int capacity, int samplePercent, double lat, double lng, String note) {
        return new ParkingSpot(code, name, Type.GARAGE, permits, label, capacity, samplePercent, lat, lng, note);
    }

    private static ParkingSpot lot(String code, String name, char permitLetter,
                                   double lat, double lng, String note) {
        EnumSet<Permit> permits;
        String label;
        switch (permitLetter) {
            case 'B':
                permits = EnumSet.of(Permit.FACULTY);
                label = "Faculty · B permit";
                break;
            case 'C':
                permits = EnumSet.of(Permit.FACULTY);
                label = "Staff · C permit";
                break;
            case 'R':
                permits = EnumSet.of(Permit.RESIDENT);
                label = "Resident";
                break;
            default: // 'D'
                permits = EnumSet.of(Permit.COMMUTER);
                label = "Commuter & visitors · D permit";
                break;
        }
        return new ParkingSpot(code, name, Type.LOT, permits, label, 0, -1, lat, lng, note);
    }

    private static List<ParkingSpot> withDistances(List<ParkingSpot> list) {
        double fromLat = userLat != null ? userLat : REF_LAT;
        double fromLng = userLng != null ? userLng : REF_LNG;
        for (ParkingSpot s : list) {
            s.distanceMiles = milesBetween(fromLat, fromLng, s.lat, s.lng);
        }
        return list;
    }

    public static double milesBetween(double lat1, double lng1, double lat2, double lng2) {
        double r = 3958.8; // Earth radius in miles
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
