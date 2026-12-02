package com.example.myapplication;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Profile screen.
 *
 * Reads and updates the signed-in user through UserRepository (Firebase):
 *   - shows name, email, permit, member-since and last sign-in
 *   - "Edit" name -> dialog with validation, Snackbar with Undo
 *   - "Change" permit -> single-choice dialog, Snackbar confirmation
 *   - "Log out" / "Delete account" -> confirmation dialogs, then back to Landing
 *
 * Rotation: if a dialog is open (and what was typed in it) is saved in onSaveInstanceState
 * and the dialog is reopened after the screen rotates.
 */
public class ProfileActivity extends AppCompatActivity {

    // Which dialog is open, so it can be reopened after rotation.
    private static final String STATE_DIALOG = "open_dialog";
    private static final String STATE_NAME_DRAFT = "name_draft";
    private static final String STATE_PERMIT_CHOICE = "permit_choice";
    private static final int DIALOG_NONE = 0, DIALOG_NAME = 1, DIALOG_PERMIT = 2,
            DIALOG_LOGOUT = 3, DIALOG_DELETE = 4;

    // Name rules: letters (any language), spaces, apostrophes, periods, hyphens; max 30.
    private static final Pattern NAME_PATTERN = Pattern.compile("^[\\p{L} .'-]+$");
    private static final int NAME_MAX = 30;

    // Permit choices, in the order shown in the dialog.
    private static final User.Permit[] PERMITS = {
            User.Permit.COMMUTER, User.Permit.RESIDENT, User.Permit.FACULTY, User.Permit.NONE};

    private UserRepository users;
    private User user;

    private AlertDialog activeDialog;
    private int openDialog = DIALOG_NONE;
    private EditText nameDraftInput;      // the text box inside the name dialog (while open)
    private int permitChoice = -1;        // highlighted choice inside the permit dialog (while open)

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        users = UserRepository.get(this);
        user = users.currentUser();
        if (user == null) {       // signed out somehow: back to the start
            goToLanding();
            return;
        }

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_profile);
        UiUtil.applySystemBarPadding(this);

        showUser();

        findViewById(R.id.row_name).setOnClickListener(v -> showNameDialog(null));
        findViewById(R.id.row_permit).setOnClickListener(v -> showPermitDialog(indexOf(user.permit)));
        findViewById(R.id.btn_logout).setOnClickListener(v -> confirmLogout());
        findViewById(R.id.btn_delete_account).setOnClickListener(v -> confirmDelete());
        setUpBottomNav();

        // Reopen whichever dialog was open before the screen rotated.
        if (savedInstanceState != null) {
            switch (savedInstanceState.getInt(STATE_DIALOG, DIALOG_NONE)) {
                case DIALOG_NAME:
                    showNameDialog(savedInstanceState.getString(STATE_NAME_DRAFT));
                    break;
                case DIALOG_PERMIT:
                    showPermitDialog(savedInstanceState.getInt(STATE_PERMIT_CHOICE, -1));
                    break;
                case DIALOG_LOGOUT:
                    confirmLogout();
                    break;
                case DIALOG_DELETE:
                    confirmDelete();
                    break;
                default:
                    break;
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_DIALOG, openDialog);
        if (openDialog == DIALOG_NAME && nameDraftInput != null) {
            outState.putString(STATE_NAME_DRAFT, nameDraftInput.getText().toString());
        }
        outState.putInt(STATE_PERMIT_CHOICE, permitChoice);
    }

    @Override
    protected void onDestroy() {
        // Close any open dialog so it doesn't leak when the screen rotates.
        if (activeDialog != null) {
            activeDialog.setOnDismissListener(null);
            activeDialog.dismiss();
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------------
    // Showing the saved data
    // ------------------------------------------------------------------

    private void showUser() {
        ((TextView) findViewById(R.id.txt_initials)).setText(initials(user));
        ((TextView) findViewById(R.id.txt_display_name)).setText(displayName(user));
        ((TextView) findViewById(R.id.txt_email)).setText(user.email);
        ((TextView) findViewById(R.id.txt_member_since)).setText(
                "Member since " + new SimpleDateFormat("MMM yyyy", Locale.US).format(new Date(user.createdAt)));

        TextView nameValue = findViewById(R.id.txt_name_value);
        nameValue.setText(user.preferredName != null ? user.preferredName : "Not set");

        ((TextView) findViewById(R.id.txt_permit_value)).setText(permitLabel(user.permit));
        findViewById(R.id.icon_permit).setBackgroundTintList(
                ColorStateList.valueOf(getColor(permitColor(user.permit))));

        TextView lastLogin = findViewById(R.id.txt_last_login);
        lastLogin.setText(user.lastLoginAt > 0
                ? DateUtils.getRelativeTimeSpanString(user.lastLoginAt).toString()
                : "Never");
    }

    /** Re-reads the user from the database (after a change) and refreshes the screen. */
    private void reload() {
        user = users.currentUser();
        if (user == null) {
            goToLanding();
            return;
        }
        showUser();
    }

    // ------------------------------------------------------------------
    // Edit name
    // ------------------------------------------------------------------

    /** @param draft text to put in the box (after rotation), or null to start from the saved name */
    private void showNameDialog(String draft) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME
                | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setSingleLine(true);
        input.setHint("e.g. Alex");
        String start = draft != null ? draft : (user.preferredName != null ? user.preferredName : "");
        input.setText(start);
        input.setSelection(input.length());

        // Give the text box some side padding inside the dialog.
        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Preferred name")
                .setMessage("This is how the app greets you.")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null)   // click handled below so we can keep it open on errors
                .create();

        // Replace the Save button's click so an invalid name shows an error instead of closing.
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    if (saveName(input)) dialog.dismiss();
                }));
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE && saveName(input)) {
                dialog.dismiss();
                return true;
            }
            return false;
        });

        nameDraftInput = input;
        track(dialog, DIALOG_NAME);
        dialog.show();
        input.requestFocus();
    }

    /** Validates and saves the name. Returns true if it was saved. */
    private boolean saveName(EditText input) {
        String name = input.getText().toString().trim().replaceAll("\\s+", " ");

        String error = nameError(name);
        if (error != null) {
            input.setError(error);
            return false;
        }

        String oldName = user.preferredName;
        users.setPreferredName(name);
        reload();

        Snackbar.make(findViewById(android.R.id.content), "Name updated to " + name, Snackbar.LENGTH_LONG)
                .setAction("Undo", v -> {
                    users.setPreferredName(oldName);
                    reload();
                })
                .show();
        return true;
    }

    /** Returns an error message, or null if the name is OK. */
    static String nameError(String name) {
        if (name.isEmpty()) return "Enter a name";
        if (name.length() > NAME_MAX) return "Keep it under " + NAME_MAX + " characters";
        if (!NAME_PATTERN.matcher(name).matches()) return "Use letters, spaces, hyphens or apostrophes only";
        return null;
    }

    // ------------------------------------------------------------------
    // Change permit
    // ------------------------------------------------------------------

    /** @param preselected index into PERMITS to highlight, or -1 for none */
    private void showPermitDialog(int preselected) {
        permitChoice = preselected;
        String[] labels = new String[PERMITS.length];
        for (int i = 0; i < PERMITS.length; i++) labels[i] = permitLabel(PERMITS[i]);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Parking permit")
                .setSingleChoiceItems(labels, preselected, (d, which) -> permitChoice = which)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, which) -> savePermit())
                .create();
        track(dialog, DIALOG_PERMIT);
        dialog.show();
    }

    private void savePermit() {
        if (permitChoice < 0) {
            Toast.makeText(this, "No permit selected, nothing changed", Toast.LENGTH_SHORT).show();
            return;
        }
        User.Permit chosen = PERMITS[permitChoice];
        if (chosen == user.permit) {
            return;   // same as before
        }
        users.setPermit(chosen);
        reload();
        Snackbar.make(findViewById(android.R.id.content),
                "Permit set to " + permitLabel(chosen), Snackbar.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------
    // Log out / delete account
    // ------------------------------------------------------------------

    private void confirmLogout() {
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Log out?")
                .setMessage("You'll need your UCF email and password to sign back in. "
                        + "Your name and permit stay saved to your account.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Log out", (d, which) -> {
                    users.logout();
                    Toast.makeText(getApplicationContext(), "Signed out", Toast.LENGTH_SHORT).show();
                    goToLanding();
                })
                .create();
        track(dialog, DIALOG_LOGOUT);
        dialog.show();
    }

    private void confirmDelete() {
        // Firebase only deletes an account that has signed in recently, so ask for the password again.
        final EditText password = new EditText(this);
        password.setHint("Enter your password to confirm");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(password);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Delete account?")
                .setMessage("This permanently removes " + user.email
                        + ", your forum posts and your saved name and permit. This can't be undone.")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, which) -> deleteAccount(password.getText().toString()))
                .create();
        track(dialog, DIALOG_DELETE);
        dialog.show();
    }

    private void deleteAccount(String pw) {
        final String id = user.id;
        final android.content.Context app = getApplicationContext();
        users.verifyPassword(pw, ok -> {
            if (!ok) {
                Toast.makeText(app, "Wrong password. Nothing was deleted.", Toast.LENGTH_LONG).show();
                return;
            }
            // remove what this person shared while they can still be identified
            ReportStore.clearAll(app);
            ForumRepository.get(app).deleteAllBy(id, () -> {
                AlertPrefs.forUser(app, id).clearAll();
                users.deleteAccount(deleted -> {
                    if (deleted) {
                        Toast.makeText(app, "Account deleted", Toast.LENGTH_SHORT).show();
                        goToLanding();
                    } else {
                        Toast.makeText(app, "Couldn't delete the account. Check your connection and try again.",
                                Toast.LENGTH_LONG).show();
                    }
                });
            });
        });
    }

    // ------------------------------------------------------------------
    // Navigation
    // ------------------------------------------------------------------

    private void setUpBottomNav() {
        findViewById(R.id.nav_map).setOnClickListener(v -> {
            Intent map = new Intent(this, MapHomeActivity.class);
            map.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(map);
            finish();
        });
        findViewById(R.id.nav_forum).setOnClickListener(v -> {
            startActivity(new Intent(this, ForumActivity.class));
            finish();
        });
        findViewById(R.id.nav_alerts).setOnClickListener(v -> {
            startActivity(new Intent(this, AlertsActivity.class));
            finish();
        });
        // nav_profile: already here
    }

    private void goToLanding() {
        Intent landing = new Intent(this, LandingActivity.class);
        landing.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(landing);
        finish();
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** Remembers which dialog is open (for rotation) and forgets it when it closes. */
    private void track(AlertDialog dialog, int type) {
        activeDialog = dialog;
        openDialog = type;
        dialog.setOnDismissListener(d -> {
            activeDialog = null;
            openDialog = DIALOG_NONE;
            nameDraftInput = null;
        });
    }

    /** Preferred name, or the part of the email before "@". Also used by LandingActivity. */
    static String displayName(User u) {
        if (u.preferredName != null && !u.preferredName.isEmpty()) return u.preferredName;
        int at = u.email.indexOf('@');
        return at > 0 ? u.email.substring(0, at) : u.email;
    }

    /** "Alex Kim" -> "AK", "Alex" -> "AL". */
    static String initials(User u) {
        String name = displayName(u).trim();
        String[] parts = name.split("\\s+");
        if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            return ("" + parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase(Locale.US);
        }
        return name.substring(0, Math.min(2, name.length())).toUpperCase(Locale.US);
    }

    private static int indexOf(User.Permit permit) {
        for (int i = 0; i < PERMITS.length; i++) {
            if (PERMITS[i] == permit) return i;
        }
        return -1;
    }

    static String permitLabel(User.Permit permit) {
        if (permit == null) return "Not set";
        switch (permit) {
            case COMMUTER: return "Commuter";
            case RESIDENT: return "Resident";
            case FACULTY:  return "Faculty & Staff";
            case NONE:     return "No permit yet";
            default:       return "Not set";
        }
    }

    /** Same colors as the onboarding permit screen. */
    private static int permitColor(User.Permit permit) {
        if (permit == null) return R.color.ucf_grey;
        switch (permit) {
            case COMMUTER: return R.color.ucf_ink;
            case RESIDENT: return R.color.ucf_grey;
            case FACULTY:
            case NONE:     return R.color.ucf_gold;
            default:       return R.color.ucf_grey;
        }
    }
}