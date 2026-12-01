package com.example.myapplication;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

/**
 * Screen 1: Landing (the app's launch screen, see AndroidManifest.xml).
 *
 * - Already signed in (saved from last time)? Says "Welcome back" and jumps to the map.
 *   This is what shows the data is persistent after closing and reopening the app.
 * - Otherwise shows the intro and a "Log in with UCF email" button that opens LoginActivity.
 *
 * Uses Salma's UserRepository for the saved session; doesn't change any of her code.
 */
public class LandingActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        User user = UserRepository.get(this).currentUser();
        if (user != null) {
            Toast.makeText(getApplicationContext(),
                    "Welcome back, " + ProfileActivity.displayName(user) + "!",
                    Toast.LENGTH_SHORT).show();
            Intent home = new Intent(this, MapHomeActivity.class);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(home);
            finish();
            return;
        }

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_landing);
        UiUtil.applySystemBarPadding(this);

        findViewById(R.id.btn_login).setOnClickListener(v -> {
            startActivity(new Intent(this, LoginActivity.class));
            // Close Landing so that after signing in, Back doesn't return here.
            finish();
        });
    }
}