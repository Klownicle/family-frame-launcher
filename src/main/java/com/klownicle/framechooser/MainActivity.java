package com.klownicle.framechooser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home chooser with a Family Frame default and independently verified stock-network controls. */
public final class MainActivity extends Activity {
    private static final String LOG_TAG = "FrameChooser";
    private static final String FRAMEO_PACKAGE = "net.frameo.frame";
    private static final ComponentName FRAMEO = new ComponentName(
            FRAMEO_PACKAGE, "net.frameo.frame.ui.activities.AWaitForDeferredInitCompleted");
    private static final ComponentName FAMILY = new ComponentName(
            "com.klownicle.familyframe", "com.klownicle.familyframe.MainActivity");
    private static final long COUNTDOWN_MS = 10_000L;
    private static final int INK = Color.rgb(239, 245, 242);
    private static final int MUTED = Color.rgb(164, 185, 182);
    private static final int GREEN = Color.rgb(171, 221, 205);
    private static final int PAPER = Color.rgb(16, 23, 25);
    private static final int SOFT_GREEN = Color.rgb(37, 61, 56);
    private static final int CARD = Color.rgb(25, 36, 38);
    private static final int BORDER = Color.rgb(54, 74, 72);
    private static final int ERROR = Color.rgb(245, 177, 149);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long remainingMs = COUNTDOWN_MS;
    private long deadline;
    private boolean clockRunning;
    private boolean resumed;
    private boolean pausedByUser;
    private boolean launched;
    private final LaunchReturnState launchReturn = new LaunchReturnState();
    private boolean frameoAvailable;
    private boolean familyAvailable;
    private String errorMessage;

    private TextView status;
    private TextView guidance;
    private ProgressBar progress;
    private Button timerButton;
    private View frameoCard;
    private View familyCard;
    private TextView frameoDescription;
    private TextView networkStatus;
    private Button networkAction;
    private Button networkRefresh;
    private Button networkSettings;
    private boolean networkBusy;
    private boolean networkSettingsAvailable;
    private FirewallController firewall;
    private FirewallPolicy.State networkState = FirewallPolicy.State.unknown("Checking the firewall. Network status is not yet verified.");
    private final ExecutorService networkWorker = Executors.newSingleThreadExecutor();
    private final Runnable refreshNetwork = () -> { if (resumed) checkNetwork(null); };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!canCountDown() || !clockRunning) {
                stopClock();
                return;
            }
            remainingMs = Math.max(0L, deadline - SystemClock.elapsedRealtime());
            renderState();
            if (remainingMs == 0L) {
                launchTarget(FAMILY, "Family Frame");
            } else {
                handler.postDelayed(this, Math.min(100L, remainingMs));
            }
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Log.i(LOG_TAG, "onCreate restored=" + (state != null));
        if (state != null) {
            remainingMs = Math.max(0L, Math.min(COUNTDOWN_MS, state.getLong("remaining", COUNTDOWN_MS)));
            pausedByUser = state.getBoolean("paused", false);
            launched = state.getBoolean("launched", false);
            if (launched) launchReturn.restore(state.getInt("launchReturn", 0));
            errorMessage = state.getString("error");
        }
        buildScreen();
        firewall = new FirewallController(this);
        checkFrameo();
        renderState();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        Log.i(LOG_TAG, "onNewIntent");
        setIntent(intent);
        // A deliberate new Home/app launch starts a new choice window.
        stopClock();
        launchReturn.clear();
        remainingMs = COUNTDOWN_MS;
        pausedByUser = false;
        launched = false;
        errorMessage = null;
        checkFrameo();
        renderState();
        startClockIfReady();
        checkNetwork(null);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (launchReturn.restartOnResume()) {
            remainingMs = COUNTDOWN_MS;
            pausedByUser = false;
            launched = false;
            errorMessage = null;
            Log.i(LOG_TAG, "Family Frame returned; starting a new choice window");
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyFullscreen();
        checkFrameo();
        renderState();
        startClockIfReady();
        checkNetwork(null);
    }

    @Override protected void onPause() {
        stopClock();
        launchReturn.backgrounded();
        resumed = false;
        handler.removeCallbacks(refreshNetwork);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyFullscreen();
            startClockIfReady();
        } else {
            stopClock();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putLong("remaining", currentRemaining());
        state.putBoolean("paused", pausedByUser);
        state.putBoolean("launched", launched);
        state.putInt("launchReturn", launchReturn.save());
        state.putString("error", errorMessage);
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(tick);
        handler.removeCallbacks(refreshNetwork);
        networkWorker.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        // Home should not disappear into an undefined background. Back provides a
        // harmless way to stop the automatic selection while this chooser is visible.
        pauseCountdown();
    }

    private void applyFullscreen() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private boolean canCountDown() {
        return resumed && hasWindowFocus() && familyAvailable
                && !pausedByUser && !launched && errorMessage == null;
    }

    private long currentRemaining() {
        return clockRunning ? Math.max(0L, deadline - SystemClock.elapsedRealtime()) : remainingMs;
    }

    private void startClockIfReady() {
        if (!canCountDown() || clockRunning) return;
        deadline = SystemClock.elapsedRealtime() + remainingMs;
        clockRunning = true;
        handler.post(tick);
    }

    private void stopClock() {
        remainingMs = currentRemaining();
        clockRunning = false;
        handler.removeCallbacks(tick);
    }

    private void pauseCountdown() {
        stopClock();
        launchReturn.clear();
        pausedByUser = true;
        Log.i(LOG_TAG, "Countdown paused");
        renderState();
    }

    private void checkFrameo() {
        familyAvailable = available(FAMILY);
        frameoAvailable = available(FRAMEO);
        networkSettingsAvailable = getPackageManager().getLaunchIntentForPackage(FirewallPolicy.FIREWALL_PACKAGE) != null;
        renderNetwork();
        if (!familyAvailable) setUnavailable();
    }

    private boolean available(ComponentName component) {
        try {
            PackageManager pm = getPackageManager();
            ActivityInfo activity = pm.getActivityInfo(component, 0);
            int appState = pm.getApplicationEnabledSetting(component.getPackageName());
            int componentState = pm.getComponentEnabledSetting(component);
            return activity.exported && isEnabled(appState, activity.applicationInfo.enabled)
                    && isEnabled(componentState, activity.enabled);
        } catch (PackageManager.NameNotFoundException | IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean isEnabled(int setting, boolean manifestEnabled) {
        return setting == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                || (setting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && manifestEnabled);
    }

    private void setUnavailable() {
        stopClock();
        errorMessage = "Family Frame isn't available";
        pausedByUser = true;
    }

    private void launchTarget(ComponentName component, String name) {
        if (!resumed || !hasWindowFocus()) return;
        stopClock();
        String launchReason = remainingMs == 0L ? "automatic" : "tap";
        checkFrameo();
        if (!available(component)) {
            errorMessage = name + " isn't available";
            pausedByUser = true;
            renderState();
            return;
        }
        launched = true;
        launchReturn.launchStarted(FAMILY.equals(component));
        errorMessage = null;
        renderState();
        Intent target = new Intent(Intent.ACTION_MAIN)
                .setComponent(component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(target);
            Log.i(LOG_TAG, name + " launch accepted: " + launchReason);
        } catch (ActivityNotFoundException | SecurityException e) {
            launchReturn.clear();
            launched = false;
            pausedByUser = true;
            errorMessage = name + " couldn't open";
            renderState();
        }
    }

    private void renderState() {
        if (status == null) return;
        boolean waiting = pausedByUser || launched || errorMessage != null;
        frameoCard.setEnabled(frameoAvailable);
        frameoCard.setAlpha(frameoAvailable ? 1f : 0.5f);
        familyCard.setEnabled(familyAvailable);
        familyCard.setAlpha(familyAvailable ? 1f : 0.5f);
        String networkLabel = networkState.access == FirewallPolicy.Access.BLOCKED ? "saved network rule: blocked"
                : networkState.access == FirewallPolicy.Access.ALLOWED ? "saved network rule: allowed · updates possible" : "network status unverified";
        frameoDescription.setText(frameoAvailable ? "Original app · " + networkLabel : "Original app is unavailable");
        frameoCard.setContentDescription("Frameo. " + (frameoAvailable ? "Tap to open. " + networkLabel + "." : "Unavailable."));
        timerButton.setEnabled(familyAvailable);
        progress.setProgress((int) (1000L * currentRemaining() / COUNTDOWN_MS));
        status.setTextColor(errorMessage == null ? INK : ERROR);
        if (errorMessage != null) {
            status.setText(errorMessage);
            guidance.setText("Stay here while the owner restores the app over USB.");
        } else if (launched) {
            status.setText("Choose when you're ready");
            guidance.setText("Tap Family Frame to open your photos, or restart the countdown.");
        } else if (pausedByUser) {
            status.setText("Auto-start paused");
            guidance.setText("Take your time. Tap Family Frame whenever you're ready.");
        } else {
            long seconds = Math.max(1L, (currentRemaining() + 999L) / 1000L);
            status.setText("Opening Family Frame in " + seconds + (seconds == 1L ? " second" : " seconds"));
            guidance.setText("Tap Family Frame to start now, or stay here to choose later.");
        }
        timerButton.setText(waiting ? "Restart countdown" : "Stay here");
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(PAPER);
        LinearLayout canvas = new LinearLayout(this);
        canvas.setOrientation(LinearLayout.VERTICAL);
        canvas.setGravity(Gravity.CENTER);
        boolean wide = getResources().getConfiguration().screenWidthDp >= 900;
        int edge = dp(wide ? 48 : 24);
        canvas.setPadding(edge, dp(36), edge, dp(36));
        scroll.addView(canvas, new ScrollView.LayoutParams(-1, -1));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int panelWidth = Math.min(dp(1120), getResources().getDisplayMetrics().widthPixels - 2 * edge);
        canvas.addView(panel, new LinearLayout.LayoutParams(panelWidth, -2));

        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        brand.addView(logo, new LinearLayout.LayoutParams(dp(76), dp(76)));
        LinearLayout brandWords = new LinearLayout(this);
        brandWords.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(0, -2, 1f);
        brandParams.setMarginStart(dp(20));
        brand.addView(brandWords, brandParams);
        TextView title = text("Family Frame", 35, INK, true);
        brandWords.addView(title);
        add(brandWords, text("A place for your favorite moments.", 17, MUTED, false), 8, 0);
        panel.addView(brand, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout columns = new LinearLayout(this);
        columns.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        columns.setGravity(Gravity.TOP);
        add(panel, columns, 32, 0);
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams choicesParams = new LinearLayout.LayoutParams(wide ? 0 : -1, -2, wide ? 1.4f : 0f);
        if (wide) choicesParams.setMarginEnd(dp(28));
        columns.addView(choices, choicesParams);

        LinearLayout family = new LinearLayout(this);
        family.setOrientation(LinearLayout.VERTICAL);
        family.setPadding(dp(24), dp(22), dp(24), dp(22));
        family.setBackground(new RippleDrawable(ColorStateList.valueOf(0x24ABDDCD),
                rounded(SOFT_GREEN, dp(20), Color.rgb(87, 133, 117)), null));
        family.setFocusable(true);
        family.setClickable(true);
        family.setContentDescription("Family Frame. Opens automatically after the countdown. Tap to open photos now.");
        TextView defaultLabel = text("YOUR PHOTOS", 11, GREEN, true);
        defaultLabel.setLetterSpacing(0.12f);
        family.addView(defaultLabel);
        add(family, text("Open Family Frame", 27, INK, true), 9, 0);
        add(family, text("Shared memories, ready to enjoy.", 16, MUTED, false), 7, 0);
        family.setOnClickListener(v -> launchTarget(FAMILY, "Family Frame"));
        familyCard = family;
        add(choices, family, 0, 14);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(22), dp(20), dp(22), dp(20));
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x24ABDDCD), rounded(CARD, dp(18), BORDER), null));
        card.setMinimumHeight(dp(100));
        card.setFocusable(true);
        card.setClickable(true);
        card.setContentDescription("Frameo. Original app. Tap to open.");
        card.setOnClickListener(v -> launchTarget(FRAMEO, "Frameo"));
        frameoCard = card;
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_frame_outline);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wordsParams = new LinearLayout.LayoutParams(0, -2, 1f);
        wordsParams.setMarginStart(dp(18));
        card.addView(words, wordsParams);
        words.addView(text("Frameo", 24, INK, true));
        frameoDescription = text("Original app \u00b7 network status unverified", 14, MUTED, false);
        add(words, frameoDescription, 6, 0);
        choices.addView(card, new LinearLayout.LayoutParams(-1, -2));

        status = text("", 20, INK, true);
        // Do not announce every timer tick to accessibility services.
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        add(choices, status, 26, 12);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(ColorStateList.valueOf(GREEN));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(BORDER));
        progress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        choices.addView(progress, new LinearLayout.LayoutParams(-1, dp(5)));
        guidance = text("", 15, MUTED, false);
        add(choices, guidance, 12, 18);
        timerButton = actionButton("Stay here", true);
        timerButton.setOnClickListener(v -> {
            if (pausedByUser || launched || errorMessage != null) {
                stopClock();
                launchReturn.clear();
                remainingMs = COUNTDOWN_MS;
                pausedByUser = false;
                launched = false;
                errorMessage = null;
                checkFrameo();
                renderState();
                startClockIfReady();
            } else {
                pauseCountdown();
            }
        });
        choices.addView(timerButton, new LinearLayout.LayoutParams(-2, dp(52)));

        LinearLayout network = new LinearLayout(this);
        network.setOrientation(LinearLayout.VERTICAL);
        network.setPadding(dp(24), dp(24), dp(24), dp(24));
        network.setBackground(rounded(CARD, dp(20), BORDER));
        LinearLayout.LayoutParams networkParams = new LinearLayout.LayoutParams(wide ? 0 : -1, -2, wide ? 1f : 0f);
        if (!wide) networkParams.topMargin = dp(28);
        columns.addView(network, networkParams);
        TextView networkEyebrow = text("OWNER CONTROLS", 11, GREEN, true);
        networkEyebrow.setLetterSpacing(0.12f);
        network.addView(networkEyebrow);
        add(network, text("Frameo network access", 21, INK, true), 12, 0);
        add(network, text("Opening Frameo does not change its saved network rule.", 15, MUTED, false), 10, 18);
        networkStatus = text("Checking the firewall\u2026", 15, MUTED, false);
        networkStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(network, networkStatus, 0, 20);
        networkAction = actionButton("Allow Frameo network access", false);
        networkAction.setEnabled(false);
        networkAction.setOnClickListener(v -> requestNetworkChange());
        network.addView(networkAction, new LinearLayout.LayoutParams(-1, dp(56)));
        networkRefresh = actionButton("Check again", false);
        networkRefresh.setOnClickListener(v -> { pauseCountdown(); checkNetwork(null); });
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(-1, dp(48));
        refreshParams.topMargin = dp(10);
        network.addView(networkRefresh, refreshParams);
        networkSettings = actionButton("Network controls", false);
        networkSettings.setOnClickListener(v -> openNetworkControls());
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(-1, dp(48));
        settingsParams.topMargin = dp(10);
        network.addView(networkSettings, settingsParams);
        setContentView(scroll);
    }

    private Button actionButton(String label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinHeight(dp(48));
        button.setMinWidth(dp(160));
        button.setPadding(dp(20), 0, dp(20), 0);
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{Color.rgb(105, 126, 123), primary ? PAPER : GREEN}));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x32ABDDCD),
                rounded(primary ? GREEN : SOFT_GREEN, dp(12), primary ? GREEN : BORDER), null));
        return button;
    }

    private void renderNetwork() {
        if (networkStatus == null) return;
        networkStatus.setText(networkState.explanation);
        networkStatus.setTextColor(networkState.access == FirewallPolicy.Access.ALLOWED ? ERROR : MUTED);
        networkAction.setText(networkState.access == FirewallPolicy.Access.ALLOWED
                ? "Block Frameo network access" : "Allow Frameo network access");
        networkAction.setEnabled(!networkBusy && networkState.verified() && frameoAvailable);
        networkRefresh.setEnabled(!networkBusy);
        networkSettings.setEnabled(networkSettingsAvailable);
    }

    private void requestNetworkChange() {
        if (networkBusy || !networkState.verified() || !frameoAvailable) return;
        pauseCountdown();
        handler.removeCallbacks(refreshNetwork);
        if (networkState.access == FirewallPolicy.Access.ALLOWED) {
            checkNetwork(Boolean.FALSE);
            return;
        }
        AlertDialog confirmation = new AlertDialog.Builder(this)
                .setTitle("Allow Frameo network access?")
                .setMessage("Frameo will be able to connect to its services, download photos, and install its own updates. "
                        + "This permission stays on after leaving Frameo or restarting the frame, until you choose Block Frameo network access. "
                        + "It is not limited to this session.")
                .setNegativeButton("Keep blocked", null)
                .setPositiveButton("Allow access", (dialog, which) -> checkNetwork(Boolean.TRUE))
                .create();
        confirmation.setOnDismissListener(dialog -> {
            if (resumed && !networkBusy) handler.postDelayed(refreshNetwork, 15000L);
        });
        confirmation.show();
    }

    private void checkNetwork(final Boolean allow) {
        if (networkBusy || firewall == null || isDestroyed()) return;
        handler.removeCallbacks(refreshNetwork);
        networkBusy = true;
        networkState = FirewallPolicy.State.unknown(allow == null ? "Checking the firewall. Network status is not yet verified."
                : "Applying and verifying the firewall rule. Network status is not yet verified.");
        renderNetwork();
        renderState();
        networkWorker.execute(() -> {
            final FirewallPolicy.State result = allow == null ? firewall.inspect() : firewall.setAllowed(allow);
            handler.post(() -> {
                if (isDestroyed()) return;
                networkBusy = false;
                networkState = result;
                renderNetwork();
                renderState();
                if (resumed) handler.postDelayed(refreshNetwork, 15000L);
            });
        });
    }

    private void openNetworkControls() {
        pauseCountdown();
        Intent controls = getPackageManager().getLaunchIntentForPackage(FirewallPolicy.FIREWALL_PACKAGE);
        if (controls == null) return;
        try { startActivity(controls); }
        catch (ActivityNotFoundException | SecurityException e) {
            networkState = FirewallPolicy.State.unknown("Network controls could not open. Ask the owner to check Rethink over USB.");
            renderNetwork();
            renderState();
        }
    }

    private TextView text(String value, int sp, int color, boolean medium) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setFontFeatureSettings("kern");
        view.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.setIncludeFontPadding(false);
        return view;
    }

    private void add(LinearLayout parent, View child, int top, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        params.bottomMargin = dp(bottom);
        parent.addView(child, params);
    }

    private GradientDrawable rounded(int fill, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
