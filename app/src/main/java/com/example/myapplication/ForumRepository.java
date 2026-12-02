package com.example.myapplication;

import android.content.Context;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The shared forum, stored in Firestore so every signed-in UCF user sees the same posts.
 *
 * Posts stream in through a live listener into a small in-memory copy, so feed(), getPost() and
 * statsFor() are instant and never block. Screens call addListener() to be told when anything changes
 * (a new post, an upvote from someone else...). Call these methods from the main thread.
 *
 * Firestore collections: posts/{id} (+ comments subcollection). See firestore.rules.
 */
public final class ForumRepository {

    public enum Filter { LATEST, TOP_WEEK, REPORTS, TIPS, QUESTIONS }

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
        public final String id;
        public final String authorId;
        public final String authorName;        // null = anonymous
        public final User.Permit authorPermit; // null when anonymous or not chosen
        public final Category category;
        public final String garage;            // garage code, may be null
        public final String body;
        public final long createdAt;
        public final int upvotes;
        public final int comments;
        public final boolean upvotedByMe;
        public final boolean mine;

        Post(String id, String authorId, String authorName, User.Permit authorPermit, Category category,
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
        public final String id;
        public final String authorName;   // "Anonymous Knight" when posted anonymously
        public final boolean anonymous;
        public final String body;
        public final long createdAt;

        Comment(String id, String authorName, boolean anonymous, String body, long createdAt) {
            this.id = id;
            this.authorName = authorName;
            this.anonymous = anonymous;
            this.body = body;
            this.createdAt = createdAt;
        }
    }

    public interface CommentsListener { void onComments(List<Comment> comments); }

    /** A post as stored, before it is viewed by a particular person. */
    private static final class Raw {
        String id, authorId, authorName, garage, body;
        User.Permit permit;
        Category category;
        long createdAt;
        List<String> voters = new ArrayList<>();
        int commentCount;
    }

    private static final long WEEK_MS = 7L * 24 * 60 * 60 * 1000;
    private static final int FEED_LIMIT = 100;
    private static final int LOAD_LIMIT = 200;

    private static volatile ForumRepository instance;

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private ListenerRegistration postsReg;
    private List<Raw> raw = new ArrayList<>();

    private ForumRepository() { }

    /** Told (on the main thread) when a write is refused or can't be saved, so the screen can say so. */
    public interface ErrorListener { void onError(String message); }

    private volatile ErrorListener errorListener;

    public void setErrorListener(ErrorListener l) { errorListener = l; }

    private void fail(Exception e) {
        android.util.Log.w("Forum", "Firestore write failed", e);
        ErrorListener l = errorListener;
        if (l == null) return;
        String msg = "Couldn’t save that. Check your connection and try again.";
        if (e instanceof com.google.firebase.firestore.FirebaseFirestoreException) {
            switch (((com.google.firebase.firestore.FirebaseFirestoreException) e).getCode()) {
                case PERMISSION_DENIED:
                    msg = "Not allowed: the Firestore rules aren’t published yet, or this isn’t a UCF account.";
                    break;
                case NOT_FOUND:
                    msg = "The Firestore database hasn’t been created yet.";
                    break;
                default:
                    break;
            }
        }
        l.onError(msg);
    }

    public static ForumRepository get(Context context) {
        if (instance == null) {
            synchronized (ForumRepository.class) {
                if (instance == null) instance = new ForumRepository();
            }
        }
        return instance;
    }

    /** The name a user is shown under: preferred name, else the start of their email. */
    public static String displayName(User u) {
        if (u.preferredName != null && !u.preferredName.trim().isEmpty()) return u.preferredName.trim();
        return ForumText.nameFromEmail(u.email);
    }

    // ---------- live connection ----------

    /** Run {@code r} whenever the forum changes. Also makes sure the live connection is open. */
    public void addListener(Runnable r) {
        listeners.add(r);
        ensureStarted();
    }

    public void removeListener(Runnable r) {
        listeners.remove(r);
    }

    private void ensureStarted() {
        if (postsReg != null || FirebaseAuth.getInstance().getCurrentUser() == null) return;
        postsReg = db.collection("posts")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(LOAD_LIMIT)
                .addSnapshotListener((snap, error) -> {
                    if (error != null || snap == null) return;
                    List<Raw> fresh = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        Raw r = parse(d);
                        if (r != null) fresh.add(r);
                    }
                    raw = fresh;
                    for (Runnable l : listeners) l.run();
                });
    }

    /** Closes the connection and forgets what was loaded (used on sign-out). */
    public void stop() {
        if (postsReg != null) {
            postsReg.remove();
            postsReg = null;
        }
        raw = new ArrayList<>();
    }

    private static Raw parse(DocumentSnapshot d) {
        String body = d.getString("body");
        String authorId = d.getString("authorId");
        Long created = d.getLong("createdAt");
        if (body == null || authorId == null || created == null) return null;

        Raw r = new Raw();
        r.id = d.getId();
        r.authorId = authorId;
        r.authorName = d.getString("authorName");
        r.permit = User.Permit.fromDb(d.getString("authorPermit"));
        r.category = Category.fromDb(d.getString("category"));
        r.garage = d.getString("garage");
        r.body = body;
        r.createdAt = created;
        Object voters = d.get("voters");
        if (voters instanceof List) {
            for (Object o : (List<?>) voters) if (o instanceof String) r.voters.add((String) o);
        }
        Long cc = d.getLong("commentCount");
        r.commentCount = cc == null ? 0 : cc.intValue();
        return r;
    }

    private static Post toPost(Raw r, String viewerId) {
        return new Post(r.id, r.authorId, r.authorName, r.permit, r.category, r.garage, r.body,
                r.createdAt, r.voters.size(), r.commentCount,
                r.voters.contains(viewerId), r.authorId.equals(viewerId));
    }

    // ---------- reading ----------

    public List<Post> feed(Filter filter, String viewerId) {
        ensureStarted();
        long now = System.currentTimeMillis();
        List<Post> out = new ArrayList<>();
        for (Raw r : raw) { // already newest first
            if (filter == Filter.TOP_WEEK && now - r.createdAt > WEEK_MS) continue;
            if (filter == Filter.REPORTS && r.category != Category.REPORT) continue;
            if (filter == Filter.TIPS && r.category != Category.TIP) continue;
            if (filter == Filter.QUESTIONS && r.category != Category.QUESTION) continue;
            out.add(toPost(r, viewerId));
        }
        if (filter == Filter.TOP_WEEK) {
            Collections.sort(out, (a, b) -> a.upvotes != b.upvotes
                    ? Integer.compare(b.upvotes, a.upvotes) : Long.compare(b.createdAt, a.createdAt));
        }
        return out.size() > FEED_LIMIT ? new ArrayList<>(out.subList(0, FEED_LIMIT)) : out;
    }

    /** Returns the post with its current counts, or null if it no longer exists. */
    public Post getPost(String postId, String viewerId) {
        for (Raw r : raw) if (r.id.equals(postId)) return toPost(r, viewerId);
        return null;
    }

    /** {posts written, upvotes received on those posts} for the profile page (latest 200 posts only). */
    public int[] statsFor(String userId) {
        ensureStarted();
        int posts = 0, upvotes = 0;
        for (Raw r : raw) {
            if (!r.authorId.equals(userId)) continue;
            posts++;
            upvotes += r.voters.size();
        }
        return new int[]{posts, upvotes};
    }

    // ---------- writing ----------

    /** Returns false (and posts nothing) if the text is empty/too long or a garage update has no garage. */
    public boolean addPost(User author, Category category, String garageCode, String body, boolean anonymous) {
        String clean = ForumText.cleanBody(body, ForumText.MAX_POST_LENGTH);
        if (clean == null) return false;
        if (category == Category.REPORT && (garageCode == null || garageCode.isEmpty())) return false;

        Map<String, Object> data = new HashMap<>();
        data.put("authorId", author.id);
        // An anonymous post never stores the author's name; authorId is kept so they can delete it.
        data.put("authorName", anonymous ? null : displayName(author));
        data.put("authorPermit", anonymous || author.permit == null ? null : author.permit.name());
        data.put("category", category.name());
        data.put("garage", garageCode == null || garageCode.isEmpty() ? null : garageCode);
        data.put("body", clean);
        data.put("createdAt", System.currentTimeMillis());
        data.put("voters", new ArrayList<String>());
        data.put("commentCount", 0L);
        db.collection("posts").add(data).addOnFailureListener(this::fail);
        return true;
    }

    /** Adds your upvote, or takes it back if you already upvoted. */
    public void toggleUpvote(String postId, String userId) {
        Post p = getPost(postId, userId);
        boolean has = p != null && p.upvotedByMe;
        db.collection("posts").document(postId).update("voters",
                has ? FieldValue.arrayRemove(userId) : FieldValue.arrayUnion(userId))
                .addOnFailureListener(this::fail);
    }

    /** Deletes the post if {@code userId} wrote it. */
    public boolean deletePost(String postId, String userId) {
        Post p = getPost(postId, userId);
        if (p == null || !p.mine) return false;
        db.collection("posts").document(postId).delete().addOnFailureListener(this::fail);
        return true;
    }

    /**
     * Removes everything this person posted and takes their upvotes back off other posts, then runs
     * {@code done} (also if something fails, so account deletion never gets stuck). Their comments
     * on other people's posts are left in place.
     */
    public void deleteAllBy(String userId, Runnable done) {
        db.collection("posts").whereEqualTo("authorId", userId).get().addOnCompleteListener(t1 -> {
            WriteBatch posts = db.batch();
            boolean any = false;
            if (t1.isSuccessful() && t1.getResult() != null) {
                for (DocumentSnapshot d : t1.getResult()) {
                    posts.delete(d.getReference());
                    any = true;
                }
            }
            Task<Void> first = any ? posts.commit() : Tasks.forResult(null);
            first.addOnCompleteListener(t2 ->
                    db.collection("posts").whereArrayContains("voters", userId).get().addOnCompleteListener(t3 -> {
                        WriteBatch votes = db.batch();
                        boolean anyVotes = false;
                        if (t3.isSuccessful() && t3.getResult() != null) {
                            for (DocumentSnapshot d : t3.getResult()) {
                                votes.update(d.getReference(), "voters", FieldValue.arrayRemove(userId));
                                anyVotes = true;
                            }
                        }
                        Task<Void> second = anyVotes ? votes.commit() : Tasks.forResult(null);
                        second.addOnCompleteListener(t4 -> done.run());
                    }));
        });
    }

    // ---------- comments ----------

    /** Live list of a post's comments, oldest first. Call remove() on the result when done. */
    public ListenerRegistration listenComments(String postId, CommentsListener listener) {
        return db.collection("posts").document(postId).collection("comments")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .addSnapshotListener((snap, error) -> {
                    if (error != null || snap == null) return;
                    List<Comment> out = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        String body = d.getString("body");
                        Long created = d.getLong("createdAt");
                        if (body == null || created == null) continue;
                        String name = d.getString("authorName");
                        out.add(new Comment(d.getId(), name == null ? "Anonymous Knight" : name,
                                name == null, body, created));
                    }
                    listener.onComments(out);
                });
    }

    /** Returns false (and adds nothing) if the comment is empty or too long. */
    public boolean addComment(String postId, User author, String body) {
        return addComment(postId, author, body, false);
    }

    /** Same, optionally anonymous: the name is never stored (authorId is, so you can still delete it). */
    public boolean addComment(String postId, User author, String body, boolean anonymous) {
        String clean = ForumText.cleanBody(body, ForumText.MAX_COMMENT_LENGTH);
        if (clean == null) return false;

        DocumentReference post = db.collection("posts").document(postId);
        DocumentReference comment = post.collection("comments").document();
        Map<String, Object> data = new HashMap<>();
        data.put("authorId", author.id);
        data.put("authorName", anonymous ? null : displayName(author));
        data.put("body", clean);
        data.put("createdAt", System.currentTimeMillis());

        WriteBatch batch = db.batch();
        batch.set(comment, data);
        batch.update(post, "commentCount", FieldValue.increment(1));
        batch.commit().addOnFailureListener(this::fail);
        return true;
    }
}
