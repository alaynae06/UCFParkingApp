package com.example.myapplication;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.List;

/**
 * Local forum storage: posts, upvotes and comments.
 *
 * This is a per-device store. Posts are only visible on the phone that wrote them until the
 * forum moves to the shared Firebase backend from the project plan; this class is the one
 * place to swap out when that happens.
 */
public final class ForumRepository {

    public enum Filter { LATEST, TOP_WEEK, REPORTS, TIPS }

    public enum Category {
        TIP("Tip"), REPORT("Garage update"), QUESTION("Question");

        public final String label;

        Category(String label) { this.label = label; }

        static Category fromDb(String v) {
            for (Category c : values()) if (c.name().equals(v)) return c;
            return TIP;
        }
    }

    public static final class Post {
        public final long id;
        public final long authorId;
        public final String authorName;      // null = anonymous
        public final User.Permit authorPermit; // null when anonymous or not chosen
        public final Category category;
        public final String garage;          // garage code, may be null
        public final String body;
        public final long createdAt;
        public final int upvotes;
        public final int comments;
        public final boolean upvotedByMe;
        public final boolean mine;

        Post(long id, long authorId, String authorName, User.Permit authorPermit, Category category,
             String garage, String body, long createdAt, int upvotes, int comments,
             boolean upvotedByMe, boolean mine) {
            this.id = id;
            this.authorId = authorId;
            this.authorName = authorName;
            this.authorPermit = authorPermit;
            this.category = category;
            this.garage = garage;
            this.body = body;
            this.createdAt = createdAt;
            this.upvotes = upvotes;
            this.comments = comments;
            this.upvotedByMe = upvotedByMe;
            this.mine = mine;
        }

        public boolean isAnonymous() { return authorName == null; }
    }

    public static final class Comment {
        public final long id;
        public final String authorName;
        public final String body;
        public final long createdAt;

        Comment(long id, String authorName, String body, long createdAt) {
            this.id = id;
            this.authorName = authorName;
            this.body = body;
            this.createdAt = createdAt;
        }
    }

    private static final long WEEK_MS = 7L * 24 * 60 * 60 * 1000;
    private static final int FEED_LIMIT = 100;

    private static volatile ForumRepository instance;
    private final ForumDbHelper helper;

    private ForumRepository(Context context) {
        helper = new ForumDbHelper(context);
    }

    public static ForumRepository get(Context context) {
        if (instance == null) {
            synchronized (ForumRepository.class) {
                if (instance == null) instance = new ForumRepository(context);
            }
        }
        return instance;
    }

    /** The name a user is shown under: preferred name, else the start of their email. */
    public static String displayName(User u) {
        if (u.preferredName != null && !u.preferredName.trim().isEmpty()) return u.preferredName.trim();
        return ForumText.nameFromEmail(u.email);
    }

    public synchronized List<Post> feed(Filter filter, long viewerId) {
        String where = "";
        String[] extra = new String[0];
        String order = "p.created_at DESC";
        switch (filter) {
            case TOP_WEEK:
                where = "WHERE p.created_at >= ? ";
                extra = new String[]{String.valueOf(System.currentTimeMillis() - WEEK_MS)};
                order = "up DESC, p.created_at DESC";
                break;
            case REPORTS:
                where = "WHERE p.category = 'REPORT' ";
                break;
            case TIPS:
                where = "WHERE p.category = 'TIP' ";
                break;
            default:
                break;
        }
        String sql = "SELECT p.id, p.author_id, p.author_name, p.author_permit, p.category, p.garage, "
                + "p.body, p.created_at, "
                + "(SELECT COUNT(*) FROM votes v WHERE v.post_id = p.id) AS up, "
                + "(SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS cm, "
                + "EXISTS(SELECT 1 FROM votes v WHERE v.post_id = p.id AND v.user_id = ?) AS voted "
                + "FROM posts p " + where + "ORDER BY " + order + " LIMIT " + FEED_LIMIT;

        String[] args = new String[1 + extra.length];
        args[0] = String.valueOf(viewerId);
        System.arraycopy(extra, 0, args, 1, extra.length);

        List<Post> out = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().rawQuery(sql, args)) {
            while (c.moveToNext()) out.add(postFrom(c, viewerId));
        }
        return out;
    }

    /** Returns the post with its current counts, or null if it no longer exists. */
    public synchronized Post getPost(long postId, long viewerId) {
        String sql = "SELECT p.id, p.author_id, p.author_name, p.author_permit, p.category, p.garage, "
                + "p.body, p.created_at, "
                + "(SELECT COUNT(*) FROM votes v WHERE v.post_id = p.id) AS up, "
                + "(SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS cm, "
                + "EXISTS(SELECT 1 FROM votes v WHERE v.post_id = p.id AND v.user_id = ?) AS voted "
                + "FROM posts p WHERE p.id = ?";
        try (Cursor c = helper.getReadableDatabase().rawQuery(sql,
                new String[]{String.valueOf(viewerId), String.valueOf(postId)})) {
            return c.moveToFirst() ? postFrom(c, viewerId) : null;
        }
    }

    /**
     * Adds a post. Returns the new id, or -1 if the text is empty/too long or a garage update has no garage.
     */
    public synchronized long addPost(User author, Category category, String garageCode,
                                     String body, boolean anonymous) {
        String clean = ForumText.cleanBody(body, ForumText.MAX_POST_LENGTH);
        if (clean == null) return -1;
        if (category == Category.REPORT && (garageCode == null || garageCode.isEmpty())) return -1;

        ContentValues v = new ContentValues();
        v.put("author_id", author.id);
        if (!anonymous) {
            v.put("author_name", displayName(author));
            if (author.permit != null) v.put("author_permit", author.permit.name());
        }
        v.put("category", category.name());
        if (garageCode != null && !garageCode.isEmpty()) v.put("garage", garageCode);
        v.put("body", clean);
        v.put("created_at", System.currentTimeMillis());
        return helper.getWritableDatabase().insert("posts", null, v);
    }

    /** Adds the vote if the user hasn't voted, removes it if they have. Returns true if now voted. */
    public synchronized boolean toggleUpvote(long postId, long userId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        String[] key = {String.valueOf(postId), String.valueOf(userId)};
        int removed = db.delete("votes", "post_id = ? AND user_id = ?", key);
        if (removed > 0) return false;
        ContentValues v = new ContentValues();
        v.put("post_id", postId);
        v.put("user_id", userId);
        db.insertWithOnConflict("votes", null, v, SQLiteDatabase.CONFLICT_IGNORE);
        return true;
    }

    /** Deletes the post (and its votes and comments) if {@code userId} wrote it. */
    public synchronized boolean deletePost(long postId, long userId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            int n = db.delete("posts", "id = ? AND author_id = ?",
                    new String[]{String.valueOf(postId), String.valueOf(userId)});
            if (n > 0) {
                db.delete("votes", "post_id = ?", new String[]{String.valueOf(postId)});
                db.delete("comments", "post_id = ?", new String[]{String.valueOf(postId)});
            }
            db.setTransactionSuccessful();
            return n > 0;
        } finally {
            db.endTransaction();
        }
    }

    public synchronized List<Comment> comments(long postId) {
        List<Comment> out = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().query("comments",
                new String[]{"id", "author_name", "body", "created_at"},
                "post_id = ?", new String[]{String.valueOf(postId)}, null, null, "created_at ASC")) {
            while (c.moveToNext()) out.add(new Comment(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)));
        }
        return out;
    }

    /** Returns false if the comment is empty/too long. */
    public synchronized boolean addComment(long postId, User author, String body) {
        String clean = ForumText.cleanBody(body, ForumText.MAX_COMMENT_LENGTH);
        if (clean == null) return false;
        ContentValues v = new ContentValues();
        v.put("post_id", postId);
        v.put("author_id", author.id);
        v.put("author_name", displayName(author));
        v.put("body", clean);
        v.put("created_at", System.currentTimeMillis());
        return helper.getWritableDatabase().insert("comments", null, v) != -1;
    }

    private static Post postFrom(Cursor c, long viewerId) {
        long authorId = c.getLong(1);
        return new Post(c.getLong(0), authorId, c.getString(2), User.Permit.fromDb(c.getString(3)),
                Category.fromDb(c.getString(4)), c.getString(5), c.getString(6), c.getLong(7),
                c.getInt(8), c.getInt(9), c.getInt(10) == 1, authorId == viewerId);
    }
}
