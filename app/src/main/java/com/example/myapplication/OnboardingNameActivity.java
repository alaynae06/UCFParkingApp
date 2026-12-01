package com.example.myapplication;

import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

/** Onboarding step 1 of 2: preferred name. */
public class OnboardingNameActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UserRepository users = UserRepository.get(this);
        User user = users.currentUser();
        if (user == null) { // signed out somehow: back to the start
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_onboarding_name);
        UiUtil.applySystemBarPadding(this);

        EditText input = findViewById(R.id.input_name);
        findViewById(R.id.btn_continue).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                input.setError("Enter a name, or tap \"I’ll do this later\"");
                return;
            }
            users.setPreferredName(user.id, name);
            next();
        });
        findViewById(R.id.btn_skip).setOnClickListener(v -> next());
    }

    private void next() {
        startActivity(new Intent(this, OnboardingPermitActivity.class));
        finish();
    }
}
