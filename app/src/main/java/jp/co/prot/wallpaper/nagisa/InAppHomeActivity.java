package jp.co.prot.wallpaper.nagisa;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/** Full-screen app-only home screen. It never writes to WallpaperManager. */
public final class InAppHomeActivity extends Activity implements InAppHomeView.Actions {
    private static final String[] CHARACTER_VALUES = {"auto", "nagisa", "fuko", "akio", "sanae"};
    private static final String[] CHARACTER_LABELS = {"自動", "古河渚", "伊吹風子", "古河秋生", "古河早苗"};
    private static final String[] BACKGROUND_VALUES = {
            "auto", "bg001.png", "bg002.png", "bg003.png", "bg004.png", "bg005.png", "bg006.png", "bg007.png"
    };
    private static final String[] BACKGROUND_LABELS = {
            "時刻に合わせる", "背景 1", "背景 2", "背景 3", "背景 4", "背景 5", "背景 6", "背景 7"
    };
    private static final String[] CLOCK_VALUES = {"analog1", "analog2", "digital1", "digital2", "nothing"};
    private static final String[] CLOCK_LABELS = {"アナログ 1", "アナログ 2", "デジタル 1", "デジタル 2", "表示しない"};
    private static final String[] COLOR_VALUES = {"red", "blue", "green"};
    private static final String[] COLOR_LABELS = {"赤", "青", "緑"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences preferences;
    private InAppHomeView homeView;
    private TextView titleView;

    private final Runnable licensePoll = new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) return;
            boolean authorized = LicenseGate.checkAndRequest(InAppHomeActivity.this);
            if (homeView != null) homeView.setLicensed(authorized);
            if (!authorized) handler.postDelayed(this, 1500L);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
        buildHomeScreen();
        showSystemUiImmersive();
        boolean authorized = LicenseGate.checkAndRequest(this);
        homeView.setLicensed(authorized);
        if (!authorized) handler.postDelayed(licensePoll, 1500L);
    }

    @Override
    protected void onResume() {
        super.onResume();
        showSystemUiImmersive();
        if (homeView != null) homeView.setActive(true);
        boolean authorized = LicenseGate.checkAndRequest(this);
        if (homeView != null) homeView.setLicensed(authorized);
        handler.removeCallbacks(licensePoll);
        if (!authorized) handler.postDelayed(licensePoll, 1500L);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(licensePoll);
        if (homeView != null) homeView.setActive(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (homeView != null) homeView.release();
        super.onDestroy();
    }

    @Override
    public void openControls() {
        showControls();
    }

    @Override
    public void changeBackground(int direction) {
        String current = preferences.getString("render_background_key", "auto");
        int index = indexOf(BACKGROUND_VALUES, current);
        index = (index + direction + BACKGROUND_VALUES.length) % BACKGROUND_VALUES.length;
        preferences.edit().putString("render_background_key", BACKGROUND_VALUES[index]).commit();
        updateTitle();
        homeView.invalidate();
    }

    private void buildHomeScreen() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        homeView = new InAppHomeView(this);
        homeView.setActions(this);
        root.addView(homeView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        titleView = new TextView(this);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(13f);
        titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        titleView.setPadding(dp(14), dp(8), dp(14), dp(8));
        titleView.setBackground(new ColorDrawable(0x77000000));
        FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        titleParams.setMargins(dp(12), dp(18), dp(12), 0);
        root.addView(titleView, titleParams);

        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER);
        dock.setPadding(dp(8), dp(8), dp(8), dp(8));
        dock.setBackground(new ColorDrawable(0x990B1420));
        addDockButton(dock, "設定", new Runnable() { @Override public void run() { showControls(); } });
        addDockButton(dock, "壁紙設定", new Runnable() { @Override public void run() { openLegacySettings(); } });
        addDockButton(dock, "ライブ壁紙", new Runnable() { @Override public void run() { openSystemWallpaperPreview(); } });
        FrameLayout.LayoutParams dockParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        dockParams.setMargins(dp(12), 0, dp(12), dp(12));
        root.addView(dock, dockParams);
        setContentView(root);
        updateTitle();
    }

    private void addDockButton(LinearLayout dock, String label, final Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(Color.WHITE);
        button.setTextSize(13f);
        button.setPadding(dp(4), dp(8), dp(4), dp(8));
        button.setBackground(new ColorDrawable(0xCC263647));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1f);
        params.setMargins(dp(4), 0, dp(4), 0);
        dock.addView(button, params);
        button.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { action.run(); }
        });
    }

    private void showControls() {
        final String[] choices = {
                "キャラクター", "背景", "時計の種類", "時計の色", "時計サイズ", "時計位置",
                "秒表示", "従来の壁紙設定", "ライセンスを再確認"
        };
        new AlertDialog.Builder(this)
                .setTitle("アプリ内ホームの設定")
                .setItems(choices, (dialog, which) -> {
                    switch (which) {
                        case 0: chooseCharacter(); break;
                        case 1: chooseBackground(); break;
                        case 2: chooseClock(); break;
                        case 3: chooseColor(); break;
                        case 4: chooseClockScale(); break;
                        case 5: chooseClockPosition(); break;
                        case 6: toggleSeconds(); break;
                        case 7: openLegacySettings(); break;
                        case 8: retryLicense(); break;
                    }
                })
                .setNegativeButton("閉じる", null)
                .show();
    }

    private void chooseCharacter() {
        String current = preferences.getString("render_character_key", "auto");
        new AlertDialog.Builder(this).setTitle("キャラクターを選択")
                .setSingleChoiceItems(CHARACTER_LABELS, indexOf(CHARACTER_VALUES, current), (dialog, which) -> {
                    preferences.edit().putString("render_character_key", CHARACTER_VALUES[which]).commit();
                    dialog.dismiss();
                    updateTitle();
                    homeView.invalidate();
                }).setNegativeButton("キャンセル", null).show();
    }

    private void chooseBackground() {
        String current = preferences.getString("render_background_key", "auto");
        new AlertDialog.Builder(this).setTitle("背景を選択")
                .setSingleChoiceItems(BACKGROUND_LABELS, indexOf(BACKGROUND_VALUES, current), (dialog, which) -> {
                    preferences.edit().putString("render_background_key", BACKGROUND_VALUES[which]).commit();
                    dialog.dismiss();
                    updateTitle();
                    homeView.invalidate();
                }).setNegativeButton("キャンセル", null).show();
    }

    private void chooseClock() {
        String current = preferences.getString("clock_select_key", "analog1");
        new AlertDialog.Builder(this).setTitle("時計を選択")
                .setSingleChoiceItems(CLOCK_LABELS, indexOf(CLOCK_VALUES, current), (dialog, which) -> {
                    preferences.edit().putString("clock_select_key", CLOCK_VALUES[which]).commit();
                    dialog.dismiss();
                    homeView.invalidate();
                }).setNegativeButton("キャンセル", null).show();
    }

    private void chooseColor() {
        String current = preferences.getString("color_select_key", "red");
        new AlertDialog.Builder(this).setTitle("デジタル時計の色")
                .setSingleChoiceItems(COLOR_LABELS, indexOf(COLOR_VALUES, current), (dialog, which) -> {
                    preferences.edit().putString("color_select_key", COLOR_VALUES[which]).commit();
                    dialog.dismiss();
                    homeView.invalidate();
                }).setNegativeButton("キャンセル", null).show();
    }

    private void chooseClockScale() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(12), dp(24), dp(4));
        final TextView value = new TextView(this);
        value.setText("サイズ");
        content.addView(value);
        SeekBar seek = new SeekBar(this);
        seek.setMax(85);
        int initial = Math.round((preferences.getFloat("inapp_clock_scale", 1f) - 0.5f) * 100f);
        seek.setProgress(Math.max(0, Math.min(85, initial)));
        content.addView(seek);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                float scale = (50 + progress) / 100f;
                value.setText(String.format(java.util.Locale.US, "サイズ %.2f×", scale));
                preferences.edit().putFloat("inapp_clock_scale", scale).commit();
                homeView.invalidate();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        new AlertDialog.Builder(this).setTitle("時計サイズ").setView(content)
                .setPositiveButton("完了", null).show();
    }

    private void chooseClockPosition() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        TextView hint = new TextView(this);
        hint.setText("10単位で位置を動かします");
        content.addView(hint);
        addMoveRow(content, "左右", "−X", "＋X", "inapp_clock_x");
        addMoveRow(content, "上下", "−Y", "＋Y", "inapp_clock_y");
        Button reset = new Button(this);
        reset.setText("位置を初期化");
        content.addView(reset);
        reset.setOnClickListener(view -> {
            preferences.edit().remove("inapp_clock_x").remove("inapp_clock_y").commit();
            homeView.invalidate();
        });
        new AlertDialog.Builder(this).setTitle("時計位置").setView(content)
                .setPositiveButton("完了", null).show();
    }

    private void addMoveRow(LinearLayout parent, String title, String negative, String positive, final String key) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        TextView label = new TextView(this);
        label.setText(title + "  ");
        row.addView(label);
        Button minus = new Button(this);
        minus.setText(negative);
        row.addView(minus);
        Button plus = new Button(this);
        plus.setText(positive);
        row.addView(plus);
        parent.addView(row);
        minus.setOnClickListener(view -> moveClock(key, -10f));
        plus.setOnClickListener(view -> moveClock(key, 10f));
    }

    private void moveClock(String key, float amount) {
        float old = preferences.getFloat(key, 0f);
        preferences.edit().putFloat(key, Math.max(-220f, Math.min(220f, old + amount))).commit();
        homeView.invalidate();
    }

    private void toggleSeconds() {
        boolean next = !preferences.getBoolean("clock_second_key", false);
        preferences.edit().putBoolean("clock_second_key", next).commit();
        Toast.makeText(this, next ? "秒表示をオンにしました" : "秒表示をオフにしました", Toast.LENGTH_SHORT).show();
        homeView.invalidate();
    }

    private void retryLicense() {
        boolean authorized = LicenseGate.retry(this);
        homeView.setLicensed(authorized);
        if (!authorized) handler.postDelayed(licensePoll, 1500L);
    }

    private void openLegacySettings() {
        Intent intent = new Intent();
        intent.setClassName(getPackageName(), "jp.co.prot.livewplib.settings.WallpaperSettings");
        startActivity(intent);
    }

    private void openSystemWallpaperPreview() {
        Intent intent = new Intent("android.service.wallpaper.CHANGE_LIVE_WALLPAPER");
        intent.putExtra("android.service.wallpaper.extra.LIVE_WALLPAPER_COMPONENT",
                new ComponentName(this, NagisaWallpaperService.class));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "この端末ではライブ壁紙選択画面を開けません", Toast.LENGTH_LONG).show();
        }
    }

    private void updateTitle() {
        if (titleView == null) return;
        String character = preferences.getString("render_character_key", "auto");
        String background = preferences.getString("render_background_key", "auto");
        titleView.setText("アプリ内ホーム  ·  " + characterLabel(character) + " / " + backgroundLabel(background));
    }

    private String characterLabel(String value) {
        int index = indexOf(CHARACTER_VALUES, value);
        return CHARACTER_LABELS[index];
    }

    private String backgroundLabel(String value) {
        int index = indexOf(BACKGROUND_VALUES, value);
        return BACKGROUND_LABELS[index];
    }

    private static int indexOf(String[] values, String current) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(current)) return i;
        return 0;
    }

    private void showSystemUiImmersive() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        View decor = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 19) {
            int flags = View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            decor.setSystemUiVisibility(flags);
        } else if (Build.VERSION.SDK_INT >= 11) {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
