package com.example.myapplication;

/** The signed-in person: their Firebase account plus profile details. Never carries the password. */
public final class User {

    /** Matches the choices on the permit onboarding screen. */
    public enum Permit {
        COMMUTER, RESIDENT, FACULTY, NONE;

        public static Permit fromDb(String value) {
            if (value != null) {
                for (Permit p : values()) {
                    if (p.name().equals(value)) return p;
                }
            }
            return null; // not chosen yet ("I'll do this later")
        }
    }

    public final String id;            // Firebase uid
    public final String email;
    public final String preferredName; // may be null until onboarding step 1
    public final Permit permit;        // may be null until onboarding step 2
    public final long createdAt;
    public final long lastLoginAt;

    User(String id, String email, String preferredName, Permit permit, long createdAt, long lastLoginAt) {
        this.id = id;
        this.email = email;
        this.preferredName = preferredName;
        this.permit = permit;
        this.createdAt = createdAt;
        this.lastLoginAt = lastLoginAt;
    }
}
