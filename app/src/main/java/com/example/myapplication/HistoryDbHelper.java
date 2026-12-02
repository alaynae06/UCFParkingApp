package com.example.myapplication;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/** Local database for the garage history (busy-times chart). Stays on each phone; it isn't shared. */
final class HistoryDbHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "ucf_parking_history.db";
    private static final int DB_VERSION = 1;

    static final String HISTORY = "garage_history";
    static final String H_ID = "id";
    static final String H_GARAGE = "garage_code";
    static final String H_PERCENT = "percent_full";
    static final String H_LEFT = "spaces_left";
    static final String H_TIME = "recorded_at";
    static final String H_DAY = "day_key";
    static final String H_WEEKDAY = "weekday";
    static final String H_HOUR = "hour";

    private static volatile HistoryDbHelper instance;

    static HistoryDbHelper get(Context context) {
        if (instance == null) {
            synchronized (HistoryDbHelper.class) {
                if (instance == null) instance = new HistoryDbHelper(context.getApplicationContext());
            }
        }
        return instance;
    }

    private HistoryDbHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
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

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // nothing to migrate yet
    }
}
