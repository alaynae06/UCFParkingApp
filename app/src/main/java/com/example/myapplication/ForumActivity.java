package com.example.myapplication;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.List;

/** Forum tab: a feed of tips, garage updates and questions with upvotes and comments. */
public class ForumActivity extends AppCompatActivity {

    private static final ForumRepository.Filter[] FILTERS = {
            ForumRepository.Filter.LATEST, ForumRepository.Filter.TOP_WEEK,
            ForumRepository.Filter.REPORTS, ForumRepository.Filter.TIPS
    };

    private ForumRepository forum;
    private User user;
    private ForumRepository.Filter filter = ForumRepository.Filter.LATEST;

    private LinearLayout feed;
    private TextView empty;
    private final TextView[] chips = new TextView[FILTERS.length];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        user = UserRepository.get(this).currentUser();
        if (user == null) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        forum = ForumRepository.get(this);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_forum);
        UiUtil.applySystemBarPadding(this);
        BottomNav.setUp(this, BottomNav.Tab.FORUM);

        feed = findViewById(R.id.feed);
        empty = findViewById(R.id.txt_empty);

        ((TextView) findViewById(R.id.composer_avatar))
                .setText(ForumText.initials(ForumRepository.displayName(user)));
        findViewById(R.id.composer).setOnClickListener(v -> showNewPost());
        findViewById(R.id.btn_new_post).setOnClickListener(v -> showNewPost());
        findViewById(R.id.btn_search).setOnClickListener(v ->
                Toast.makeText(this, "Search coming soon", Toast.LENGTH_SHORT).show());

        chips[0] = findViewById(R.id.chip_latest);
        chips[1] = findViewById(R.id.chip_top);
        chips[2] = findViewById(R.id.chip_reports);
        chips[3] = findViewById(R.id.chip_tips);
        for (int i = 0; i < chips.length; i++) {
            final ForumRepository.Filter f = FILTERS[i];
            chips[i].setOnClickListener(v -> setFilter(f));
        }
        setFilter(filter);
    }

    private void setFilter(ForumRepository.Filter f) {
        filter = f;
        for (int i = 0; i < chips.length; i++) styleChip(chips[i], FILTERS[i] == f);
        load();
    }

    private void load() {
        List<ForumRepository.Post> posts = forum.feed(filter, user.id);
        feed.removeAllViews();
        for (ForumRepository.Post p : posts) feed.addView(bindPost(p));

        empty.setVisibility(posts.isEmpty() ? View.VISIBLE : View.GONE);
        switch (filter) {
            case REPORTS: empty.setText("No garage updates yet. Share what you see."); break;
            case TIPS: empty.setText("No tips yet. Be the first to share one."); break;
            case TOP_WEEK: empty.setText("No posts this week yet."); break;
            default: empty.setText("No posts yet. Be the first to share a tip.");
        }
    }

    // ---------- feed rows ----------

    private View bindPost(ForumRepository.Post p) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_post, feed, false);

        TextView avatar = row.findViewById(R.id.post_avatar);
        TextView name = row.findViewById(R.id.post_name);
        TextView meta = row.findViewById(R.id.post_meta);
        TextView tag = row.findViewById(R.id.post_tag);

        if (p.isAnonymous()) {
            avatar.setText("?");
            avatar.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.ucf_grey)));
            name.setText("Anonymous Knight");
            meta.setText(ForumText.ago(System.currentTimeMillis(), p.createdAt));
        } else {
            avatar.setText(ForumText.initials(p.authorName));
            avatar.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.ucf_ink)));
            name.setText(p.authorName);
            String permit = p.authorPermit == null || p.authorPermit == User.Permit.NONE
                    ? "" : capitalize(p.authorPermit.name()) + " · ";
            meta.setText(permit + ForumText.ago(System.currentTimeMillis(), p.createdAt));
        }

        int strong, soft;
        String tagText;
        String garage = p.garage == null ? null : "Garage " + p.garage;
        switch (p.category) {
            case REPORT:
                tagText = garage == null ? "Garage update" : garage;
                strong = R.color.ucf_red; soft = R.color.ucf_red_soft;
                break;
            case QUESTION:
                tagText = garage == null ? "Question" : "Question · " + garage;
                strong = R.color.ucf_orange; soft = R.color.ucf_orange_soft;
                break;
            default:
                tagText = garage == null ? "Tip" : "Tip · " + garage;
                strong = R.color.ucf_green; soft = R.color.ucf_green_soft;
        }
        tag.setText(tagText);
        tag.setTextColor(getColor(strong));
        tag.setBackgroundTintList(ColorStateList.valueOf(getColor(soft)));

        ((TextView) row.findViewById(R.id.post_body)).setText(p.body);
        bindCounts(row, p);

        row.findViewById(R.id.btn_upvote).setOnClickListener(v -> {
            forum.toggleUpvote(p.id, user.id);
            ForumRepository.Post fresh = forum.getPost(p.id, user.id);
            if (fresh == null) load(); else bindCounts(row, fresh);
        });
        row.findViewById(R.id.btn_comments).setOnClickListener(v -> showComments(p.id, row));

        ImageView more = row.findViewById(R.id.btn_more);
        if (p.mine) {
            more.setOnClickListener(v -> {
                PopupMenu menu = new PopupMenu(this, more);
                menu.getMenu().add("Delete post");
                menu.setOnMenuItemClickListener(item -> {
                    confirmDelete(p.id);
                    return true;
                });
                menu.show();
            });
        } else {
            more.setVisibility(View.INVISIBLE);
        }
        return row;
    }

    /** Vote and comment counts; also called after a vote or after the comments sheet closes. */
    private void bindCounts(View row, ForumRepository.Post p) {
        TextView up = row.findViewById(R.id.txt_upvotes);
        ImageView icon = row.findViewById(R.id.icon_upvote);
        up.setText(String.valueOf(p.upvotes));
        int c = getColor(p.upvotedByMe ? R.color.ucf_ink : R.color.ucf_ink_2);
        up.setTextColor(c);
        up.setTypeface(null, p.upvotedByMe ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        icon.setImageTintList(ColorStateList.valueOf(c));
        ((TextView) row.findViewById(R.id.txt_comments)).setText(String.valueOf(p.comments));
    }

    private void confirmDelete(long postId) {
        new AlertDialog.Builder(this)
                .setTitle("Delete this post?")
                .setMessage("This also removes its comments and upvotes.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> {
                    forum.deletePost(postId, user.id);
                    load();
                })
                .show();
    }

    // ---------- new post sheet ----------

    private void showNewPost() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheet = LayoutInflater.from(this).inflate(R.layout.sheet_new_post, null);
        dialog.setContentView(sheet);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        final ForumRepository.Category[] category = {ForumRepository.Category.TIP};
        final String[] garage = {null};

        TextView catTip = sheet.findViewById(R.id.cat_tip);
        TextView catReport = sheet.findViewById(R.id.cat_report);
        TextView catQuestion = sheet.findViewById(R.id.cat_question);
        TextView garageLabel = sheet.findViewById(R.id.label_garage);
        LinearLayout garageChips = sheet.findViewById(R.id.garage_chips);
        EditText body = sheet.findViewById(R.id.input_body);
        TextView count = sheet.findViewById(R.id.txt_count);
        MaterialSwitch anonymous = sheet.findViewById(R.id.switch_anonymous);
        TextView error = sheet.findViewById(R.id.txt_post_error);

        // garage chips: "None" plus each garage
        List<ParkingSpot> all = ParkingData.all();
        final java.util.ArrayList<TextView> garageViews = new java.util.ArrayList<>();
        final java.util.ArrayList<String> garageCodes = new java.util.ArrayList<>();
        garageCodes.add(null);
        garageViews.add(makeChip("None"));
        for (ParkingSpot s : all) {
            if (!s.isGarage()) continue;
            garageCodes.add(s.code);
            garageViews.add(makeChip(s.name));
        }
        Runnable refreshGarageChips = () -> {
            for (int i = 0; i < garageViews.size(); i++) {
                String code = garageCodes.get(i);
                boolean on = code == null ? garage[0] == null : code.equals(garage[0]);
                styleChip(garageViews.get(i), on);
            }
        };
        for (int i = 0; i < garageViews.size(); i++) {
            final String code = garageCodes.get(i);
            TextView chip = garageViews.get(i);
            chip.setOnClickListener(v -> {
                garage[0] = code;
                refreshGarageChips.run();
            });
            garageChips.addView(chip);
        }

        Runnable refreshCategory = () -> {
            styleChip(catTip, category[0] == ForumRepository.Category.TIP);
            styleChip(catReport, category[0] == ForumRepository.Category.REPORT);
            styleChip(catQuestion, category[0] == ForumRepository.Category.QUESTION);
            garageLabel.setText(category[0] == ForumRepository.Category.REPORT
                    ? "Garage (required)" : "Garage (optional)");
        };
        catTip.setOnClickListener(v -> { category[0] = ForumRepository.Category.TIP; refreshCategory.run(); });
        catReport.setOnClickListener(v -> { category[0] = ForumRepository.Category.REPORT; refreshCategory.run(); });
        catQuestion.setOnClickListener(v -> { category[0] = ForumRepository.Category.QUESTION; refreshCategory.run(); });
        refreshCategory.run();
        refreshGarageChips.run();

        body.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ForumText.MAX_POST_LENGTH)});
        count.setText("0/" + ForumText.MAX_POST_LENGTH);
        body.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                count.setText(s.length() + "/" + ForumText.MAX_POST_LENGTH);
            }
        });

        sheet.findViewById(R.id.btn_post).setOnClickListener(v -> {
            String text = body.getText().toString();
            if (ForumText.cleanBody(text, ForumText.MAX_POST_LENGTH) == null) {
                showError(error, "Write something to share.");
                return;
            }
            if (category[0] == ForumRepository.Category.REPORT && garage[0] == null) {
                showError(error, "Pick which garage this update is about.");
                return;
            }
            long id = forum.addPost(user, category[0], garage[0], text, anonymous.isChecked());
            if (id == -1) {
                showError(error, "Couldn’t post. Please try again.");
                return;
            }
            dialog.dismiss();
            Toast.makeText(this, "Posted", Toast.LENGTH_SHORT).show();
            setFilter(ForumRepository.Filter.LATEST); // make sure the new post is visible
        });

        dialog.show();
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private void showError(TextView view, String message) {
        view.setText(message);
        view.setVisibility(View.VISIBLE);
    }

    // ---------- comments sheet ----------

    private void showComments(long postId, View row) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheet = LayoutInflater.from(this).inflate(R.layout.sheet_comments, null);
        dialog.setContentView(sheet);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        LinearLayout list = sheet.findViewById(R.id.comment_list);
        TextView none = sheet.findViewById(R.id.txt_no_comments);
        TextView title = sheet.findViewById(R.id.txt_comments_title);
        EditText input = sheet.findViewById(R.id.input_comment);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ForumText.MAX_COMMENT_LENGTH)});

        Runnable refresh = () -> {
            List<ForumRepository.Comment> comments = forum.comments(postId);
            list.removeAllViews();
            for (ForumRepository.Comment c : comments) {
                View item = LayoutInflater.from(this).inflate(R.layout.item_comment, list, false);
                ((TextView) item.findViewById(R.id.comment_avatar)).setText(ForumText.initials(c.authorName));
                ((TextView) item.findViewById(R.id.comment_meta)).setText(
                        c.authorName + " · " + ForumText.ago(System.currentTimeMillis(), c.createdAt));
                ((TextView) item.findViewById(R.id.comment_body)).setText(c.body);
                list.addView(item);
            }
            none.setVisibility(comments.isEmpty() ? View.VISIBLE : View.GONE);
            title.setText(comments.isEmpty() ? "Comments" : "Comments (" + comments.size() + ")");
        };
        refresh.run();

        sheet.findViewById(R.id.btn_send_comment).setOnClickListener(v -> {
            if (forum.addComment(postId, user, input.getText().toString())) {
                input.setText("");
                refresh.run();
            }
        });

        // keep the count on the feed row in step with what was added
        dialog.setOnDismissListener(d -> {
            ForumRepository.Post fresh = forum.getPost(postId, user.id);
            if (fresh != null) bindCounts(row, fresh);
        });
        dialog.show();
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    // ---------- chips ----------

    private TextView makeChip(String text) {
        TextView chip = new TextView(this, null, 0, R.style.Ucf_Chip);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, (int) (32 * getResources().getDisplayMetrics().density));
        lp.setMarginEnd((int) (8 * getResources().getDisplayMetrics().density));
        chip.setLayoutParams(lp);
        chip.setText(text);
        return chip;
    }

    /** Selected = black pill with white text, as in the design; unselected = outlined pill. */
    private void styleChip(TextView chip, boolean selected) {
        if (selected) {
            chip.setBackgroundResource(R.drawable.bg_pill);
            chip.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.ucf_ink)));
            chip.setTextColor(0xFFFFFFFF);
            chip.setElevation(2 * getResources().getDisplayMetrics().density);
        } else {
            chip.setBackgroundResource(R.drawable.bg_pill_outline);
            chip.setBackgroundTintList(null);
            chip.setTextColor(getColor(R.color.ucf_ink));
            chip.setElevation(0);
        }
    }

    private static String capitalize(String upper) {
        return upper.charAt(0) + upper.substring(1).toLowerCase(java.util.Locale.US);
    }
}
