package com.loxy.setup;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.android.internal.app.LocalePicker;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.loxy.common.LoxyDesign;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Loxy first-boot setup: the crystal drops in and keeps turning above the steps
 * (welcome, language, Wi-Fi, a short tour, done). All motion is spring based (Madde 24).
 * Finishing marks the device as set up, disables this home activity and opens the launcher.
 */
public class SetupActivity extends Activity {
    /** Material 3 shape scale: "large" corners (cards, list rows, icon containers). */
    private static final float M3_CORNER_LARGE = 16f;
    /** The three-colour system (LoxyDesign): the accent, white text and near-black cards. */
    private int mAccent;
    private int mSecondaryText;
    private int mCard;
    private int mAccentContainer;

    private static final int PAGE_WELCOME = 0;
    private static final int PAGE_LANGUAGE = 1;
    private static final int PAGE_WIFI = 2;
    private static final int PAGE_INTRO = 3;
    private static final int PAGE_DONE = 4;
    private static final int PAGE_COUNT = 5;

    private static final String[][] LANGUAGES = {
            {"tr-TR", "Türkçe"}, {"en-US", "English"}, {"de-DE", "Deutsch"},
            {"fr-FR", "Français"}, {"es-ES", "Español"}, {"it-IT", "Italiano"},
            {"pt-BR", "Português"}, {"ru-RU", "Русский"}, {"ar-EG", "العربية"},
            {"ja-JP", "日本語"}, {"zh-CN", "中文 (简体)"}, {"ko-KR", "한국어"}};
    private static final String[] GREETINGS = {
            "Hoş geldiniz", "Welcome", "Willkommen", "Bienvenue", "Bienvenido", "Benvenuto",
            "Bem-vindo", "Добро пожаловать", "أهلاً بك", "ようこそ", "欢迎", "환영합니다"};
    private static final long GREETING_PERIOD_MS = 2600;

    private final Map<View, Map<DynamicAnimation.ViewProperty, SpringAnimation>> mSprings =
            new WeakHashMap<>();
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final List<View> mStagger = new ArrayList<>();

    private float mDp;
    private CrystalView mCrystal;
    private FrameLayout mStage;
    private LinearLayout mBar;
    private DotsView mDots;
    private SpringAnimation mDotsSpring;
    private TextView mPrimary;
    private TextView mSecondary;
    private View mPage;
    private int mPageIndex = -1;
    private float mCrystalScale = 1f;
    private float mCrystalShift = 0f;
    private boolean mLanded;
    private boolean mLeaving;

    private TextView mGreeting;
    private int mGreetingIndex;

    private ConnectivityManager.NetworkCallback mNetworkCallback;
    private boolean mWifiConnected;
    private String mWifiName;
    private TextView mWifiStatus;
    private View mWifiDot;

    private final OnBackInvokedCallback mBack = () -> {
        if (!mLeaving && mPageIndex > 0) showPage(mPageIndex - 1, false);
    };

    private final Runnable mCycleGreeting = new Runnable() {
        @Override
        public void run() {
            if (mPageIndex != PAGE_WELCOME || mGreeting == null) return;
            final TextView g = mGreeting;
            spring(g, DynamicAnimation.TRANSLATION_Y, -dp(10), 600f, 1f);
            then(spring(g, DynamicAnimation.ALPHA, 0f, 600f, 1f), () -> {
                mGreetingIndex = (mGreetingIndex + 1) % GREETINGS.length;
                g.setText(GREETINGS[mGreetingIndex]);
                jump(g, DynamicAnimation.TRANSLATION_Y, dp(14));
                spring(g, DynamicAnimation.TRANSLATION_Y, 0f, 380f, 0.85f);
                spring(g, DynamicAnimation.ALPHA, 1f, 300f, 1f);
            });
            mHandler.postDelayed(this, GREETING_PERIOD_MS);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mDp = getResources().getDisplayMetrics().density;
        mAccent = LoxyDesign.accent(this);
        mSecondaryText = LoxyDesign.withAlpha(0xFFFFFFFF, LoxyDesign.TEXT_SECONDARY_ALPHA[
                LoxyDesign.THEME_DARK]);
        mCard = LoxyDesign.CARD[LoxyDesign.THEME_DARK];
        mAccentContainer = LoxyDesign.tint(mCard, mAccent, 0.22f);
        getWindow().setDecorFitsSystemWindows(false);

        FrameLayout root = new FrameLayout(this);
        root.addView(new AuroraView(this), full());
        mCrystal = new CrystalView(this);
        root.addView(mCrystal, full());

        LinearLayout column = column();
        root.addView(column, full());
        // The top third stays a viewing area for the crystal: no touch targets there.
        column.addView(new View(this), new LinearLayout.LayoutParams(MATCH_PARENT, 0, 36f));
        mStage = new FrameLayout(this);
        column.addView(mStage, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 64f));

        mBar = column();
        mBar.setGravity(Gravity.CENTER_HORIZONTAL);
        mBar.setPadding(dp(24), dp(12), dp(24), dp(16));
        mDots = new DotsView(this, PAGE_COUNT);
        mBar.addView(mDots, new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        mDotsSpring = new SpringAnimation(mDots, DotsView.POSITION, 0f);
        mDotsSpring.getSpring().setStiffness(500f).setDampingRatio(0.8f);
        mPrimary = button(true);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(MATCH_PARENT, dp(56));
        pl.topMargin = dp(20);
        mBar.addView(mPrimary, pl);
        mSecondary = button(false);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(MATCH_PARENT, dp(48));
        sl.topMargin = dp(4);
        mBar.addView(mSecondary, sl);
        column.addView(mBar, matchWrap());
        mPrimary.setOnClickListener(v -> onPrimary());
        mSecondary.setOnClickListener(v -> onSecondary());

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            column.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);

        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, mBack);
        registerWifi();

        mBar.setAlpha(0f);
        mCrystal.setVisibility(View.INVISIBLE);
        root.post(this::enter);
    }

    @Override
    protected void onDestroy() {
        mHandler.removeCallbacksAndMessages(null);
        getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(mBack);
        if (mNetworkCallback != null) {
            getSystemService(ConnectivityManager.class).unregisterNetworkCallback(mNetworkCallback);
        }
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        // Language changes arrive here; rebuild the current step in the new language.
        if (mPage == null) return;
        mStage.removeView(mPage);
        mStagger.clear();
        mPage = buildPage(mPageIndex);
        mStage.addView(mPage, full());
        updateChrome();
    }

    /** The crystal falls in spinning, lands with a little bounce, then the welcome appears. */
    private void enter() {
        jump(mCrystal, DynamicAnimation.TRANSLATION_Y,
                -(mCrystal.crystalCenterY() + mCrystal.crystalHeight()));
        mCrystal.setVisibility(View.VISIBLE);
        mCrystal.fling(900f);
        // Update listeners can only be added while the spring is idle.
        springFor(mCrystal, DynamicAnimation.TRANSLATION_Y).addUpdateListener(
                (anim, value, velocity) -> {
                    if (!mLanded && value > -dp(1)) {
                        mLanded = true;
                        mCrystal.fling(240f);
                    }
                });
        spring(mCrystal, DynamicAnimation.TRANSLATION_Y, 0f, 210f, 0.55f);
        mHandler.postDelayed(() -> {
            showPage(PAGE_WELCOME, true);
            spring(mBar, DynamicAnimation.ALPHA, 1f, 200f, 1f);
        }, 520);
    }

    private void showPage(int page, boolean forward) {
        final View old = mPage;
        mPageIndex = page;
        mStagger.clear();
        mPage = buildPage(page);
        mStage.addView(mPage, full());

        float dir = (forward ? 1 : -1) * (isRtl() ? -1 : 1);
        if (old != null) {
            spring(old, DynamicAnimation.TRANSLATION_X, -dir * dp(56), 500f, 1f);
            then(spring(old, DynamicAnimation.ALPHA, 0f, 900f, 1f), () -> mStage.removeView(old));
        }
        jump(mPage, DynamicAnimation.TRANSLATION_X, dir * dp(72));
        jump(mPage, DynamicAnimation.ALPHA, 0f);
        spring(mPage, DynamicAnimation.TRANSLATION_X, 0f, 420f, 0.86f);
        spring(mPage, DynamicAnimation.ALPHA, 1f, 260f, 1f);
        for (int i = 0; i < mStagger.size(); i++) {
            final View v = mStagger.get(i);
            jump(v, DynamicAnimation.TRANSLATION_Y, dp(26));
            jump(v, DynamicAnimation.ALPHA, 0f);
            mHandler.postDelayed(() -> {
                spring(v, DynamicAnimation.TRANSLATION_Y, 0f, 380f, 0.82f);
                spring(v, DynamicAnimation.ALPHA, 1f, 240f, 1f);
            }, 40L * i + 30);
        }
        updateChrome();

        mHandler.removeCallbacks(mCycleGreeting);
        if (page == PAGE_WELCOME) mHandler.postDelayed(mCycleGreeting, GREETING_PERIOD_MS);
    }

    private View buildPage(int page) {
        LinearLayout p = column();
        p.setClickable(true);   // pages fading out underneath never get touches
        p.setPadding(dp(28), dp(8), dp(28), 0);
        mGreeting = null;
        mWifiStatus = null;
        switch (page) {
            case PAGE_WELCOME: {
                p.setPadding(dp(28), dp(64), dp(28), 0);
                String title = getString(R.string.setup_welcome_title);
                mGreeting = centered(title, 40, true);
                mGreetingIndex = Math.max(0, java.util.Arrays.asList(GREETINGS).indexOf(title));
                p.addView(mGreeting, matchWrap());
                mStagger.add(mGreeting);
                TextView sub = centered(getString(R.string.setup_welcome_subtitle), 17, false);
                sub.setTextColor(mSecondaryText);
                LinearLayout.LayoutParams sl = matchWrap();
                sl.topMargin = dp(12);
                p.addView(sub, sl);
                mStagger.add(sub);
                break;
            }
            case PAGE_LANGUAGE: {
                header(p, R.string.setup_language_title, R.string.setup_language_subtitle);
                LinearLayout list = column();
                Locale current = getResources().getConfiguration().getLocales().get(0);
                for (String[] lang : supportedLanguages()) {
                    Locale locale = Locale.forLanguageTag(lang[0]);
                    View row = languageRow(locale, lang[1],
                            locale.getLanguage().equals(current.getLanguage()));
                    LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(MATCH_PARENT, dp(58));
                    rl.bottomMargin = dp(8);
                    list.addView(row, rl);
                    if (mStagger.size() < 9) mStagger.add(row);
                }
                p.addView(scroll(list), scrollParams());
                break;
            }
            case PAGE_WIFI: {
                header(p, R.string.setup_wifi_title, R.string.setup_wifi_subtitle);
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding(dp(20), 0, dp(20), 0);
                card.setBackground(shape(mCard, 0, 0));
                mWifiDot = new View(this);
                mWifiDot.setBackground(new Squircle(0x4DFFFFFF, dp(5)));
                card.addView(mWifiDot, new LinearLayout.LayoutParams(dp(10), dp(10)));
                mWifiStatus = text("", 17, false);
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
                tl.setMarginStart(dp(14));
                card.addView(mWifiStatus, tl);
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(MATCH_PARENT, dp(64));
                cl.topMargin = dp(28);
                p.addView(card, cl);
                mStagger.add(card);
                updateWifiViews(false);
                break;
            }
            case PAGE_INTRO: {
                header(p, R.string.setup_intro_title, 0);
                LinearLayout list = column();
                int[][] rows = {
                        {R.drawable.ic_setup_gesture, R.string.setup_intro_gesture_title,
                                R.string.setup_intro_gesture_body},
                        {R.drawable.ic_setup_style, R.string.setup_intro_style_title,
                                R.string.setup_intro_style_body},
                        {R.drawable.ic_setup_dark, R.string.setup_intro_dark_title,
                                R.string.setup_intro_dark_body}};
                for (int[] r : rows) {
                    View row = featureRow(r[0], r[1], r[2]);
                    LinearLayout.LayoutParams rl = matchWrap();
                    rl.bottomMargin = dp(22);
                    list.addView(row, rl);
                    mStagger.add(row);
                }
                p.addView(scroll(list), scrollParams());
                break;
            }
            case PAGE_DONE: {
                p.setPadding(dp(28), dp(64), dp(28), 0);
                TextView title = centered(getString(R.string.setup_done_title), 36, true);
                p.addView(title, matchWrap());
                mStagger.add(title);
                TextView sub = centered(getString(R.string.setup_done_subtitle), 17, false);
                sub.setTextColor(mSecondaryText);
                LinearLayout.LayoutParams sl = matchWrap();
                sl.topMargin = dp(12);
                p.addView(sub, sl);
                mStagger.add(sub);
                break;
            }
        }
        return p;
    }

    /** Buttons, page dots and the crystal's size follow the current step. */
    private void updateChrome() {
        mDotsSpring.animateToFinalPosition(mPageIndex);
        String secondary = getString(R.string.setup_back);
        switch (mPageIndex) {
            case PAGE_WELCOME:
                mPrimary.setText(R.string.setup_start);
                secondary = null;
                break;
            case PAGE_WIFI:
                mPrimary.setText(mWifiConnected ? R.string.setup_next : R.string.setup_wifi_choose);
                if (!mWifiConnected) secondary = getString(R.string.setup_wifi_skip);
                break;
            case PAGE_DONE:
                mPrimary.setText(R.string.setup_done_button);
                break;
            default:
                mPrimary.setText(R.string.setup_next);
        }
        if (secondary != null) mSecondary.setText(secondary);
        mSecondary.setEnabled(secondary != null);
        spring(mSecondary, DynamicAnimation.ALPHA, secondary != null ? 1f : 0f, 500f, 1f);

        float scale = mPageIndex == PAGE_WELCOME ? 1f : mPageIndex == PAGE_DONE ? 0.8f : 0.6f;
        float shift = mPageIndex == PAGE_WELCOME ? 0f
                : -mCrystal.getHeight() * (mPageIndex == PAGE_DONE ? 0.02f : 0.055f);
        if (scale != mCrystalScale || shift != mCrystalShift) {
            mCrystalScale = scale;
            mCrystalShift = shift;
            spring(mCrystal, DynamicAnimation.SCALE_X, scale, 300f, 0.8f);
            spring(mCrystal, DynamicAnimation.SCALE_Y, scale, 300f, 0.8f);
            spring(mCrystal, DynamicAnimation.TRANSLATION_Y, shift, 300f, 0.8f);
            mCrystal.fling(mPageIndex == PAGE_DONE ? 480f : 160f);
        }
    }

    private void onPrimary() {
        if (mLeaving) return;
        switch (mPageIndex) {
            case PAGE_WIFI:
                if (mWifiConnected) showPage(PAGE_INTRO, true); else openWifi();
                break;
            case PAGE_DONE:
                finishSetup();
                break;
            default:
                showPage(mPageIndex + 1, true);
        }
    }

    private void onSecondary() {
        if (mLeaving || mPageIndex == PAGE_WELCOME) return;
        if (mPageIndex == PAGE_WIFI && !mWifiConnected) showPage(PAGE_INTRO, true);
        else showPage(mPageIndex - 1, false);
    }

    private void finishSetup() {
        mLeaving = true;
        mHandler.removeCallbacksAndMessages(null);
        ContentResolver cr = getContentResolver();
        Settings.Global.putInt(cr, Settings.Global.DEVICE_PROVISIONED, 1);
        Settings.Secure.putInt(cr, Settings.Secure.USER_SETUP_COMPLETE, 1);

        mCrystal.fling(1200f);
        spring(mPage, DynamicAnimation.ALPHA, 0f, 500f, 1f);
        spring(mBar, DynamicAnimation.ALPHA, 0f, 500f, 1f);
        spring(mCrystal, DynamicAnimation.SCALE_X, 0.45f, 220f, 1f);
        spring(mCrystal, DynamicAnimation.SCALE_Y, 0.45f, 220f, 1f);
        spring(mCrystal, DynamicAnimation.ALPHA, 0f, 220f, 1f);
        then(spring(mCrystal, DynamicAnimation.TRANSLATION_Y, -mCrystal.getHeight() * 0.22f,
                220f, 1f), this::leave);
    }

    private void leave() {
        getPackageManager().setComponentEnabledSetting(
                new ComponentName(this, SetupActivity.class),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    // Language ---------------------------------------------------------------------------

    private List<String[]> supportedLanguages() {
        Set<String> available = new HashSet<>();
        for (String tag : LocalePicker.getSupportedLocales(this)) {
            available.add(Locale.forLanguageTag(tag).getLanguage());
        }
        List<String[]> out = new ArrayList<>();
        for (String[] lang : LANGUAGES) {
            if (available.contains(Locale.forLanguageTag(lang[0]).getLanguage())) out.add(lang);
        }
        return out;
    }

    private View languageRow(Locale locale, String name, boolean selected) {
        TextView row = text(name, 18, selected);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setPadding(dp(20), 0, dp(20), 0);
        row.setBackground(selected ? shape(mAccentContainer, mAccent, dp(1.5f))
                : shape(mCard, 0, 0));
        row.setOnClickListener(v -> {
            if (!selected) LocalePicker.updateLocale(locale);
        });
        pressFeedback(row);
        return row;
    }

    // Wi-Fi ------------------------------------------------------------------------------

    private void registerWifi() {
        mNetworkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                refreshWifi(true);
            }

            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                refreshWifi(true);
            }

            @Override
            public void onLost(Network network) {
                refreshWifi(false);
            }
        };
        getSystemService(ConnectivityManager.class).registerNetworkCallback(
                new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                mNetworkCallback, mHandler);
    }

    private void refreshWifi(boolean connected) {
        boolean changed = connected != mWifiConnected;
        mWifiConnected = connected;
        mWifiName = null;
        if (connected) {
            WifiInfo info = getSystemService(WifiManager.class).getConnectionInfo();
            String ssid = info == null ? null : info.getSSID();
            if (ssid != null && !WifiManager.UNKNOWN_SSID.equals(ssid)) {
                mWifiName = ssid.replaceAll("^\"|\"$", "");
            }
        }
        if (mPageIndex == PAGE_WIFI) {
            updateWifiViews(changed);
            updateChrome();
        }
    }

    private void updateWifiViews(boolean animate) {
        if (mWifiStatus == null) return;
        mWifiStatus.setText(!mWifiConnected ? getString(R.string.setup_wifi_disconnected)
                : mWifiName != null ? getString(R.string.setup_wifi_connected, mWifiName)
                : getString(R.string.setup_wifi_connected_unnamed));
        ((Squircle) mWifiDot.getBackground()).setFill(mWifiConnected ? mAccent : 0x4DFFFFFF);
        if (animate) {
            jump(mWifiDot, DynamicAnimation.SCALE_X, 1.9f);
            jump(mWifiDot, DynamicAnimation.SCALE_Y, 1.9f);
            spring(mWifiDot, DynamicAnimation.SCALE_X, 1f, 600f, 0.5f);
            spring(mWifiDot, DynamicAnimation.SCALE_Y, 1f, 600f, 0.5f);
        }
    }

    private void openWifi() {
        try {
            startActivity(new Intent(Settings.Panel.ACTION_WIFI));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
        }
    }

    // Views ------------------------------------------------------------------------------

    private void header(LinearLayout page, int title, int subtitle) {
        TextView t = text(getString(title), 32, true);
        t.setLetterSpacing(-0.01f);
        page.addView(t, matchWrap());
        mStagger.add(t);
        if (subtitle != 0) {
            TextView s = text(getString(subtitle), 16, false);
            s.setTextColor(mSecondaryText);
            LinearLayout.LayoutParams lp = matchWrap();
            lp.topMargin = dp(8);
            page.addView(s, lp);
            mStagger.add(s);
        }
    }

    private View featureRow(int icon, int title, int body) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setBackground(shape(mAccentContainer, 0, 0));
        iv.setImageTintList(ColorStateList.valueOf(mAccent));
        row.addView(iv, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout texts = column();
        texts.addView(text(getString(title), 17, true), matchWrap());
        TextView b = text(getString(body), 14.5f, false);
        b.setTextColor(mSecondaryText);
        LinearLayout.LayoutParams bl = matchWrap();
        bl.topMargin = dp(4);
        texts.addView(b, bl);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
        tl.setMarginStart(dp(16));
        row.addView(texts, tl);
        return row;
    }

    /** Material 3 buttons: filled (accent) for the main action, a text button otherwise. */
    private TextView button(boolean primary) {
        MaterialButton b = new MaterialButton(this);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        b.setAllCaps(false);
        b.setInsetTop(0);
        b.setInsetBottom(0);
        if (primary) {
            b.setBackgroundTintList(ColorStateList.valueOf(mAccent));
            b.setTextColor(0xFFFFFFFF);
        } else {
            // Material 3 text button: no container, accent ripple.
            b.setBackgroundTintList(ColorStateList.valueOf(0x00000000));
            b.setRippleColor(ColorStateList.valueOf(LoxyDesign.withAlpha(mAccent, 0.16f)));
            b.setStrokeWidth(0);
            b.setElevation(0f);
            b.setStateListAnimator(null);
            b.setTextColor(0xCCFFFFFF);
        }
        pressFeedback(b);
        return b;
    }

    /**
     * A Material 3 shape: the "large" corner family (16 dp), filled, optionally outlined.
     */
    private MaterialShapeDrawable shape(int fill, int stroke, float strokeWidth) {
        MaterialShapeDrawable d = new MaterialShapeDrawable(ShapeAppearanceModel.builder()
                .setAllCornerSizes(dp(M3_CORNER_LARGE))
                .build());
        d.setFillColor(ColorStateList.valueOf(fill));
        if (strokeWidth > 0) d.setStroke(strokeWidth, stroke);
        return d;
    }

    /** Springs the view down a little while pressed; clicks are handled as usual. */
    private void pressFeedback(View view) {
        view.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                spring(v, DynamicAnimation.SCALE_X, 0.96f, 1500f, 0.7f);
                spring(v, DynamicAnimation.SCALE_Y, 0.96f, 1500f, 0.7f);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                spring(v, DynamicAnimation.SCALE_X, 1f, 900f, 0.55f);
                spring(v, DynamicAnimation.SCALE_Y, 1f, 900f, 0.55f);
            }
            return false;
        });
    }

    private TextView text(CharSequence s, float sp, boolean strong) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(0xFFFFFFFF);
        t.setTypeface(Typeface.create(strong ? "sans-serif-medium" : "sans-serif",
                Typeface.NORMAL));
        t.setLineSpacing(0, 1.12f);
        return t;
    }

    private TextView centered(CharSequence s, float sp, boolean strong) {
        TextView t = text(s, sp, strong);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private ScrollView scroll(View content) {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.setPadding(0, 0, 0, dp(12));
        sv.addView(content, matchWrap());
        return sv;
    }

    private LinearLayout.LayoutParams scrollParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f);
        lp.topMargin = dp(22);
        return lp;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private static FrameLayout.LayoutParams full() {
        return new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT);
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
    }

    private int dp(float v) {
        return Math.round(v * mDp);
    }

    private boolean isRtl() {
        return getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    // Springs ----------------------------------------------------------------------------

    /** Moves a property towards a target, keeping the velocity of a spring already running. */
    private SpringAnimation spring(View v, DynamicAnimation.ViewProperty property, float target,
            float stiffness, float damping) {
        SpringAnimation a = springFor(v, property);
        a.getSpring().setStiffness(stiffness).setDampingRatio(damping);
        a.animateToFinalPosition(target);
        return a;
    }

    /** Sets a property directly, stopping any spring that drives it. */
    private void jump(View v, DynamicAnimation.ViewProperty property, float value) {
        SpringAnimation a = springFor(v, property);
        if (a.isRunning()) a.cancel();
        property.setValue(v, value);
    }

    private SpringAnimation springFor(View v, DynamicAnimation.ViewProperty property) {
        Map<DynamicAnimation.ViewProperty, SpringAnimation> map =
                mSprings.computeIfAbsent(v, k -> new HashMap<>());
        SpringAnimation a = map.get(property);
        if (a == null) {
            a = new SpringAnimation(v, property);
            a.setSpring(new SpringForce());
            if (property == DynamicAnimation.ALPHA) {
                a.setMinimumVisibleChange(DynamicAnimation.MIN_VISIBLE_CHANGE_ALPHA);
            } else if (property == DynamicAnimation.SCALE_X || property == DynamicAnimation.SCALE_Y) {
                a.setMinimumVisibleChange(DynamicAnimation.MIN_VISIBLE_CHANGE_SCALE);
            }
            map.put(property, a);
        }
        return a;
    }

    /** Runs once when the spring settles (not when it is cancelled). */
    private static void then(SpringAnimation a, Runnable action) {
        a.addEndListener(new DynamicAnimation.OnAnimationEndListener() {
            @Override
            public void onAnimationEnd(DynamicAnimation anim, boolean canceled, float value,
                    float velocity) {
                anim.removeEndListener(this);
                if (!canceled) action.run();
            }
        });
    }
}
