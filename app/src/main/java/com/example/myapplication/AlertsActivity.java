package com.example.myapplication;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.List;

/** Alerts tab: follow garages, choose what to be told about, and see the latest alert. */
public class AlertsActivity extends AppCompatActivity {

    private AlertPrefs prefs;
    private TextView bannerTitle, bannerDetail;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        User user = UserRepository.get(this).currentUser();
        if (user == null) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        prefs = AlertPrefs.forUser(this, user.id);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_alerts);
        UiUtil.applySystemBarPadding(this);
        BottomNav.setUp(this, BottomNav.Tab.ALERTS);

        bannerTitle = findViewById(R.id.banner_title);
        bannerDetail = findViewById(R.id.banner_detail);

        View settings = findViewById(R.id.btn_settings);
        settings.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(this, settings);
            menu.getMenu().add("Clear alert history");
            menu.setOnMenuItemClickListener(item -> {
                prefs.clearLog();
                bindBanner();
                Toast.makeText(this, "Alert history cleared", Toast.LENGTH_SHORT).show();
                return true;
            });
            menu.show();
        });

        buildFollowedList();
        bindTrigger(R.id.switch_capacity, AlertRules.Trigger.CAPACITY);
        bindTrigger(R.id.switch_fill_soon, AlertRules.Trigger.FILL_SOON);
        bindTrigger(R.id.switch_closes, AlertRules.Trigger.CLOSES);
        bindTrigger(R.id.switch_reopens, AlertRules.Trigger.REOPENS);
        bindTrigger(R.id.switch_empties, AlertRules.Trigger.EMPTIES);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs != null) bindBanner();
    }

    private void bindBanner() {
        AlertPrefs.Entry latest = prefs.latest();
        if (latest == null) {
            bannerTitle.setText("No alerts yet");
            bannerDetail.setText("Follow a garage below and we’ll tell you when it changes.");
        } else {
            bannerTitle.setText(latest.title);
            bannerDetail.setText(latest.detail + " · "
                    + ForumText.ago(System.currentTimeMillis(), latest.time));
        }
    }

    private void buildFollowedList() {
        LinearLayout list = findViewById(R.id.list_followed);
        List<ParkingSpot> spots = ParkingData.all();
        GarageApi.applyTo(spots); // fill in the most recent live counts, if any

        boolean first = true;
        for (ParkingSpot s : spots) {
            if (!s.isGarage()) continue;
            if (!first) list.addView(divider());
            first = false;

            View row = LayoutInflater.from(this).inflate(R.layout.item_followed_garage, list, false);
            GarageStatus status = GarageStatus.of(this, s);

            TextView letter = row.findViewById(R.id.garage_letter);
            letter.setText(s.code.substring(0, 1));
            letter.setTextColor(status.strong);
            letter.setBackgroundTintList(ColorStateList.valueOf(status.soft));

            ((TextView) row.findViewById(R.id.garage_name)).setText(s.name);
            ((TextView) row.findViewById(R.id.garage_caption)).setText(
                    s.permitLabel + " · " + (status.hasCount ? s.percentFull + "% full" : status.label));

            MaterialSwitch sw = row.findViewById(R.id.garage_switch);
            sw.setChecked(prefs.isFollowing(s.code));
            sw.setOnCheckedChangeListener((b, on) -> prefs.setFollowing(s.code, on));
            row.setOnClickListener(v -> sw.toggle());

            list.addView(row);
        }
    }

    private void bindTrigger(int switchId, AlertRules.Trigger trigger) {
        MaterialSwitch sw = findViewById(switchId);
        sw.setChecked(prefs.isEnabled(trigger));
        sw.setOnCheckedChangeListener((b, on) -> prefs.setEnabled(trigger, on));
    }

    private View divider() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        v.setBackgroundColor(getColor(R.color.ucf_line));
        return v;
    }
}
