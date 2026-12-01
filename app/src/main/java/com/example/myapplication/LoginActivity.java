package com.example.myapplication;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * First screen of the app. Signs in an existing user or creates a new account (local database).
 * If someone is already signed in, goes straight to the map.
 */
public class LoginActivity extends AppCompatActivity {

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private UserRepository users;
    private boolean createMode = false;
    private boolean busy = false;

    private TextView title, subtitle, error, submit, toggle, confirmLabel;
    private EditText email, password, confirm;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        users = UserRepository.get(this);

        if (users.currentUser() != null) { // already signed in
            goToMap();
            return;
        }

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_login);
        UiUtil.applySystemBarPadding(this);

        title = findViewById(R.id.tv_title);
        subtitle = findViewById(R.id.tv_subtitle);
        error = findViewById(R.id.tv_error);
        submit = findViewById(R.id.btn_sign_in);
        toggle = findViewById(R.id.btn_toggle_mode);
        confirmLabel = findViewById(R.id.label_confirm);
        email = findViewById(R.id.input_email);
        password = findViewById(R.id.input_password);
        confirm = findViewById(R.id.input_confirm);

        submit.setOnClickListener(v -> submit());
        toggle.setOnClickListener(v -> setMode(!createMode));
        setMode(false);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
    }

    private void setMode(boolean create) {
        createMode = create;
        showError(null);
        title.setText(create ? "Create your account" : "Sign in to your account");
        subtitle.setText(create
                ? "Use your UCF email. Passwords need at least " + AuthValidator.MIN_PASSWORD_LENGTH + " characters."
                : "Use your UCF email credentials to access your parking profile.");
        submit.setText(create ? "Create Account" : "Sign In");
        toggle.setText(create ? "Already have an account? Sign in" : "New here? Create an account");
        int vis = create ? android.view.View.VISIBLE : android.view.View.GONE;
        confirmLabel.setVisibility(vis);
        confirm.setVisibility(vis);
        confirm.setText("");
    }

    private void submit() {
        if (busy) return;
        final String e = email.getText().toString();
        final String p = password.getText().toString();

        if (!AuthValidator.isValidUcfEmail(e)) {
            showError("Enter a valid UCF email (ending in @ucf.edu or @knights.ucf.edu).");
            return;
        }
        if (p.isEmpty()) {
            showError("Enter your password.");
            return;
        }
        if (createMode) {
            if (!AuthValidator.isStrongEnoughPassword(p)) {
                showError("Password must be at least " + AuthValidator.MIN_PASSWORD_LENGTH + " characters.");
                return;
            }
            if (!p.equals(confirm.getText().toString())) {
                showError("Passwords don't match.");
                return;
            }
        }

        showError(null);
        setBusy(true);
        final boolean creating = createMode;

        // Password hashing is slow on purpose, so keep it off the UI thread.
        worker.execute(() -> {
            String problem = null;
            boolean ok = false;
            if (creating) {
                UserRepository.RegisterResult r = users.register(e, p);
                switch (r) {
                    case OK:
                        ok = users.login(e, p) != null;
                        if (!ok) problem = "Account created, but sign-in failed. Try signing in.";
                        break;
                    case EMAIL_TAKEN:
                        problem = "An account with that email already exists. Try signing in.";
                        break;
                    case INVALID_EMAIL:
                        problem = "Enter a valid UCF email.";
                        break;
                    default:
                        problem = "Password must be at least " + AuthValidator.MIN_PASSWORD_LENGTH + " characters.";
                }
            } else {
                ok = users.login(e, p) != null;
                if (!ok) problem = "Incorrect email or password.";
            }

            final boolean success = ok;
            final String msg = problem;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                setBusy(false);
                if (!success) {
                    showError(msg);
                } else if (creating) {
                    startActivity(new Intent(this, OnboardingNameActivity.class));
                    finish();
                } else {
                    goToMap();
                }
            });
        });
    }

    private void setBusy(boolean b) {
        busy = b;
        submit.setAlpha(b ? 0.5f : 1f);
        toggle.setEnabled(!b);
    }

    private void showError(String message) {
        if (message == null) {
            error.setVisibility(android.view.View.GONE);
        } else {
            error.setText(message);
            error.setVisibility(android.view.View.VISIBLE);
        }
    }

    private void goToMap() {
        startActivity(new Intent(this, MapHomeActivity.class));
        finish();
    }
}
