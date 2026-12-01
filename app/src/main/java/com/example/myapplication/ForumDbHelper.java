package com.example.myapplication;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/** Local SQLite database for the forum (file: ucf_parking_forum.db). */
final class ForumDbHelper extends SQLiteOpenHelper {

    static final String DB_NAME = "ucf_parking_forum.db";
    private static final int DB_VERSION = 1;

    ForumDbHelper(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        // author_name is NULL for anonymous posts, so an anonymous author's name is never stored.
        // author_id is always kept so the author can delete their own post.
        db.execSQL("CREATE TABLE posts ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "author_id INTEGER NOT NULL, "
                + "author_name TEXT, "
                + "author_permit TEXT, "
                + "category TEXT NOT NULL, "
                + "garage TEXT, "
                + "body TEXT NOT NULL, "
                + "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE votes ("
                + "post_id INTEGER NOT NULL, "
                + "user_id INTEGER NOT NULL, "
                + "PRIMARY KEY (post_id, user_id))");
        db.execSQL("CREATE TABLE comments ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "post_id INTEGER NOT NULL, "
                + "author_id INTEGER NOT NULL, "
                + "author_name TEXT NOT NULL, "
                + "body TEXT NOT NULL, "
                + "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX comments_by_post ON comments (post_id)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Version 1 is the first schema. Add ALTER TABLE migrations here as the schema grows.
    }
}
