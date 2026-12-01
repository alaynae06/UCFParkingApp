package com.example.myapplication;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

final class UserDbHelper extends SQLiteOpenHelper {

    static final String DB_NAME = "ucf_parking_users.db";
    private static final int DB_VERSION = 3;

    static final String TABLE = "users";
    static final String COL_ID = "id";
    static final String COL_EMAIL = "email";
    static final String COL_HASH = "password_hash";
    static final String COL_SALT = "password_salt";
    static final String COL_ITERATIONS = "hash_iterations";
    static final String COL_NAME = "preferred_name";
    static final String COL_PERMIT = "permit_type";
    static final String COL_CREATED = "created_at";
    static final String COL_LAST_LOGIN = "last_login_at";
    static final String REPORTS = "reports";
    static final String R_ID = "id";
    static final String R_GARAGE = "garage_code";
    static final String R_FLOOR = "floor";
    static final String R_TYPE = "report_type";
    static final String R_USER = "user_key";
    static final String R_TIME = "created_at";
    static final String HISTORY = "garage_history";
    static final String H_ID = "id";
    static final String H_GARAGE = "garage_code";
    static final String H_PERCENT = "percent_full";
    static final String H_LEFT = "spaces_left";
    static final String H_TIME = "recorded_at";
    static final String H_DAY = "day_key";
    static final String H_WEEKDAY = "weekday";
    static final String H_HOUR = "hour";

    UserDbHelper(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " ("
                + COL_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + COL_EMAIL + " TEXT NOT NULL UNIQUE, "
                + COL_HASH + " TEXT NOT NULL, "
                + COL_SALT + " TEXT NOT NULL, "
                + COL_ITERATIONS + " INTEGER NOT NULL, "
                + COL_NAME + " TEXT, "
                + COL_PERMIT + " TEXT, "
                + COL_CREATED + " INTEGER NOT NULL, "
                + COL_LAST_LOGIN + " INTEGER NOT NULL DEFAULT 0)");
        createReportsTable(db);
        createHistoryTable(db);
    }

    private static void createHistoryTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + HISTORY + " ("
                + H_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + H_GARAGE + " TEXT NOT NULL, "
                + H_PERCENT + " REAL NOT NULL, "
                + H_LEFT + " INTEGER NOT NULL, "
                + H_TIME + " INTEGER NOT NULL, "
                + H_DAY + " INTEGER NOT NULL, "
                + H_WEEKDAY + " INTEGER NOT NULL, "
                + H_HOUR + " INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_lookup ON " + HISTORY
                + " (" + H_GARAGE + ", " + H_WEEKDAY + ", " + H_HOUR + ")");
    }

    private static void createReportsTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + REPORTS + " ("
                + R_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + R_GARAGE + " TEXT NOT NULL, "
                + R_FLOOR + " INTEGER NOT NULL DEFAULT 0, "
                + R_TYPE + " TEXT NOT NULL, "
                + R_USER + " TEXT NOT NULL, "
                + R_TIME + " INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_reports_garage ON " + REPORTS
                + " (" + R_GARAGE + ", " + R_FLOOR + ", " + R_TIME + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) createReportsTable(db);
        if (oldVersion < 3) createHistoryTable(db);
    }
}
