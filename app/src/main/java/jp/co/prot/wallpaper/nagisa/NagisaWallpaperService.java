package jp.co.prot.wallpaper.nagisa;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;

import android.content.SharedPreferences;

/** System live-wallpaper entry point. Each Engine owns its renderer, handler and surface state. */
public final class NagisaWallpaperService extends WallpaperService {
    private static final String TAG = "NagisaWallpaper";

    @Override
    public Engine onCreateEngine() {
        return new WallpaperEngine();
    }

    private final class WallpaperEngine extends Engine implements SharedPreferences.OnSharedPreferenceChangeListener {
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
        private WallpaperRenderer renderer;
        private boolean visible;
        private boolean surfaceReady;
        private boolean destroyed;

        private final Runnable frameCallback = new Runnable() {
            @Override
            public void run() {
                if (!visible || !surfaceReady || destroyed) return;
                drawFrame();
                scheduleNextFrame();
            }
        };

        WallpaperEngine() {
            renderer = new WallpaperRenderer(getApplicationContext());
        }

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            setTouchEventsEnabled(true);
            preferences.registerOnSharedPreferenceChangeListener(this);
            LicenseGate.checkStoredGrant(NagisaWallpaperService.this);
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            surfaceReady = width > 0 && height > 0 && holder.getSurface() != null && holder.getSurface().isValid();
            requestFrame();
        }

        @Override
        public void onSurfaceCreated(SurfaceHolder holder) {
            super.onSurfaceCreated(holder);
            Surface surface = holder.getSurface();
            surfaceReady = surface != null && surface.isValid();
            requestFrame();
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            surfaceReady = false;
            handler.removeCallbacks(frameCallback);
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onVisibilityChanged(boolean isVisible) {
            super.onVisibilityChanged(isVisible);
            visible = isVisible;
            if (visible) requestFrame();
            else handler.removeCallbacks(frameCallback);
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
            requestFrame();
        }

        @Override
        public void onDestroy() {
            destroyed = true;
            visible = false;
            surfaceReady = false;
            handler.removeCallbacksAndMessages(null);
            preferences.unregisterOnSharedPreferenceChangeListener(this);
            renderer = null;
            super.onDestroy();
        }

        private void requestFrame() {
            if (!visible || !surfaceReady || destroyed) return;
            handler.removeCallbacks(frameCallback);
            handler.post(frameCallback);
        }

        private void scheduleNextFrame() {
            if (!visible || !surfaceReady || destroyed) return;
            handler.removeCallbacks(frameCallback);
            handler.postDelayed(frameCallback, WallpaperRenderer.nextFrameDelay(preferences));
        }

        private void drawFrame() {
            if (!visible || !surfaceReady || destroyed) return;
            SurfaceHolder holder = getSurfaceHolder();
            Surface surface = holder.getSurface();
            if (surface == null || !surface.isValid()) {
                surfaceReady = false;
                return;
            }

            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas == null) {
                    Log.w(TAG, "SurfaceHolder.lockCanvas returned null; the next frame will retry.");
                    return;
                }
                int width = canvas.getWidth();
                int height = canvas.getHeight();
                if (width <= 0 || height <= 0) {
                    Log.e(TAG, "Wallpaper surface has an invalid Canvas size: " + width + "x" + height);
                    return;
                }
                if (LicenseGate.checkStoredGrant(NagisaWallpaperService.this)) {
                    renderer.draw(canvas, width, height, System.currentTimeMillis(), preferences);
                } else {
                    drawLicenseMessage(canvas, width, height);
                }
            } catch (IllegalArgumentException error) {
                Surface current = holder.getSurface();
                if (current == null || !current.isValid()) {
                    Log.i(TAG, "Canvas lock raced Surface destruction; the next surface callback will draw again.", error);
                    surfaceReady = false;
                } else {
                    Log.e(TAG, "Canvas draw failed while the wallpaper Surface was valid.", error);
                    throw error;
                }
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas);
                    } catch (IllegalArgumentException error) {
                        Surface current = holder.getSurface();
                        if (current == null || !current.isValid()) {
                            Log.i(TAG, "Canvas post raced Surface destruction.", error);
                            surfaceReady = false;
                        } else {
                            Log.e(TAG, "Canvas post failed while the wallpaper Surface was valid.", error);
                            throw error;
                        }
                    }
                }
            }
        }

        private void drawLicenseMessage(Canvas canvas, int width, int height) {
            canvas.drawColor(Color.BLACK);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(Math.max(18f, width / 24f));
            canvas.drawText("ライセンス認証を確認しています", width / 2f, height / 2f, paint);
        }
    }
}
