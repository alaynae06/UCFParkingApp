package com.example.myapplication;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/** Creates and versions the local SQLite database (file: ucf_parking_users.db). */
final class UserDbHelper extends SQLiteOpenHelper {

    static final String DB_NAME = "ucf_parking_users.db";
    private static final int DB_VERSION = 1;

    static final String TABLE = "users";
    static final String COL_ID = "id";
    static final String COL_EMAIL = "email";             // stored lower-case, unique
    static final String COL_HASH = "password_hash";
    static final String COL_SALT = "password_salt";
    static final String COL_ITERATIONS = "hash_iterations";
    static final String COL_NAME = "preferred_name";
    static final String COL_PERMIT = "permit_type";
    static final String COL_CREATED = "created_at";
    static final String COL_LAST_LOGIN = "last_login_at";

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
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Version 1 is the first schema. Add ALTER TABLE migrations here as the schema grows.
    }
}
