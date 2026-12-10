package my.github.MrxSiN.threadshideads.settings;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

import my.github.MrxSiN.threadshideads.bridge.BfAbi;
import my.github.MrxSiN.threadshideads.bridge.Policy;
import my.github.MrxSiN.threadshideads.core.Core;

/**
 * The module's settings page, opened from its row in Threads' settings. Drawn
 * with framework views in Threads' settings look: its background and text
 * colours for the current theme, a back arrow and title header, and rows of a
 * title, a grey description and a switch. It lists only the features this
 * build implements.
 */
final class SettingsPage {

    static final String TITLE = "Threads Hide Ads";
    static final String SUBTITLE = "Ads, privacy and feed features";

    /** {feature id, title, description}, grouped by the section headers in {@link #SECTIONS}. */
    private static final Object[][] SECTIONS = {
            {"Feed", // not "Ads": the rendered-label fallback would collapse it
                    new Object[] {BfAbi.FEATURE_AD_CACHE_HOOKS, "Additional ad-cache hooks",
                            "Keeps ads out of the single posts Threads writes into your feed cache."},
                    new Object[] {BfAbi.FEATURE_NATIVE_AD_CHECK, "Native ad detection",
                            "Also uses Threads' own check to tell when a post is an ad."},
                    new Object[] {BfAbi.FEATURE_HIDE_SUGGESTED_ACCOUNTS, "Hide suggested accounts",
                            "Takes the rows of accounts to follow out of your feed."},
                    new Object[] {BfAbi.FEATURE_HIDE_SUGGESTED_THREADS, "Hide suggested threads",
                            "Hides the related threads shown under a post's replies."},
                    new Object[] {BfAbi.FEATURE_DISABLE_SWIPE_SEARCH, "Disable swipe to Search",
                            "A sideways swipe on your feed no longer opens Search."},
                    new Object[] {BfAbi.FEATURE_DISABLE_AUTOPLAY, "Disable video autoplay",
                            "Videos in posts wait for you. Tapping one opens it full screen, where it plays."}},
            {"Privacy",
                    new Object[] {BfAbi.FEATURE_REMOVE_AD_ID, "Remove advertising ID",
                            "Threads gets a zero advertising ID with ad tracking limited."},
                    new Object[] {BfAbi.FEATURE_DISABLE_ANALYTICS, "Disable analytics",
                            "Sends Threads' usage reports to an address on your phone that answers nothing."},
                    new Object[] {BfAbi.FEATURE_REMOVE_LINK_TRACKING, "Remove link tracking",
                            "Strips tracking from links you open and share, and skips Threads' link redirect."},
                    new Object[] {BfAbi.FEATURE_SCREENSHOT_DETECTION, "Block screenshot detection",
                            "Threads isn't told when you take a screenshot."}},
            {"Replies",
                    new Object[] {BfAbi.FEATURE_COMMENT_FILTER, "Comment spam filter",
                            "Hides replies with links, and replies with any of your filter words."}},
            {"Links",
                    new Object[] {BfAbi.FEATURE_OPEN_LINKS_EXTERNALLY, "Open links externally",
                            "Links open in your browser. Threads, Instagram and Facebook links stay in Threads."}},
            {"Display",
                    new Object[] {BfAbi.FEATURE_PURE_BLACK, "Pure black dark mode",
                            "Dark mode's background is black instead of dark grey."},
                    new Object[] {BfAbi.FEATURE_EXACT_TIMESTAMPS, "Exact post timestamps",
                            "Posts show the date and time they went up instead of 3h or 2d."},
                    new Object[] {BfAbi.FEATURE_MAX_IMAGE_QUALITY, "Maximum image quality",
                            "Photos load in the largest size Threads has."},
                    new Object[] {BfAbi.FEATURE_HIDE_GHOST_BUBBLES, "Hide ghost-post bubbles",
                            "Hides the row of ghost post bubbles at the top of your feed."}},
            {"Downloads",
                    new Object[] {BfAbi.FEATURE_SAVE_MEDIA, "Save photos and videos",
                            "Adds Download to a post's menu, below Copy link. It saves the photo or video, every page of a carousel too."}},
    };

    private SettingsPage() {
    }

    static void show(Activity activity) {
        if (activity.isFinishing()) {
            return;
        }
        boolean dark = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        Palette palette = new Palette(dark);
        Dialog dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(palette.background);
        page.setFitsSystemWindows(true);
        page.addView(header(activity, palette, dialog));

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, dp(activity, 24));
        for (Object[] section : SECTIONS) {
            list.addView(sectionTitle(activity, palette, (String) section[0]));
            for (int i = 1; i < section.length; i++) {
                Object[] feature = (Object[]) section[i];
                list.addView(row(activity, palette, (Integer) feature[0], (String) feature[1], (String) feature[2]));
                if ((Integer) feature[0] == BfAbi.FEATURE_COMMENT_FILTER) {
                    list.addView(wordsRow(activity, palette));
                }
            }
        }
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        dialog.setContentView(page);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setBackgroundDrawable(new ColorDrawable(palette.background));
            window.setStatusBarColor(palette.background);
            window.setNavigationBarColor(palette.background);
            if (Build.VERSION.SDK_INT >= 30 && window.getInsetsController() != null) {
                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                window.getInsetsController().setSystemBarsAppearance(dark ? 0 : light, light);
            }
        }
        dialog.show();
    }

    private static View header(Context context, Palette palette, Dialog dialog) {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(dp(context, 64));
        bar.setPadding(dp(context, 6), 0, dp(context, 16), 0);

        ImageView back = new ImageView(context);
        Policy policy = Core.policy();
        String backIcons = policy == null ? null : policy.featureString(BfAbi.FS_BACK_ICONS);
        Drawable arrow = backIcons == null ? null : threadsDrawable(context, backIcons.split(" "));
        if (arrow != null) {
            arrow.setTint(palette.text);
            back.setImageDrawable(arrow);
        }
        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setContentDescription("Back");
        back.setBackground(ripple(context));
        back.setOnClickListener(v -> dialog.dismiss());
        bar.addView(back, new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)));

        TextView title = new TextView(context);
        title.setText(TITLE);
        title.setTextColor(palette.text);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        title.setPadding(dp(context, 12), 0, 0, 0);
        bar.addView(title);
        return bar;
    }

    private static View sectionTitle(Context context, Palette palette, String text) {
        TextView title = new TextView(context);
        title.setText(text);
        title.setTextColor(palette.text);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        title.setPadding(dp(context, 16), dp(context, 20), dp(context, 16), dp(context, 4));
        return title;
    }

    private static View row(Context context, Palette palette, int feature, String text, String description) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 56));
        row.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        row.setBackground(ripple(context));

        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setText(text);
        title.setTextColor(palette.text);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        words.addView(title);
        TextView detail = new TextView(context);
        detail.setText(description);
        detail.setTextColor(palette.secondary);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        detail.setPadding(0, dp(context, 2), 0, 0);
        words.addView(detail);
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ThreadsSwitch toggle = new ThreadsSwitch(context, palette.text, palette.track, palette.background);
        toggle.setChecked(FeatureSwitches.on(feature), false);
        toggle.setContentDescription(text);
        toggle.setListener(checked -> FeatureSwitches.set(feature, checked));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = dp(context, 16);
        row.addView(toggle, params);
        row.setOnClickListener(v -> toggle.setChecked(!toggle.isChecked(), true));
        return row;
    }

    /** The comment filter's words: a row that shows them and opens a box to change them. */
    private static View wordsRow(Context context, Palette palette) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(dp(context, 56));
        row.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        row.setBackground(ripple(context));
        TextView title = new TextView(context);
        title.setText("Filter words");
        title.setTextColor(palette.text);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        row.addView(title);
        TextView detail = new TextView(context);
        detail.setTextColor(palette.secondary);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        detail.setPadding(0, dp(context, 2), 0, 0);
        showWords(detail);
        row.addView(detail);
        row.setOnClickListener(v -> {
            EditText box = new EditText(context);
            box.setText(FeatureSwitches.text(CommentFilter.WORDS));
            box.setHint("crypto, giveaway, DM me");
            box.setMinLines(3);
            box.setGravity(Gravity.TOP | Gravity.START);
            FrameLayout frame = new FrameLayout(context);
            frame.setPadding(dp(context, 20), dp(context, 8), dp(context, 20), 0);
            frame.addView(box);
            new AlertDialog.Builder(context)
                    .setTitle("Filter words")
                    .setMessage("Replies that contain any of these are hidden. Separate them with commas or new lines.")
                    .setView(frame)
                    .setPositiveButton("Save", (dialog, which) -> {
                        FeatureSwitches.setText(CommentFilter.WORDS, box.getText().toString().trim());
                        showWords(detail);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        return row;
    }

    private static void showWords(TextView detail) {
        List<String> words = CommentFilter.words();
        detail.setText(words.isEmpty() ? "None yet. Tap to add words." : String.join(", ", words));
    }

    private static Drawable threadsDrawable(Context context, String... names) {
        for (String name : names) {
            int id = context.getResources().getIdentifier(name, "drawable", context.getPackageName());
            if (id != 0) {
                try {
                    return context.getDrawable(id).mutate();
                } catch (Throwable ignored) {
                    // Try the next name.
                }
            }
        }
        return null;
    }

    private static Drawable ripple(Context context) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        try {
            return context.getDrawable(value.resourceId);
        } catch (Throwable ignored) {
            return new GradientDrawable();
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    /** Threads' settings colours: near-black or white page, primary and grey text, a grey switch track. */
    private static final class Palette {
        final int background;
        final int text;
        final int secondary;
        final int track;

        Palette(boolean dark) {
            background = dark ? Color.rgb(16, 16, 16) : Color.WHITE;
            text = dark ? Color.rgb(243, 245, 247) : Color.BLACK;
            secondary = dark ? Color.rgb(119, 119, 119) : Color.rgb(153, 153, 153);
            track = dark ? Color.rgb(51, 51, 51) : Color.rgb(219, 219, 219);
        }
    }
}
