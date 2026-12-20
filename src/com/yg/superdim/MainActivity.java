package com.yg.superdim;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * 极暗 · Root 调光
 *  - 滑条实时预览：拖动即改（硬件 sysfs + 系统设置 + 软件遮罩三层同时生效）
 *  - 一键还原：恢复本机原始亮度值
 *  - 所有 root / sysfs 操作都在后台线程执行，主线程只做界面刷新
 */
public class MainActivity extends Activity {

    private static final String PREF = "superdim";
    private static final String K_BAK_DIR = "bak_dir";
    private static final String K_BAK_BRIGHT = "bak_bright";
    private static final String K_BAK_MIN = "bak_min";
    private static final String K_BAK_MAX = "bak_max";
    private static final String K_BAK_SETTING = "bak_setting";
    private static final String K_BAK_MODE = "bak_mode";

    private TextView tvRootStatus, tvStatSystem, tvStatPanel, tvStatOverlay, tvStatGuard;
    private TextView tvValue, tvStatus;
    private SeekBar seek;
    private Button btnMax, btnOverlay, btnRestore;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable applyTask;

    private boolean rootOk = false;
    private boolean overlayEnabled = true;
    private boolean guardOk = false;
    private int dimPercent = 0;
    private int lastTarget = -1;

    private Backlight bl;
    private final List<Backlight> all = new ArrayList<>();

    private int bakBright = -1, bakMin = -1, bakMax = -1;
    private String bakSetting = "", bakMode = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvRootStatus = findViewById(R.id.tvRootStatus);
        tvStatSystem = findViewById(R.id.tvStatSystem);
        tvStatPanel = findViewById(R.id.tvStatPanel);
        tvStatOverlay = findViewById(R.id.tvStatOverlay);
        tvStatGuard = findViewById(R.id.tvStatGuard);
        tvValue = findViewById(R.id.tvValue);
        tvStatus = findViewById(R.id.tvStatus);
        seek = findViewById(R.id.seek);
        btnMax = findViewById(R.id.btnMax);
        btnOverlay = findViewById(R.id.btnOverlay);
        btnRestore = findViewById(R.id.btnRestore);

        getWindow().setStatusBarColor(android.graphics.Color.parseColor("#0B0F14"));
        getWindow().setNavigationBarColor(android.graphics.Color.parseColor("#0B0F14"));

        seek.setMax(100);
        tvRootStatus.setText("Root：检测中…");

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                dimPercent = progress;
                tvValue.setText(progress + "%");
                scheduleApply();           // 实时预览：拖动即应用（节流 40ms）
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {}

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                applyNow();                // 松手定稿
            }
        });

        btnMax.setOnClickListener(v -> {
            seek.setProgress(100);
            applyNow();
        });

        btnOverlay.setOnClickListener(v -> toggleOverlay());

        btnRestore.setOnClickListener(v -> restoreDefault());

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "首次使用软件遮罩需授予「悬浮窗」权限", Toast.LENGTH_LONG).show();
        }

        initAsync();
    }

    private void runBg(Runnable r) { new Thread(r).start(); }

    private void runUi(Runnable r) { runOnUiThread(r); }

    /** 后台做 root 检测、备份、扫描与看护启动，完成后刷新界面。 */
    private void initAsync() {
        runBg(new Runnable() {
            @Override public void run() {
                rootOk = RootShell.available();
                loadBackup();
                scanBacklight();
                if (rootOk && bl != null && bakBright > 0) {
                    guardOk = UninstallGuard.ensure(MainActivity.this, bl,
                            bakBright, bakMin, bakMax, bakSetting, bakMode);
                }
                runUi(new Runnable() {
                    @Override public void run() {
                        tvRootStatus.setText(rootOk ? "Root 已获取" : "未获取 Root · 仅遮罩可用");
                        updateStatus();
                    }
                });
            }
        });
    }

    // ---------- 备份 ----------

    private void loadBackup() {
        SharedPreferences sp = getSharedPreferences(PREF, MODE_PRIVATE);
        bakBright = sp.getInt(K_BAK_BRIGHT, -1);
        bakMin = sp.getInt(K_BAK_MIN, -1);
        bakMax = sp.getInt(K_BAK_MAX, -1);
        bakSetting = sp.getString(K_BAK_SETTING, "");
        bakMode = sp.getString(K_BAK_MODE, "");
    }

    /** 首次运行（或换了背光节点）时，把当前值记为本机原始状态。 */
    private void scanBacklight() {
        if (!rootOk) { bl = null; return; }
        all.clear();
        all.addAll(Backlight.scan());
        bl = Backlight.pick(all);

        SharedPreferences sp = getSharedPreferences(PREF, MODE_PRIVATE);
        String bakDir = sp.getString(K_BAK_DIR, "");

        if (bl != null) {
            if (!bl.dir.equals(bakDir)) {
                bakDir = bl.dir;
                bakBright = bl.brightness;
                bakMin = bl.hasMin ? bl.min : bl.brightness;
                bakMax = bl.max;
                sp.edit()
                        .putString(K_BAK_DIR, bakDir)
                        .putInt(K_BAK_BRIGHT, bakBright)
                        .putInt(K_BAK_MIN, bakMin)
                        .putInt(K_BAK_MAX, bakMax)
                        .apply();
            } else {
                bakBright = sp.getInt(K_BAK_BRIGHT, bl.brightness);
                bakMin = sp.getInt(K_BAK_MIN, bl.min);
                bakMax = sp.getInt(K_BAK_MAX, bl.max);
            }
            bl.origBrightness = bakBright;
            bl.origMin = bakMin > 0 ? bakMin : 1;
            bl.reload();
            lastTarget = bl.brightness;
        }

        String s = RootShell.settingsGet("screen_brightness");
        String m = RootShell.settingsGet("screen_brightness_mode");
        if (!sp.contains(K_BAK_SETTING)) {
            bakSetting = s;
            bakMode = m;
            sp.edit().putString(K_BAK_SETTING, s).putString(K_BAK_MODE, m).apply();
        }
    }

    // ---------- 应用 / 还原 ----------

    private void scheduleApply() {
        if (applyTask != null) handler.removeCallbacks(applyTask);
        applyTask = new Runnable() { @Override public void run() { applyNow(); } };
        handler.postDelayed(applyTask, 40);
    }

    private void applyNow() {
        if (applyTask != null) { handler.removeCallbacks(applyTask); applyTask = null; }

        final int p = dimPercent;
        final int alpha = overlayEnabled ? Math.round(p * 250f / 100f) : 0;   // 遮罩 alpha 上限 250
        final Backlight fbl = bl;
        setOverlay(alpha);

        if (rootOk && fbl != null) {
            runBg(new Runnable() {
                @Override public void run() {
                    int hi = Math.max(fbl.origMin, 1);
                    int target = hi - Math.round((hi - 1) * p / 100f);          // p=0 -> 原最低, p=100 -> 1
                    if (target < 1) target = 1;

                    fbl.writeBrightness(target);
                    if (fbl.hasMin) {
                        int newMin = Math.max(1, Math.min(fbl.origMin, target));
                        fbl.writeMin(newMin);
                    }
                    int setting = Math.round(target * 255f / Math.max(fbl.max, 1));
                    RootShell.settingsPut("screen_brightness_mode", "0");
                    RootShell.settingsPut("screen_brightness", String.valueOf(setting));

                    lastTarget = target;
                    runUi(new Runnable() { @Override public void run() { updateStatus(); } });
                }
            });
        } else {
            updateStatus();
        }
    }

    private void restoreDefault() {
        dimPercent = 0;
        seek.setProgress(0);
        tvValue.setText("0%");
        setOverlay(0);

        runBg(new Runnable() {
            @Override public void run() {
                if (rootOk && bl != null) {
                    if (bakBright > 0) bl.writeBrightness(bakBright);
                    if (bl.hasMin && bakMin > 0) bl.writeMin(bakMin);
                    bl.reload();
                    lastTarget = bl.brightness;
                }
                RootShell.settingsPut("screen_brightness_mode",
                        bakMode == null || bakMode.isEmpty() ? "1" : bakMode);
                RootShell.settingsPut("screen_brightness",
                        bakSetting == null || bakSetting.isEmpty() ? "128" : bakSetting);
                if (rootOk && bl != null) {
                    guardOk = UninstallGuard.pushAndStart(MainActivity.this);
                }
                runUi(new Runnable() {
                    @Override public void run() {
                        Toast.makeText(MainActivity.this, "已还原到本机原始亮度", Toast.LENGTH_SHORT).show();
                        updateStatus();
                    }
                });
            }
        });
    }

    private void toggleOverlay() {
        overlayEnabled = !overlayEnabled;
        btnOverlay.setText(overlayEnabled ? "遮罩：开" : "遮罩：关");
        if (!overlayEnabled) {
            setOverlay(0);
        } else {
            applyNow();
        }
    }

    // ---------- 遮罩 ----------

    private void setOverlay(int alpha) {
        if (!Settings.canDrawOverlays(this)) {
            if (alpha > 0) {
                try {
                    Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Exception ignored) {}
            }
            return;
        }
        Intent i = new Intent(this, DimOverlayService.class);
        if (alpha <= 0) {
            i.setAction(DimOverlayService.ACTION_STOP);
        } else {
            i.setAction(DimOverlayService.ACTION_UPDATE);
            i.putExtra("alpha", alpha);
        }
        try {
            startService(i);
        } catch (Exception ignored) {}
    }

    // ---------- 状态显示 ----------

    private void updateStatus() {
        tvStatOverlay.setText((overlayEnabled ? "" : "关 ") 
                + Math.round(dimPercent * 250f / 100f) + "/250");
        tvStatGuard.setText(guardOk ? "运行中 · 卸载自动还原" : "未运行");
        tvStatus.setText("节点 " + (bl != null ? bl.name : "--")
                + " · 上限 " + (bl != null ? bl.max : "--"));
    }

    // ---------- 实时同步：系统 / 面板亮度 ----------

    private final Handler liveHandler = new Handler(Looper.getMainLooper());
    private final Runnable liveTick = new Runnable() {
        @Override public void run() {
            refreshLive();
            liveHandler.postDelayed(this, 800);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        liveHandler.removeCallbacks(liveTick);
        liveHandler.post(liveTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        liveHandler.removeCallbacks(liveTick);
    }

    private void refreshLive() {
        final Backlight fbl = bl;
        runBg(new Runnable() {
            @Override public void run() {
                String cmd = "echo S=$(settings get system screen_brightness); "
                        + "echo M=$(settings get system screen_brightness_mode); "
                        + (fbl != null
                            ? "echo P=$(cat " + fbl.dir + "/brightness 2>/dev/null)"
                            : "echo P=--");
                RootShell.Result r = RootShell.exec(cmd);
                String s = "--", p = "--";
                String[] lines = r.out == null ? new String[0] : r.out.split("\n");
                for (String raw : lines) {
                    String line = raw.trim();
                    if (line.startsWith("S=")) s = line.substring(2).trim();
                    else if (line.startsWith("P=")) p = line.substring(2).trim();
                }
                if ("null".equals(s)) s = "--";
                final String fs = s, fp = p;
                runUi(new Runnable() {
                    @Override public void run() {
                        tvStatSystem.setText(fs);
                        tvStatPanel.setText(fp);
                    }
                });
            }
        });
    }
}
