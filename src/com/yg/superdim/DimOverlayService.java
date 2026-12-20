package com.yg.superdim;

import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/** 全屏黑色半透明遮罩（保底层）：任何机型都有效，不受系统亮度下限约束。 */
public class DimOverlayService extends Service {

    public static final String ACTION_START = "com.yg.superdim.action.START";
    public static final String ACTION_UPDATE = "com.yg.superdim.action.UPDATE";
    public static final String ACTION_STOP = "com.yg.superdim.action.STOP";

    private WindowManager wm;
    private View overlay;

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        int alpha = intent != null ? intent.getIntExtra("alpha", 0) : 0;

        if (ACTION_STOP.equals(action) || alpha <= 0) {
            removeOverlay();
            stopSelf();
            return START_NOT_STICKY;
        }
        showOverlay(alpha);
        return START_STICKY;
    }

    private void showOverlay(int alpha) {
        if (overlay == null) {
            android.graphics.Point sz = new android.graphics.Point();
            wm.getDefaultDisplay().getRealSize(sz);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    sz.x, sz.y,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = 0;
            lp.y = 0;
            if (android.os.Build.VERSION.SDK_INT >= 27) {
                lp.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            overlay = new View(this);
            overlay.setBackgroundColor(Color.BLACK);
            try {
                wm.addView(overlay, lp);
            } catch (Exception e) {
                overlay = null;
                return;
            }
        }
        overlay.setAlpha(Math.max(0f, Math.min(1f, alpha / 255f)));
    }

    private void removeOverlay() {
        if (overlay != null) {
            try { wm.removeView(overlay); } catch (Exception ignored) {}
            overlay = null;
        }
    }

    @Override
    public void onDestroy() {
        removeOverlay();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
