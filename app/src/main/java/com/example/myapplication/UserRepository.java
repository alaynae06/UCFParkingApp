package com.example.myapplication;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

/**
 * Local store of user logins (SQLite) plus the "who is signed in" session.
 *
 * Usage:
 *   UserRepository users = UserRepository.get(context);
 *   RegisterResult r = users.register(email, password);
 *   User u = users.login(email, password);   // null when email/password is wrong
 *   users.currentUser();                      // null when signed out
 *
 * register() and login() run PBKDF2 (~100-300 ms), so call them from a background thread,
 * not from a click handler on the UI thread.
 */
public final class UserRepository {

    public enum RegisterResult { OK, INVALID_EMAIL, WEAK_PASSWORD, EMAIL_TAKEN }

    private static final String PREFS = "user_session";
    private static final String KEY_CURRENT_USER_ID = "current_user_id";
    private static final String[] USER_COLUMNS = {
            UserDbHelper.COL_ID, UserDbHelper.COL_EMAIL, UserDbHelper.COL_NAME,
            UserDbHelper.COL_PERMIT, UserDbHelper.COL_CREATED, UserDbHelper.COL_LAST_LOGIN
    };

    private static volatile UserRepository instance;

    private final UserDbHelper helper;
    private final SharedPreferences session;

    private UserRepository(Context context) {
        Context app = context.getApplicationContext();
        helper = new UserDbHelper(app);
        session = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static UserRepository get(Context context) {
        if (instance == null) {
            synchronized (UserRepository.class) {
                if (instance == null) instance = new UserRepository(context);
            }
        }
        return instance;
    }

    /** Creates an account. Does not sign the user in. */
    public synchronized RegisterResult register(String email, String password) {
        if (!AuthValidator.isValidUcfEmail(email)) return RegisterResult.INVALID_EMAIL;
        if (!AuthValidator.isStrongEnoughPassword(password)) return RegisterResult.WEAK_PASSWORD;

        String normalized = AuthValidator.normalizeEmail(email);
        SQLiteDatabase db = helper.getWritableDatabase();
        if (emailExists(db, normalized)) return RegisterResult.EMAIL_TAKEN;

        String salt = PasswordHasher.newSalt();
        int iterations = PasswordHasher.DEFAULT_ITERATIONS;

        ContentValues v = new ContentValues();
        v.put(UserDbHelper.COL_EMAIL, normalized);
        v.put(UserDbHelper.COL_SALT, salt);
        v.put(UserDbHelper.COL_ITERATIONS, iterations);
        v.put(UserDbHelper.COL_HASH, PasswordHasher.hash(password, salt, iterations));
        v.put(UserDbHelper.COL_CREATED, System.currentTimeMillis());

        // UNIQUE on email is the final guard against a race the check above can't see.
        long id = db.insert(UserDbHelper.TABLE, null, v);
        return id == -1 ? RegisterResult.EMAIL_TAKEN : RegisterResult.OK;
    }

    /**
     * Checks the credentials and, if they match, signs the user in.
     * Returns null for both "no such email" and "wrong password" so callers can't tell which.
     */
    public synchronized User login(String email, String password) {
        if (email == null || password == null) return null;
        SQLiteDatabase db = helper.getWritableDatabase();

        try (Cursor c = db.query(UserDbHelper.TABLE,
                new String[]{UserDbHelper.COL_ID, UserDbHelper.COL_HASH, UserDbHelper.COL_SALT, UserDbHelper.COL_ITERATIONS},
                UserDbHelper.COL_EMAIL + " = ?", new String[]{AuthValidator.normalizeEmail(email)},
                null, null, null)) {
            if (!c.moveToFirst()) {
                // Burn comparable time so a missing account isn't noticeably faster than a wrong password.
                PasswordHasher.hash(password, PasswordHasher.newSalt(), PasswordHasher.DEFAULT_ITERATIONS);
                return null;
            }
            long id = c.getLong(0);
            if (!PasswordHasher.matches(password, c.getString(2), c.getInt(3), c.getString(1))) return null;

            ContentValues v = new ContentValues();
            v.put(UserDbHelper.COL_LAST_LOGIN, System.currentTimeMillis());
            db.update(UserDbHelper.TABLE, v, UserDbHelper.COL_ID + " = ?", new String[]{String.valueOf(id)});

            session.edit().putLong(KEY_CURRENT_USER_ID, id).apply();
            return getById(id);
        }
    }

    public void logout() {
        session.edit().remove(KEY_CURRENT_USER_ID).apply();
    }

    /** The signed-in user, or null if signed out (or the account was deleted). */
    public synchronized User currentUser() {
        long id = session.getLong(KEY_CURRENT_USER_ID, -1);
        if (id == -1) return null;
        User u = getById(id);
        if (u == null) logout();
        return u;
    }

    public synchronized User getById(long id) {
        try (Cursor c = helper.getReadableDatabase().query(UserDbHelper.TABLE, USER_COLUMNS,
                UserDbHelper.COL_ID + " = ?", new String[]{String.valueOf(id)}, null, null, null)) {
            return c.moveToFirst() ? fromCursor(c) : null;
        }
    }

    /** Onboarding step 1. Pass null to clear. */
    public synchronized void setPreferredName(long userId, String name) {
        String trimmed = name == null ? null : name.trim();
        update(userId, UserDbHelper.COL_NAME, trimmed == null || trimmed.isEmpty() ? null : trimmed);
    }

    /** Onboarding step 2. Pass null to clear. */
    public synchronized void setPermit(long userId, User.Permit permit) {
        update(userId, UserDbHelper.COL_PERMIT, permit == null ? null : permit.name());
    }

    /** Deletes the account and signs out if it was the current one. */
    public synchronized void deleteAccount(long userId) {
        helper.getWritableDatabase().delete(UserDbHelper.TABLE,
                UserDbHelper.COL_ID + " = ?", new String[]{String.valueOf(userId)});
        if (session.getLong(KEY_CURRENT_USER_ID, -1) == userId) logout();
    }

    private void update(long userId, String column, String value) {
        ContentValues v = new ContentValues();
        v.put(column, value);
        helper.getWritableDatabase().update(UserDbHelper.TABLE, v,
                UserDbHelper.COL_ID + " = ?", new String[]{String.valueOf(userId)});
    }

    private static boolean emailExists(SQLiteDatabase db, String normalizedEmail) {
        try (Cursor c = db.query(UserDbHelper.TABLE, new String[]{UserDbHelper.COL_ID},
                UserDbHelper.COL_EMAIL + " = ?", new String[]{normalizedEmail}, null, null, null)) {
            return c.moveToFirst();
        }
    }

    private static User fromCursor(Cursor c) {
        return new User(c.getLong(0), c.getString(1), c.getString(2),
                User.Permit.fromDb(c.getString(3)), c.getLong(4), c.getLong(5));
    }
}
