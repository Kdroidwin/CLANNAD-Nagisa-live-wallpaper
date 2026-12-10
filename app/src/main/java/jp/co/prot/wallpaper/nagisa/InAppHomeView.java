package jp.co.prot.wallpaper.nagisa;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.preference.PreferenceManager;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** Activity-backed Canvas view. It uses the same WallpaperRenderer as the system Engine. */
public final class InAppHomeView extends View {
    interface Actions {
        void openControls();
        void changeBackground(int direction);
    }

    private final SharedPreferences preferences;
    private final Paint messagePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private WallpaperRenderer renderer;
    private Actions actions;
    private boolean licensed;
    private boolean active = true;
    private float downX;
    private float downY;

    public InAppHomeView(Context context) {
        this(context, null);
    }

    public InAppHomeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        preferences = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
        renderer = new WallpaperRenderer(context.getApplicationContext());
        setFocusable(true);
        setClickable(true);
    }

    void setActions(Actions actions) {
        this.actions = actions;
    }

    void setLicensed(boolean licensed) {
        this.licensed = licensed;
        invalidate();
    }

    void setActive(boolean active) {
        this.active = active;
        if (!active) removeCallbacks(invalidateFrame);
        else invalidate();
    }

    void release() {
        renderer = null;
        actions = null;
        removeCallbacks(invalidateFrame);
    }

    private final Runnable invalidateFrame = new Runnable() {
        @Override
        public void run() {
            if (renderer != null && getWindowToken() != null) invalidate();
        }
    };

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (renderer == null || !active) return;
        if (licensed) {
            renderer.draw(canvas, getWidth(), getHeight(), System.currentTimeMillis(), preferences);
            removeCallbacks(invalidateFrame);
            postDelayed(invalidateFrame, WallpaperRenderer.nextFrameDelay(preferences));
        } else {
            canvas.drawColor(Color.BLACK);
            messagePaint.setColor(Color.WHITE);
            messagePaint.setTextAlign(Paint.Align.CENTER);
            messagePaint.setTextSize(Math.max(18f, getWidth() / 24f));
            canvas.drawText("ライセンスを確認しています", getWidth() / 2f, getHeight() / 2f, messagePaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getAction() & MotionEvent.ACTION_MASK) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                return true;
            case MotionEvent.ACTION_UP:
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (Math.abs(dx) > Math.max(48f, getWidth() * 0.12f)) {
                    if (actions != null) actions.changeBackground(dx < 0f ? 1 : -1);
                } else if (dy < -Math.max(48f, getHeight() * 0.08f)) {
                    if (actions != null) actions.openControls();
                } else if (Math.abs(dy) < 20f && Math.abs(dx) < 20f) {
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (actions != null) actions.openControls();
        return true;
    }
}
