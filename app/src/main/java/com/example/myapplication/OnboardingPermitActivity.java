package com.example.myapplication;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

/** Onboarding step 2 of 2: permit type. Finishing (or skipping) opens the map. */
public class OnboardingPermitActivity extends AppCompatActivity {

    private static final User.Permit[] PERMITS = {
            User.Permit.COMMUTER, User.Permit.RESIDENT, User.Permit.FACULTY, User.Permit.NONE
    };

    private final View[] options = new View[PERMITS.length];
    private final TextView[] checks = new TextView[PERMITS.length];
    private User.Permit selected = User.Permit.COMMUTER; // matches the design's default

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UserRepository users = UserRepository.get(this);
        User user = users.currentUser();
        if (user == null) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_onboarding_permit);
        UiUtil.applySystemBarPadding(this);

        options[0] = findViewById(R.id.option_commuter);
        options[1] = findViewById(R.id.option_resident);
        options[2] = findViewById(R.id.option_faculty);
        options[3] = findViewById(R.id.option_none);
        checks[0] = findViewById(R.id.check_commuter);
        checks[1] = findViewById(R.id.check_resident);
        checks[2] = findViewById(R.id.check_faculty);
        checks[3] = findViewById(R.id.check_none);

        for (int i = 0; i < PERMITS.length; i++) {
            final User.Permit p = PERMITS[i];
            options[i].setOnClickListener(v -> select(p));
        }
        select(selected);

        findViewById(R.id.btn_continue).setOnClickListener(v -> {
            users.setPermit(user.id, selected);
            goToMap();
        });
        findViewById(R.id.btn_skip).setOnClickListener(v -> goToMap());
    }

    private void select(User.Permit permit) {
        selected = permit;
        for (int i = 0; i < PERMITS.length; i++) {
            boolean on = PERMITS[i] == permit;
            options[i].setBackgroundResource(on ? R.drawable.bg_box_selected : R.drawable.bg_box);
            TextView c = checks[i];
            if (on) {
                c.setBackgroundResource(R.drawable.bg_pill);
                c.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.ucf_ink)));
                c.setText("✓");
            } else {
                c.setBackgroundResource(R.drawable.bg_pill_outline);
                c.setBackgroundTintList(null);
                c.setText("");
            }
        }
    }

    private void goToMap() {
        Intent i = new Intent(this, MapHomeActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }
}
