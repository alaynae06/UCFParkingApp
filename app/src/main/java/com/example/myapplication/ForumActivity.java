package com.example.myapplication;

import android.app.Dialog;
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

import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.List;

/** Forum tab: a feed of tips, garage updates and questions with upvotes and comments. */
public class ForumActivity extends AppCompatActivity {

    private static final ForumRepository.Filter[] FILTERS = {
            ForumRepository.Filter.LATEST, ForumRepository.Filter.TOP_WEEK,
            ForumRepository.Filter.REPORTS, ForumRepository.Filter.TIPS,
            ForumRepository.Filter.QUESTIONS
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
        setUpSearch();

        chips[0] = findViewById(R.id.chip_latest);
        chips[1] = findViewById(R.id.chip_top);
        chips[2] = findViewById(R.id.chip_reports);
        chips[3] = findViewById(R.id.chip_tips);
        chips[4] = findViewById(R.id.chip_questions);
        for (int i = 0; i < chips.length; i++) {
            final ForumRepository.Filter f = FILTERS[i];
            chips[i].setOnClickListener(v -> setFilter(f));
        }
        setFilter(filter);
    }

    private final Runnable onForumChanged = this::load;

    @Override
    protected void onStart() {
        super.onStart();
        if (forum == null) return;
        forum.addListener(onForumChanged); // live updates from other users
        forum.setErrorListener(msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show());
        load();
    }

    @Override
    protected void onStop() {
        if (forum != null) {
            forum.removeListener(onForumChanged);
            forum.setErrorListener(null);
        }
        super.onStop();
    }

    private void setFilter(ForumRepository.Filter f) {
        filter = f;
        for (int i = 0; i < chips.length; i++) styleChip(chips[i], FILTERS[i] == f);
        load();
    }

    // ---------- search ----------

    private String query = "";
    private View searchRow;
    private EditText searchInput;

    private void setUpSearch() {
        searchRow = findViewById(R.id.search_row);
        searchInput = findViewById(R.id.input_search);

        findViewById(R.id.btn_search).setOnClickListener(v -> {
            if (searchRow.getVisibility() == View.VISIBLE) closeSearch();
            else openSearch();
        });
        findViewById(R.id.btn_search_close).setOnClickListener(v -> closeSearch());

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString();
                load();
            }
        });
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            hideKeyboard();
            return true;
        });
    }

    private void openSearch() {
        searchRow.setVisibility(View.VISIBLE);
        searchInput.requestFocus();
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(searchInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
    }

    private void closeSearch() {
        searchInput.setText(""); // also clears the query and redraws the full feed
        searchRow.setVisibility(View.GONE);
        hideKeyboard();
    }

    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
    }

    /** "Libra Garage Libra" for a garage code, so searching either the name or the code finds it. */
    private static String garageText(String code) {
        if (code == null) return "";
        for (ParkingSpot s : ParkingData.all()) {
            if (code.equals(s.code)) return s.name + " " + s.code;
        }
        return code;
    }

    private boolean matchesQuery(ForumRepository.Post p) {
        return ForumText.matchesSearch(query, p.body, garageText(p.garage),
                p.isAnonymous() ? "" : p.authorName, p.category.label);
    }

    private void load() {
        List<ForumRepository.Post> posts = new java.util.ArrayList<>();
        for (ForumRepository.Post p : forum.feed(filter, user.id)) {
            if (matchesQuery(p)) posts.add(p);
        }
        feed.removeAllViews();
        for (ForumRepository.Post p : posts) feed.addView(bindPost(p));

        empty.setVisibility(posts.isEmpty() ? View.VISIBLE : View.GONE);
        if (!query.trim().isEmpty()) {
            empty.setText("No posts match “" + query.trim() + "”.");
            return;
        }
        switch (filter) {
            case REPORTS: empty.setText("No garage updates yet. Share what you see."); break;
            case TIPS: empty.setText("No tips yet. Be the first to share one."); break;
            case QUESTIONS: empty.setText("No questions yet. Ask the Knights about parking."); break;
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
            forum.toggleUpvote(p.id, user.id); // the feed redraws when Firestore confirms
        });
        row.findViewById(R.id.btn_comments).setOnClickListener(v -> showComments(p.id));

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

    private void confirmDelete(String postId) {
        new AlertDialog.Builder(this)
                .setTitle("Delete this post?")
                .setMessage("This also removes its comments and upvotes.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> {
                    forum.deletePost(postId, user.id);
                })
                .show();
    }

    // ---------- new post sheet ----------

    private void showNewPost() {
        View sheet = LayoutInflater.from(this).inflate(R.layout.sheet_new_post, null);
        Dialog dialog = makeSheet(sheet);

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
            if (!forum.addPost(user, category[0], garage[0], text, anonymous.isChecked())) {
                showError(error, "Couldn’t post. Please try again.");
                return;
            }
            dialog.dismiss();
            Toast.makeText(this, "Posted", Toast.LENGTH_SHORT).show();
            setFilter(ForumRepository.Filter.LATEST); // make sure the new post is visible
        });

        dialog.show();
    }

    /**
     * A sheet that slides up from the bottom: a plain dialog stuck to the bottom edge, full width,
     * scrollable when the keyboard is up. (Simpler and more predictable than BottomSheetDialog.)
     */
    private Dialog makeSheet(View content) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(content);
        dialog.setContentView(scroll);
        android.view.Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(android.view.Gravity.BOTTOM);
            w.setDimAmount(0.45f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        return dialog;
    }

    private void showError(TextView view, String message) {
        view.setText(message);
        view.setVisibility(View.VISIBLE);
    }

    // ---------- comments sheet ----------

    private void showComments(String postId) {
        View sheet = LayoutInflater.from(this).inflate(R.layout.sheet_comments, null);
        Dialog dialog = makeSheet(sheet);

        LinearLayout list = sheet.findViewById(R.id.comment_list);
        TextView none = sheet.findViewById(R.id.txt_no_comments);
        TextView title = sheet.findViewById(R.id.txt_comments_title);
        EditText input = sheet.findViewById(R.id.input_comment);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ForumText.MAX_COMMENT_LENGTH)});

        com.google.firebase.firestore.ListenerRegistration reg = forum.listenComments(postId, comments -> {
            list.removeAllViews();
            for (ForumRepository.Comment c : comments) {
                View item = LayoutInflater.from(this).inflate(R.layout.item_comment, list, false);
                TextView avatar = item.findViewById(R.id.comment_avatar);
                avatar.setText(c.anonymous ? "?" : ForumText.initials(c.authorName));
                avatar.setBackgroundTintList(ColorStateList.valueOf(
                        getColor(c.anonymous ? R.color.ucf_grey : R.color.ucf_ink)));
                ((TextView) item.findViewById(R.id.comment_meta)).setText(
                        c.authorName + " · " + ForumText.ago(System.currentTimeMillis(), c.createdAt));
                ((TextView) item.findViewById(R.id.comment_body)).setText(c.body);
                list.addView(item);
            }
            none.setVisibility(comments.isEmpty() ? View.VISIBLE : View.GONE);
            title.setText(comments.isEmpty() ? "Comments" : "Comments (" + comments.size() + ")");
        });

        sheet.findViewById(R.id.btn_send_comment).setOnClickListener(v -> {
            com.google.android.material.materialswitch.MaterialSwitch anon =
                    sheet.findViewById(R.id.switch_comment_anonymous);
            if (forum.addComment(postId, user, input.getText().toString(), anon.isChecked())) {
                input.setText(""); // the new comment appears through the live listener
            }
        });

        dialog.setOnDismissListener(d -> reg.remove());
        dialog.show();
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
