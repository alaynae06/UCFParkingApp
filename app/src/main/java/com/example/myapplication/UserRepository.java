package com.example.myapplication;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;

/**
 * Accounts, backed by Firebase Authentication (email + password) and a Firestore profile document
 * (users/{uid}: displayName, permit, createdAt).
 *
 * Reads are instant: currentUser() combines the signed-in Firebase user with a small on-device copy of
 * the profile. Anything that talks to the server (register, login, change password, delete) is
 * asynchronous and reports back on the main thread through a Callback.
 */
public final class UserRepository {

    public interface Callback<T> { void done(T result); }

    public enum RegisterResult { OK, INVALID_EMAIL, WEAK_PASSWORD, EMAIL_TAKEN, NETWORK_ERROR }
    public enum LoginResult { OK, INVALID_EMAIL, BAD_CREDENTIALS, NETWORK_ERROR }
    public enum ChangePasswordResult { OK, WRONG_PASSWORD, WEAK_PASSWORD, NETWORK_ERROR }

    private static final String PROFILE_PREFS = "profile_cache";

    private static volatile UserRepository instance;

    private final Context app;
    private final FirebaseAuth auth;
    private final FirebaseFirestore db;
    private final SharedPreferences cache;

    private UserRepository(Context context) {
        app = context.getApplicationContext();
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        cache = app.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE);
    }

    public static UserRepository get(Context context) {
        if (instance == null) {
            synchronized (UserRepository.class) {
                if (instance == null) instance = new UserRepository(context);
            }
        }
        return instance;
    }

    // ---------- who is signed in ----------

    /** The signed-in user, or null if signed out. Instant; no network. */
    public User currentUser() {
        FirebaseUser u = auth.getCurrentUser();
        if (u == null) return null;
        String uid = u.getUid();
        long created = cache.getLong("created_" + uid,
                u.getMetadata() != null ? u.getMetadata().getCreationTimestamp() : 0);
        long lastLogin = u.getMetadata() != null ? u.getMetadata().getLastSignInTimestamp() : 0;
        return new User(uid, u.getEmail() == null ? "" : u.getEmail(),
                cache.getString("name_" + uid, null),
                User.Permit.fromDb(cache.getString("permit_" + uid, null)),
                created, lastLogin);
    }

    // ---------- sign up / sign in / sign out ----------

    /** Creates an account and signs the user in. */
    public void register(String email, String password, Callback<RegisterResult> cb) {
        if (!AuthValidator.isValidUcfEmail(email)) { cb.done(RegisterResult.INVALID_EMAIL); return; }
        if (!AuthValidator.isStrongEnoughPassword(password)) { cb.done(RegisterResult.WEAK_PASSWORD); return; }

        auth.createUserWithEmailAndPassword(AuthValidator.normalizeEmail(email), password)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful() && auth.getCurrentUser() != null) {
                        String uid = auth.getCurrentUser().getUid();
                        long now = System.currentTimeMillis();
                        Map<String, Object> doc = new HashMap<>();
                        doc.put("createdAt", now);
                        db.collection("users").document(uid).set(doc, SetOptions.merge());
                        cache.edit().putLong("created_" + uid, now).apply();
                        cb.done(RegisterResult.OK);
                    } else {
                        Exception e = task.getException();
                        if (e instanceof FirebaseAuthUserCollisionException) cb.done(RegisterResult.EMAIL_TAKEN);
                        else if (e instanceof FirebaseAuthWeakPasswordException) cb.done(RegisterResult.WEAK_PASSWORD);
                        else if (e instanceof FirebaseNetworkException) cb.done(RegisterResult.NETWORK_ERROR);
                        else cb.done(RegisterResult.INVALID_EMAIL);
                    }
                });
    }

    /** Signs in. A wrong password and an unknown email both report BAD_CREDENTIALS. */
    public void login(String email, String password, Callback<LoginResult> cb) {
        if (!AuthValidator.isValidUcfEmail(email)) { cb.done(LoginResult.INVALID_EMAIL); return; }
        if (password == null || password.isEmpty()) { cb.done(LoginResult.BAD_CREDENTIALS); return; }

        auth.signInWithEmailAndPassword(AuthValidator.normalizeEmail(email), password)
                .addOnCompleteListener(task -> {
                    if (!task.isSuccessful() || auth.getCurrentUser() == null) {
                        cb.done(task.getException() instanceof FirebaseNetworkException
                                ? LoginResult.NETWORK_ERROR : LoginResult.BAD_CREDENTIALS);
                        return;
                    }
                    // Bring this person's name and permit onto the phone, then continue.
                    final String uid = auth.getCurrentUser().getUid();
                    db.collection("users").document(uid).get().addOnCompleteListener(t2 -> {
                        if (t2.isSuccessful() && t2.getResult() != null) cacheProfile(uid, t2.getResult());
                        cb.done(LoginResult.OK); // signed in even if the profile couldn't be fetched
                    });
                });
    }

    public void logout() {
        ReportStore.stop();
        ForumRepository.get(app).stop();
        auth.signOut();
    }

    // ---------- profile ----------

    /** Onboarding step 1 / Edit profile. Empty clears the name. */
    public void setPreferredName(String name) {
        FirebaseUser u = auth.getCurrentUser();
        if (u == null) return;
        String trimmed = name == null ? null : name.trim();
        if (trimmed != null && trimmed.isEmpty()) trimmed = null;

        SharedPreferences.Editor e = cache.edit();
        if (trimmed == null) e.remove("name_" + u.getUid()); else e.putString("name_" + u.getUid(), trimmed);
        e.apply();

        Map<String, Object> doc = new HashMap<>();
        doc.put("displayName", trimmed);
        db.collection("users").document(u.getUid()).set(doc, SetOptions.merge());
    }

    /** Onboarding step 2 / Edit profile. */
    public void setPermit(User.Permit permit) {
        FirebaseUser u = auth.getCurrentUser();
        if (u == null) return;

        SharedPreferences.Editor e = cache.edit();
        if (permit == null) e.remove("permit_" + u.getUid()); else e.putString("permit_" + u.getUid(), permit.name());
        e.apply();

        Map<String, Object> doc = new HashMap<>();
        doc.put("permit", permit == null ? null : permit.name());
        db.collection("users").document(u.getUid()).set(doc, SetOptions.merge());
    }

    private void cacheProfile(String uid, DocumentSnapshot doc) {
        SharedPreferences.Editor e = cache.edit();
        String name = doc.getString("displayName");
        String permit = doc.getString("permit");
        Long created = doc.getLong("createdAt");
        if (name == null) e.remove("name_" + uid); else e.putString("name_" + uid, name);
        if (permit == null) e.remove("permit_" + uid); else e.putString("permit_" + uid, permit);
        if (created != null) e.putLong("created_" + uid, created);
        e.apply();
    }

    // ---------- password and account deletion ----------

    /** True if {@code password} is the current password (used to confirm risky actions). */
    public void verifyPassword(String password, Callback<Boolean> cb) {
        FirebaseUser u = auth.getCurrentUser();
        if (u == null || u.getEmail() == null || password == null || password.isEmpty()) {
            cb.done(false);
            return;
        }
        u.reauthenticate(EmailAuthProvider.getCredential(u.getEmail(), password))
                .addOnCompleteListener(task -> cb.done(task.isSuccessful()));
    }

    public void changePassword(String current, String next, Callback<ChangePasswordResult> cb) {
        FirebaseUser u = auth.getCurrentUser();
        if (!AuthValidator.isStrongEnoughPassword(next)) { cb.done(ChangePasswordResult.WEAK_PASSWORD); return; }
        if (u == null || u.getEmail() == null || current == null || current.isEmpty()) {
            cb.done(ChangePasswordResult.WRONG_PASSWORD);
            return;
        }
        u.reauthenticate(EmailAuthProvider.getCredential(u.getEmail(), current)).addOnCompleteListener(t1 -> {
            if (!t1.isSuccessful()) {
                cb.done(t1.getException() instanceof FirebaseNetworkException
                        ? ChangePasswordResult.NETWORK_ERROR : ChangePasswordResult.WRONG_PASSWORD);
                return;
            }
            u.updatePassword(next).addOnCompleteListener(t2 -> {
                if (t2.isSuccessful()) cb.done(ChangePasswordResult.OK);
                else if (t2.getException() instanceof FirebaseAuthWeakPasswordException) cb.done(ChangePasswordResult.WEAK_PASSWORD);
                else cb.done(ChangePasswordResult.NETWORK_ERROR);
            });
        });
    }

    /**
     * Deletes the profile document and the sign-in account. Call verifyPassword() first (Firebase only
     * allows deleting an account that has signed in recently), and remove the person's forum content
     * before this, while they can still be identified.
     */
    public void deleteAccount(Callback<Boolean> cb) {
        FirebaseUser u = auth.getCurrentUser();
        if (u == null) { cb.done(false); return; }
        final String uid = u.getUid();
        db.collection("users").document(uid).delete();
        u.delete().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                cache.edit().remove("name_" + uid).remove("permit_" + uid).remove("created_" + uid).apply();
                ReportStore.stop();
                ForumRepository.get(app).stop();
            }
            cb.done(task.isSuccessful());
        });
    }
}
